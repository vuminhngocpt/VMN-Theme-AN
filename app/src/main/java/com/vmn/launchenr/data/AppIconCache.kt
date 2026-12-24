package com.vmn.launchenr.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

object AppIconCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val memoryCache = object : LruCache<String, ImageBitmap>(128) {}
    private val loadingPackages = ConcurrentHashMap.newKeySet<String>()
    private val listeners = ConcurrentHashMap<String, MutableSet<(ImageBitmap?) -> Unit>>()

    fun getIcon(context: Context, packageName: String?): ImageBitmap? {
        val pkg = packageName ?: return null
        memoryCache.get(pkg)?.let { return it }

        if (loadingPackages.add(pkg)) {
            val appContext = context.applicationContext
            scope.launch {
                val decoded = runCatching {
                    val drawable = appContext.packageManager.getApplicationIcon(pkg)
                    drawableToBitmap(drawable).asImageBitmap()
                }.getOrNull()

                if (decoded != null) {
                    memoryCache.put(pkg, decoded)
                }
                loadingPackages.remove(pkg)

                val callbacks = listeners.remove(pkg).orEmpty()
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    callbacks.forEach { it(decoded) }
                }
            }
        }
        return null
    }

    fun registerListener(packageName: String?, onLoaded: (ImageBitmap?) -> Unit) {
        val pkg = packageName ?: return
        memoryCache.get(pkg)?.let {
            onLoaded(it)
            return
        }
        listeners.computeIfAbsent(pkg) { ConcurrentHashMap.newKeySet() }.add(onLoaded)
    }

    fun unregisterListener(packageName: String?, onLoaded: (ImageBitmap?) -> Unit) {
        val pkg = packageName ?: return
        listeners[pkg]?.remove(onLoaded)
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
