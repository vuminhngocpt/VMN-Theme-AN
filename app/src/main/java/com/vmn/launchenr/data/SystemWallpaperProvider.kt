package com.vmn.launchenr.data

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

object SystemWallpaperProvider {
    private const val CACHE_KEY = "system_wallpaper"
    private const val MAX_DIMENSION_PX = 1080

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Lưu tối đa 1 bitmap hình nền hệ thống (tính theo KB ước lượng để tránh OOM trên máy yếu)
    private val cache = object : LruCache<String, ImageBitmap>(1) {}
    private val version = AtomicInteger(0)
    private val listeners = ConcurrentHashMap<Int, (ImageBitmap?) -> Unit>()
    private val listenerSeq = AtomicInteger(0)

    @Volatile
    private var isLoading = false

    fun currentVersion(): Int = version.get()

    fun getCached(): ImageBitmap? = cache.get(CACHE_KEY)

    fun registerListener(onLoaded: (ImageBitmap?) -> Unit): Int {
        val id = listenerSeq.incrementAndGet()
        listeners[id] = onLoaded
        cache.get(CACHE_KEY)?.let { onLoaded(it) }
        return id
    }

    fun unregisterListener(id: Int) {
        listeners.remove(id)
    }

    fun requestLoad(context: Context, forceReload: Boolean = false): ImageBitmap? {
        if (!forceReload) {
            cache.get(CACHE_KEY)?.let { return it }
        }
        if (isLoading) return cache.get(CACHE_KEY)

        isLoading = true
        val appContext = context.applicationContext
        val requestedVersion = version.get()

        scope.launch {
            val loaded = runCatching { decodeSystemWallpaper(appContext) }.getOrNull()
            try {
                if (loaded != null && version.get() == requestedVersion) {
                    cache.put(CACHE_KEY, loaded)
                } else if (loaded == null && forceReload) {
                    cache.remove(CACHE_KEY)
                }
                val callbacks = listeners.values.toList()
                withContext(Dispatchers.Main) {
                    callbacks.forEach { cb -> runCatching { cb(loaded) } }
                }
            } finally {
                isLoading = false
            }
        }
        return cache.get(CACHE_KEY)
    }

    fun invalidate(context: Context? = null) {
        version.incrementAndGet()
        cache.remove(CACHE_KEY)
        if (context != null) {
            requestLoad(context, forceReload = true)
        } else {
            val callbacks = listeners.values.toList()
            scope.launch(Dispatchers.Main) {
                callbacks.forEach { cb -> runCatching { cb(null) } }
            }
        }
    }

    private fun decodeSystemWallpaper(context: Context): ImageBitmap? {
        val wm = runCatching { WallpaperManager.getInstance(context) }.getOrNull() ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !wm.isWallpaperSupported) {
            return null
        }

        val drawable: Drawable = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                wm.getDrawable(WallpaperManager.FLAG_SYSTEM)
            } else {
                @Suppress("DEPRECATION")
                wm.drawable ?: wm.peekDrawable()
            }
        }.getOrNull() ?: return null

        val bitmap = drawableToScaledBitmap(drawable, MAX_DIMENSION_PX) ?: return null
        return runCatching { bitmap.asImageBitmap() }.getOrNull()
    }

    private fun drawableToScaledBitmap(drawable: Drawable, maxDim: Int): Bitmap? {
        if (drawable is BitmapDrawable) {
            val src = drawable.bitmap
            if (src != null && !src.isRecycled) {
                return scaleIfNeeded(src, maxDim)
            }
        }

        val rawW = drawable.intrinsicWidth
        val rawH = drawable.intrinsicHeight
        val (targetW, targetH) = if (rawW > 0 && rawH > 0) {
            computeScaledSize(rawW, rawH, maxDim)
        } else {
            maxDim / 2 to maxDim
        }

        val bitmap = runCatching {
            Bitmap.createBitmap(targetW.coerceAtLeast(1), targetH.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null

        val canvas = Canvas(bitmap)
        val oldBounds = drawable.bounds.let { android.graphics.Rect(it) }
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        drawable.setBounds(oldBounds)
        return bitmap
    }

    private fun scaleIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val largest = max(src.width, src.height)
        if (largest <= maxDim) return src
        val (w, h) = computeScaledSize(src.width, src.height, maxDim)
        return runCatching { Bitmap.createScaledBitmap(src, w, h, true) }.getOrDefault(src)
    }

    private fun computeScaledSize(width: Int, height: Int, maxDim: Int): Pair<Int, Int> {
        val largest = max(width, height).toFloat()
        if (largest <= maxDim) return width to height
        val scale = maxDim / largest
        return max(1, (width * scale).toInt()) to max(1, (height * scale).toInt())
    }
}
