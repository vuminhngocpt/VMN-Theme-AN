package com.vmn.launchenr.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.vmn.launchenr.model.ThemeMode

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFD479),
    surface = Color(0xFF141821),
    onSurface = Color(0xFFF5F7FA),
    background = Color(0xFF0A0D14),
    onBackground = Color(0xFFF5F7FA)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0066CC),
    surface = Color(0xFFF3F6FB),
    onSurface = Color(0xFF111827),
    background = Color(0xFFEAF0F8),
    onBackground = Color(0xFF111827)
)

@Composable
fun VMNLaunchenrTheme(
    mode: ThemeMode,
    content: @Composable () -> Unit
) {
    val useDark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        content = content
    )
}
