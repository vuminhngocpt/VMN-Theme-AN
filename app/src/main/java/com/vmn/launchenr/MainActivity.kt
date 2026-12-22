package com.vmn.launchenr

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.vmn.launchenr.data.LauncherRepository
import com.vmn.launchenr.model.RefreshMode
import com.vmn.launchenr.ui.LauncherScreen
import com.vmn.launchenr.ui.theme.VMNLaunchenrTheme

class MainActivity : ComponentActivity() {

    private lateinit var repository: LauncherRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = LauncherRepository(applicationContext)

        setContent {
            var state by remember { mutableStateOf(repository.loadState()) }

            LaunchedEffect(state.prefs.refreshMode) {
                applyRefreshRate(state.prefs.refreshMode)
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
                    }
                )
            }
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
