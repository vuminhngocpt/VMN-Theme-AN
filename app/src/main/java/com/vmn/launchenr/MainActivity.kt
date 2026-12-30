package com.vmn.launchenr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vmn.launchenr.data.LauncherRepository
import com.vmn.launchenr.data.SystemWallpaperProvider
import com.vmn.launchenr.model.RefreshMode
import com.vmn.launchenr.service.RecentsAccessibilityService
import com.vmn.launchenr.ui.LauncherScreen
import com.vmn.launchenr.ui.theme.VMNLaunchenrTheme

class MainActivity : ComponentActivity() {

    private lateinit var repository: LauncherRepository
    private var currentFullScreenMode: Boolean = false
    private var wallpaperReceiverRegistered: Boolean = false

    private val wallpaperChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_WALLPAPER_CHANGED) {
                SystemWallpaperProvider.invalidate(applicationContext)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = LauncherRepository(applicationContext)

        registerWallpaperReceiver()

        setContent {
            var state by remember { mutableStateOf(repository.loadState()) }

            LaunchedEffect(state.prefs.refreshMode) {
                applyRefreshRate(state.prefs.refreshMode)
            }

            LaunchedEffect(state.prefs.fullScreenMode) {
                currentFullScreenMode = state.prefs.fullScreenMode
                applyFullScreenMode(state.prefs.fullScreenMode)
            }

            VMNLaunchenrTheme(mode = state.prefs.themeMode) {
                LauncherScreen(
                    state = state,
                    onStateChange = { updated ->
                        state = updated
                        repository.saveState(updated)
                    },
                    onResetDefault = {
                        val fresh = repository.resetToDefault()
                        state = fresh
                    },
                    onOpenRecents = {
                        openSystemRecentsOrSettings()
                    }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyFullScreenMode(currentFullScreenMode)
        }
    }

    override fun onDestroy() {
        unregisterWallpaperReceiver()
        super.onDestroy()
    }

    private fun registerWallpaperReceiver() {
        if (wallpaperReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                this,
                wallpaperChangedReceiver,
                IntentFilter(Intent.ACTION_WALLPAPER_CHANGED),
                ContextCompat.RECEIVER_EXPORTED
            )
            wallpaperReceiverRegistered = true
        }
    }

    private fun unregisterWallpaperReceiver() {
        if (!wallpaperReceiverRegistered) return
        runCatching {
            unregisterReceiver(wallpaperChangedReceiver)
        }
        wallpaperReceiverRegistered = false
    }

    private fun openSystemRecentsOrSettings() {
        if (RecentsAccessibilityService.openRecents()) return

        Toast.makeText(
            this,
            "Hãy bật Trợ năng cho VMN Launchenr để vuốt mở Đa nhiệm",
            Toast.LENGTH_SHORT
        ).show()

        runCatching {
            startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun applyFullScreenMode(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun applyRefreshRate(mode: RefreshMode) {
        val params = window.attributes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val supported = display?.supportedModes.orEmpty()
            val targetMode = when (mode) {
                RefreshMode.AUTO -> null
                RefreshMode.ECO_60 -> supported.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }
                RefreshMode.MAX_120 -> supported.maxByOrNull { it.refreshRate }
            }
            params.preferredDisplayModeId = targetMode?.modeId ?: 0
        } else {
            params.preferredRefreshRate = mode.targetHz
        }
        window.attributes = params
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
    }
}
