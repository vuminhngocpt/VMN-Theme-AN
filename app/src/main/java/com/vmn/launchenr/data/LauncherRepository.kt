package com.vmn.launchenr.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.vmn.launchenr.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

object AppIconCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cache = object : LruCache<String, ImageBitmap>(120) {}
    private val loadingPackages = ConcurrentHashMap.newKeySet<String>()
    private val listeners = ConcurrentHashMap<String, MutableSet<(ImageBitmap?) -> Unit>>()

    fun getIcon(context: Context, packageName: String?): ImageBitmap? {
        if (packageName.isNullOrBlank()) return null
        cache.get(packageName)?.let { return it }

        if (loadingPackages.add(packageName)) {
            val appContext = context.applicationContext
            scope.launch {
                val bitmap = decodeIcon(appContext, packageName)
                if (bitmap != null) {
                    cache.put(packageName, bitmap)
                }
                loadingPackages.remove(packageName)

                val callbacks = listeners.remove(packageName).orEmpty()
                withContext(Dispatchers.Main) {
                    callbacks.forEach { it(bitmap) }
                }
            }
        }
        return null
    }

    fun registerListener(packageName: String?, onLoaded: (ImageBitmap?) -> Unit) {
        if (packageName.isNullOrBlank()) return
        cache.get(packageName)?.let {
            onLoaded(it)
            return
        }
        listeners.computeIfAbsent(packageName) { ConcurrentHashMap.newKeySet() }.add(onLoaded)
    }

    fun unregisterListener(packageName: String?, onLoaded: (ImageBitmap?) -> Unit) {
        if (packageName.isNullOrBlank()) return
        listeners[packageName]?.remove(onLoaded)
    }

    fun clear() {
        cache.evictAll()
        listeners.clear()
        loadingPackages.clear()
    }

    private fun decodeIcon(context: Context, packageName: String): ImageBitmap? {
        val pm = context.packageManager
        val drawable: Drawable = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val appInfo = pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
                pm.getApplicationIcon(appInfo)
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationIcon(packageName)
            }
        }.getOrElse {
            runCatching {
                val intent = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(packageName)
                val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.resolveActivity(intent, 0)
                }
                resolveInfo?.loadIcon(pm)
            }.getOrNull()
        } ?: return null

        return runCatching { drawableToBitmap(drawable).asImageBitmap() }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        val width = drawable.intrinsicWidth.takeIf { it in 1..512 } ?: 144
        val height = drawable.intrinsicHeight.takeIf { it in 1..512 } ?: 144
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}

class LauncherRepository(private val context: Context) {

    private val sp = context.getSharedPreferences("vmn_launchenr_v1", Context.MODE_PRIVATE)
    private val keyState = "launcher_state_json"

    fun loadState(): LauncherState {
        val raw = sp.getString(keyState, null)
        if (!raw.isNullOrBlank()) {
            val loaded = runCatching { parseState(raw) }.getOrNull()
            if (loaded != null && loaded.apps.isNotEmpty()) {
                return syncWithInstalledPackages(loaded)
            }
        }
        return buildDefaultState().also { saveState(it) }
    }

    fun saveState(state: LauncherState) {
        runCatching {
            val sanitized = sanitizeState(state)
            sp.edit().putString(keyState, serializeState(sanitized)).apply()
        }
    }

    fun resetToDefault(): LauncherState {
        AppIconCache.clear()
        val fresh = buildDefaultState()
        saveState(fresh)
        return fresh
    }

    private fun sanitizeState(state: LauncherState): LauncherState {
        val validFolders = state.folders
            .filterKeys { it.isNotBlank() }
            .filterValues { folder ->
                folder.appIds.isNotEmpty()
            }
            .mapValues { (_, folder) ->
                folder.copy(
                    appIds = folder.appIds.distinct().filter { state.apps.containsKey(it) }
                )
            }
            .filterValues { it.appIds.isNotEmpty() }

        val cleanDock = state.dockAppIds
            .distinct()
            .filter { state.apps.containsKey(it) }
            .take(4)

        val cleanPlacements = state.placements
            .distinctBy { "${it.isFolder}_${it.itemId}" }
            .filter { placed ->
                if (placed.isFolder) validFolders.containsKey(placed.itemId)
                else state.apps.containsKey(placed.itemId) && placed.itemId !in cleanDock
            }
            .map { placed ->
                placed.copy(
                    pageIndex = placed.pageIndex.coerceIn(0, maxOf(0, state.pageCount - 1)),
                    normX = placed.normX.coerceIn(0f, 1f),
                    normY = placed.normY.coerceIn(0f, 1f)
                )
            }

        return state.copy(
            folders = validFolders,
            dockAppIds = cleanDock,
            placements = cleanPlacements,
            removedAppIds = state.removedAppIds.distinct().filter { state.apps.containsKey(it) },
            pageCount = maxOf(1, state.pageCount)
        )
    }

    private fun syncWithInstalledPackages(state: LauncherState): LauncherState {
        val installed = queryInstalledApps()
        if (installed.isEmpty()) return sanitizeState(state)

        val installedByPkg = installed.associateBy { it.packageName }
        val installedPkgSet = installedByPkg.keys.filterNotNull().toSet()
        val mergedApps = state.apps.toMutableMap()

        // Cập nhật label cho app còn cài; loại bỏ app hệ thống/user đã gỡ cài đặt (giữ app custom)
        mergedApps.keys.toList().forEach { key ->
            val current = mergedApps[key] ?: return@forEach
            val pkg = current.packageName
            if (pkg.isNullOrBlank()) {
                if (!current.isCustom) mergedApps.remove(key)
                return@forEach
            }
            val freshApp = installedByPkg[pkg]
            if (freshApp != null) {
                mergedApps[key] = current.copy(label = freshApp.label)
            } else if (!current.isCustom) {
                mergedApps.remove(key)
            }
        }

        val existingPackages = mergedApps.values.mapNotNull { it.packageName }.toSet()
        val cleanedRemoved = state.removedAppIds.distinct().filter { id ->
            val app = mergedApps[id] ?: return@filter false
            app.isCustom || app.packageName in installedPkgSet
        }
        val removedSet = cleanedRemoved.toSet()

        // Dọn app đã gỡ cài đặt khỏi thư mục
        val cleanedFolders = state.folders.mapValues { (_, folder) ->
            folder.copy(appIds = folder.appIds.distinct().filter { mergedApps.containsKey(it) })
        }.filterValues { it.appIds.isNotEmpty() }

        val dockSet = state.dockAppIds.toSet()
        val folderAppSet = cleanedFolders.values.flatMap { it.appIds }.toSet()
        val placedAppSet = state.placements.filter { !it.isFolder }.map { it.itemId }.toSet()

        val newPlacements = state.placements.toMutableList()
        var pageCount = maxOf(1, state.pageCount)
        var addedCount = 0

        installed.forEach { app ->
            val pkg = app.packageName ?: return@forEach
            if (pkg !in existingPackages) {
                mergedApps[app.id] = app
                if (app.id !in removedSet && app.id !in dockSet && app.id !in folderAppSet) {
                    val pageIdx = pageCount - 1
                    val slot = addedCount % 12
                    val col = slot % 4
                    val row = slot / 4
                    newPlacements.add(
                        PlacedItem(
                            itemId = app.id,
                            isFolder = false,
                            pageIndex = pageIdx,
                            normX = (col / 3f).coerceIn(0f, 1f),
                            normY = (row / 2f).coerceIn(0f, 1f)
                        )
                    )
                    addedCount++
                    if (addedCount % 12 == 0) pageCount++
                }
            } else if (
                app.id !in removedSet &&
                app.id !in dockSet &&
                app.id !in folderAppSet &&
                app.id !in placedAppSet
            ) {
                newPlacements.add(
                    PlacedItem(
                        itemId = app.id,
                        isFolder = false,
                        pageIndex = pageCount - 1,
                        normX = 0f,
                        normY = 0f
                    )
                )
            }
        }

        val dock = if (state.dockAppIds.isEmpty()) {
            resolveDefaultDockIds(mergedApps.values.toList(), mergedApps, removedSet)
        } else {
            state.dockAppIds.distinct().filter { mergedApps.containsKey(it) }.take(4)
        }

        val updated = sanitizeState(
            state.copy(
                apps = mergedApps,
                folders = cleanedFolders,
                placements = newPlacements,
                dockAppIds = dock,
                removedAppIds = cleanedRemoved,
                pageCount = pageCount
            )
        )
        if (addedCount > 0 || updated != state) {
            saveState(updated)
        }
        return updated
    }

    fun queryInstalledApps(): List<AppItem> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())

        val palette = listOf(0xFF0A84FF, 0xFF30D158, 0xFFFF9F0A, 0xFFBF5AF2, 0xFFFF375F, 0xFF64D2FF)

        return resolved
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
            .mapIndexed { idx, info ->
                val pkg = info.activityInfo.packageName
                AppItem(
                    id = "pkg_$pkg",
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    accentColor = palette[idx % palette.size]
                )
            }
    }

    private fun resolveDefaultDockIds(
        apps: List<AppItem>,
        appMap: MutableMap<String, AppItem>,
        removedSet: Set<String> = emptySet()
    ): List<String> {
        fun findDefaultDockApp(
            intent: Intent,
            fallbackId: String,
            label: String,
            color: Long,
            vararg pkgHints: String
        ): String {
            val pm = context.packageManager
            val resolvedPkg = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0))?.activityInfo?.packageName
                } else {
                    @Suppress("DEPRECATION")
                    pm.resolveActivity(intent, 0)?.activityInfo?.packageName
                }
            }.getOrNull()

            val matched = apps.firstOrNull { app ->
                val pkg = app.packageName ?: return@firstOrNull false
                pkg == resolvedPkg || pkgHints.any { hint -> pkg.contains(hint, ignoreCase = true) }
            }
            if (matched != null) return matched.id

            val fallback = AppItem(
                id = fallbackId,
                label = label,
                packageName = resolvedPkg,
                accentColor = color
            )
            appMap[fallback.id] = fallback
            return fallback.id
        }

        val phoneId = findDefaultDockApp(
            intent = Intent(Intent.ACTION_DIAL),
            fallbackId = "phone",
            label = "Điện thoại",
            color = 0xFF34C759,
            pkgHints = arrayOf("dialer", "telecom", "incallui")
        )
        val smsId = findDefaultDockApp(
            intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            fallbackId = "sms",
            label = "Tin nhắn",
            color = 0xFF0A84FF,
            pkgHints = arrayOf("messaging", "mms", "messages")
        )
        val contactsId = findDefaultDockApp(
            intent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
            fallbackId = "contacts",
            label = "Danh bạ",
            color = 0xFFFF9500,
            pkgHints = arrayOf("contacts")
        )

        return listOf(phoneId, smsId, contactsId)
            .distinct()
            .filter { it !in removedSet }
            .take(3)
    }

    private fun buildDefaultState(): LauncherState {
        val installed = queryInstalledApps()
        val apps = if (installed.isNotEmpty()) {
            installed
        } else {
            listOf(
                AppItem("phone", "Điện thoại", accentColor = 0xFF34C759),
                AppItem("sms", "Tin nhắn", accentColor = 0xFF0A84FF),
                AppItem("contacts", "Danh bạ", accentColor = 0xFFFF9500),
                AppItem("zalo", "Zalo", badge = "5", accentColor = 0xFF0068FF),
                AppItem("momo", "MoMo", accentColor = 0xFFD82D8B),
                AppItem("shopee", "Shopee", badge = "Sale", accentColor = 0xFFEE4D2D),
                AppItem("grab", "Grab", accentColor = 0xFF00B14F),
                AppItem("vcb", "Vietcombank", accentColor = 0xFF1E8449),
                AppItem("vneid", "VNeID", accentColor = 0xFFC0392B),
                AppItem("tiktok", "TikTok", accentColor = 0xFF1C1C1E),
                AppItem("fpt", "FPT Play", accentColor = 0xFFFF6B00),
                AppItem("camera", "Máy ảnh", accentColor = 0xFF8E8E93),
                AppItem("gallery", "Thư viện", accentColor = 0xFF5E5CE6),
                AppItem("maps", "Bản đồ", accentColor = 0xFF32ADE6),
                AppItem("notes", "Ghi chú", accentColor = 0xFFFFD60A),
                AppItem("browser", "Trình duyệt", accentColor = 0xFF007AFF),
                AppItem("ai", "Trợ lý AI", badge = "AI", accentColor = 0xFFAF52DE)
            )
        }

        val appMap = apps.associateBy { it.id }.toMutableMap()
        val dockIds = resolveDefaultDockIds(apps, appMap)
        val dockSet = dockIds.toSet()

        val placements = mutableListOf<PlacedItem>()
        val cols = 4
        val perPage = 12
        appMap.values.filter { it.id !in dockSet }.forEachIndexed { index, app ->
            val page = index / perPage
            val slot = index % perPage
            val col = slot % cols
            val row = slot / cols
            val nx = (col / (cols - 1f)).coerceIn(0f, 1f)
            val ny = (row / 2f).coerceIn(0f, 1f)
            placements.add(
                PlacedItem(
                    itemId = app.id,
                    isFolder = false,
                    pageIndex = page,
                    normX = nx,
                    normY = ny
                )
            )
        }

        val pageCount = maxOf(2, ((appMap.size - dockIds.size - 1) / perPage) + 1)

        return LauncherState(
            apps = appMap,
            folders = emptyMap(),
            placements = placements,
            dockAppIds = dockIds,
            removedAppIds = emptyList(),
            pageCount = pageCount,
            prefs = LauncherPrefs()
        )
    }

    private fun serializeState(state: LauncherState): String {
        val root = JSONObject()
        root.put("pageCount", state.pageCount)

        val prefsObj = JSONObject().apply {
            put("themeMode", state.prefs.themeMode.name)
            put("refreshMode", state.prefs.refreshMode.name)
            put("showFps", state.prefs.showFps)
            put("fullScreenMode", state.prefs.fullScreenMode)
            put("useSystemWallpaper", state.prefs.useSystemWallpaper)
            put("wallpaperPresetId", state.prefs.wallpaperPresetId)
            put("customWallpaperUri", state.prefs.customWallpaperUri ?: "")
            put("wallpaperBlurDp", state.prefs.wallpaperBlurDp.toDouble())
        }
        root.put("prefs", prefsObj)

        val appsArr = JSONArray()
        state.apps.values.forEach { app ->
            appsArr.put(JSONObject().apply {
                put("id", app.id)
                put("label", app.label)
                put("packageName", app.packageName ?: "")
                put("badge", app.badge ?: "")
                put("accentColor", app.accentColor.toString())
                put("isCustom", app.isCustom)
            })
        }
        root.put("apps", appsArr)

        val foldersArr = JSONArray()
        state.folders.values.forEach { f ->
            foldersArr.put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("appIds", JSONArray(f.appIds))
            })
        }
        root.put("folders", foldersArr)

        val placementsArr = JSONArray()
        state.placements.forEach { p ->
            placementsArr.put(JSONObject().apply {
                put("itemId", p.itemId)
                put("isFolder", p.isFolder)
                put("pageIndex", p.pageIndex)
                put("normX", p.normX.toDouble())
                put("normY", p.normY.toDouble())
            })
        }
        root.put("placements", placementsArr)
        root.put("dockAppIds", JSONArray(state.dockAppIds))
        root.put("removedAppIds", JSONArray(state.removedAppIds))

        return root.toString()
    }

    private fun parseState(raw: String): LauncherState {
        val root = JSONObject(raw)
        val pObj = root.optJSONObject("prefs") ?: JSONObject()
        val prefs = LauncherPrefs(
            themeMode = runCatching { ThemeMode.valueOf(pObj.optString("themeMode", "DARK")) }.getOrDefault(ThemeMode.DARK),
            refreshMode = runCatching { RefreshMode.valueOf(pObj.optString("refreshMode", "AUTO")) }.getOrDefault(RefreshMode.AUTO),
            showFps = pObj.optBoolean("showFps", false),
            fullScreenMode = pObj.optBoolean("fullScreenMode", false),
            useSystemWallpaper = pObj.optBoolean("useSystemWallpaper", true),
            wallpaperPresetId = pObj.optString("wallpaperPresetId", "obsidian"),
            customWallpaperUri = pObj.optString("customWallpaperUri", "").ifBlank { null },
            wallpaperBlurDp = pObj.optDouble("wallpaperBlurDp", 8.0).toFloat()
        )

        val apps = mutableMapOf<String, AppItem>()
        val appsArr = root.optJSONArray("apps") ?: JSONArray()
        for (i in 0 until appsArr.length()) {
            val o = appsArr.getJSONObject(i)
            val id = o.optString("id", "").trim()
            if (id.isEmpty()) continue
            val rawColor = o.opt("accentColor")
            val parsedColor = when (rawColor) {
                is Number -> rawColor.toLong()
                is String -> rawColor.toLongOrNull() ?: 0xFF3B82F6L
                else -> 0xFF3B82F6L
            }
            val app = AppItem(
                id = id,
                label = o.optString("label", id),
                packageName = o.optString("packageName", "").ifBlank { null },
                badge = o.optString("badge", "").ifBlank { null },
                accentColor = parsedColor,
                isCustom = o.optBoolean("isCustom", false)
            )
            apps[app.id] = app
        }

        val folders = mutableMapOf<String, FolderItem>()
        val fArr = root.optJSONArray("folders") ?: JSONArray()
        for (i in 0 until fArr.length()) {
            val o = fArr.getJSONObject(i)
            val id = o.optString("id", "").trim()
            if (id.isEmpty()) continue
            val ids = mutableListOf<String>()
            val idArr = o.optJSONArray("appIds") ?: JSONArray()
            for (j in 0 until idArr.length()) {
                val aid = idArr.optString(j, "").trim()
                if (aid.isNotEmpty()) ids.add(aid)
            }
            val folder = FolderItem(id, o.optString("name", "Thư mục"), ids)
            folders[folder.id] = folder
        }

        val placements = mutableListOf<PlacedItem>()
        val plArr = root.optJSONArray("placements") ?: JSONArray()
        for (i in 0 until plArr.length()) {
            val o = plArr.getJSONObject(i)
            val itemId = o.optString("itemId", "").trim()
            if (itemId.isEmpty()) continue
            placements.add(
                PlacedItem(
                    itemId = itemId,
                    isFolder = o.optBoolean("isFolder", false),
                    pageIndex = o.optInt("pageIndex", 0),
                    normX = o.optDouble("normX", 0.06).toFloat(),
                    normY = o.optDouble("normY", 0.06).toFloat()
                )
            )
        }

        val dock = mutableListOf<String>()
        val dArr = root.optJSONArray("dockAppIds") ?: JSONArray()
        for (i in 0 until dArr.length()) {
            val id = dArr.optString(i, "").trim()
            if (id.isNotEmpty()) dock.add(id)
        }

        val removed = mutableListOf<String>()
        val rArr = root.optJSONArray("removedAppIds") ?: JSONArray()
        for (i in 0 until rArr.length()) {
            val id = rArr.optString(i, "").trim()
            if (id.isNotEmpty()) removed.add(id)
        }

        return LauncherState(
            apps = apps,
            folders = folders,
            placements = placements,
            dockAppIds = dock,
            removedAppIds = removed,
            pageCount = maxOf(1, root.optInt("pageCount", 2)),
            prefs = prefs
        )
    }
}
