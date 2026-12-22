package com.vmn.launchenr.data

import android.content.Context
import android.content.Intent
import com.vmn.launchenr.model.*
import org.json.JSONArray
import org.json.JSONObject

class LauncherRepository(private val context: Context) {

    private val sp = context.getSharedPreferences("vmn_launchenr_v1", Context.MODE_PRIVATE)
    private val keyState = "launcher_state_json"

    fun loadState(): LauncherState {
        val raw = sp.getString(keyState, null)
        if (!raw.isNullOrBlank()) {
            return runCatching { parseState(raw) }.getOrElse { buildDefaultState() }
        }
        return buildDefaultState()
    }

    fun saveState(state: LauncherState) {
        runCatching {
            sp.edit().putString(keyState, serializeState(state)).apply()
        }
    }

    fun resetToDefault(): LauncherState {
        val fresh = buildDefaultState()
        saveState(fresh)
        return fresh
    }

    private fun queryInstalledApps(): List<AppItem> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val palette = listOf(0xFF0A84FF, 0xFF30D158, 0xFFFF9F0A, 0xFFBF5AF2, 0xFFFF375F, 0xFF64D2FF)

        return resolved
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
            .mapIndexed { idx, info ->
                AppItem(
                    id = "pkg_${info.activityInfo.packageName}",
                    label = info.loadLabel(pm).toString(),
                    packageName = info.activityInfo.packageName,
                    accentColor = palette[idx % palette.size]
                )
            }
    }

    private fun buildDefaultState(): LauncherState {
        val installed = queryInstalledApps()
        val apps = if (installed.isNotEmpty()) {
            installed
        } else {
            listOf(
                AppItem("zalo", "Zalo", badge = "5", accentColor = 0xFF0068FF),
                AppItem("momo", "MoMo", accentColor = 0xFFD82D8B),
                AppItem("shopee", "Shopee", badge = "Sale", accentColor = 0xFFEE4D2D),
                AppItem("grab", "Grab", accentColor = 0xFF00B14F),
                AppItem("vcb", "Vietcombank", accentColor = 0xFF1E8449),
                AppItem("vneid", "VNeID", accentColor = 0xFFC0392B),
                AppItem("tiktok", "TikTok", accentColor = 0xFF1C1C1E),
                AppItem("fpt", "FPT Play", accentColor = 0xFFFF6B00),
                AppItem("phone", "Điện thoại", accentColor = 0xFF34C759),
                AppItem("sms", "Tin nhắn", badge = "2", accentColor = 0xFF0A84FF),
                AppItem("camera", "Máy ảnh", accentColor = 0xFF8E8E93),
                AppItem("gallery", "Thư viện", accentColor = 0xFF5E5CE6),
                AppItem("maps", "Bản đồ", accentColor = 0xFF32ADE6),
                AppItem("notes", "Ghi chú", accentColor = 0xFFFFD60A),
                AppItem("browser", "Trình duyệt", accentColor = 0xFF007AFF),
                AppItem("ai", "Trợ lý AI", badge = "AI", accentColor = 0xFFAF52DE)
            )
        }

        val appMap = apps.associateBy { it.id }
        val dockIds = apps.take(4).map { it.id }

        val placements = mutableListOf<PlacedItem>()
        val cols = 4
        val perPage = 12
        apps.forEachIndexed { index, app ->
            val page = index / perPage
            val slot = index % perPage
            val col = slot % cols
            val row = slot / cols
            val nx = 0.06f + col * 0.235f
            val ny = 0.05f + row * 0.22f
            placements.add(
                PlacedItem(
                    itemId = app.id,
                    isFolder = false,
                    pageIndex = page,
                    normX = nx.coerceIn(0.02f, 0.78f),
                    normY = ny.coerceIn(0.02f, 0.80f)
                )
            )
        }

        val pageCount = maxOf(2, ((apps.size - 1) / perPage) + 1)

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
                put("accentColor", app.accentColor)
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
            wallpaperPresetId = pObj.optString("wallpaperPresetId", "obsidian"),
            customWallpaperUri = pObj.optString("customWallpaperUri", "").ifBlank { null },
            wallpaperBlurDp = pObj.optDouble("wallpaperBlurDp", 8.0).toFloat()
        )

        val apps = mutableMapOf<String, AppItem>()
        val appsArr = root.optJSONArray("apps") ?: JSONArray()
        for (i in 0 until appsArr.length()) {
            val o = appsArr.getJSONObject(i)
            val app = AppItem(
                id = o.getString("id"),
                label = o.getString("label"),
                packageName = o.optString("packageName", "").ifBlank { null },
                badge = o.optString("badge", "").ifBlank { null },
                accentColor = o.optLong("accentColor", 0xFF3B82F6),
                isCustom = o.optBoolean("isCustom", false)
            )
            apps[app.id] = app
        }

        val folders = mutableMapOf<String, FolderItem>()
        val fArr = root.optJSONArray("folders") ?: JSONArray()
        for (i in 0 until fArr.length()) {
            val o = fArr.getJSONObject(i)
            val ids = mutableListOf<String>()
            val idArr = o.optJSONArray("appIds") ?: JSONArray()
            for (j in 0 until idArr.length()) ids.add(idArr.getString(j))
            val folder = FolderItem(o.getString("id"), o.optString("name", "Thư mục"), ids)
            folders[folder.id] = folder
        }

        val placements = mutableListOf<PlacedItem>()
        val plArr = root.optJSONArray("placements") ?: JSONArray()
        for (i in 0 until plArr.length()) {
            val o = plArr.getJSONObject(i)
            placements.add(
                PlacedItem(
                    itemId = o.getString("itemId"),
                    isFolder = o.optBoolean("isFolder", false),
                    pageIndex = o.optInt("pageIndex", 0),
                    normX = o.optDouble("normX", 0.06).toFloat(),
                    normY = o.optDouble("normY", 0.06).toFloat()
                )
            )
        }

        val dock = mutableListOf<String>()
        val dArr = root.optJSONArray("dockAppIds") ?: JSONArray()
        for (i in 0 until dArr.length()) dock.add(dArr.getString(i))

        val removed = mutableListOf<String>()
        val rArr = root.optJSONArray("removedAppIds") ?: JSONArray()
        for (i in 0 until rArr.length()) removed.add(rArr.getString(i))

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
