package com.vmn.launchenr.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vmn.launchenr.model.*

@Composable
fun SettingsSheet(
    state: LauncherState,
    onDismiss: () -> Unit,
    onUpdatePrefs: (LauncherPrefs) -> Unit,
    onAddPage: () -> Unit,
    onResetDefault: () -> Unit
) {
    val prefs = state.prefs
    val isLight = prefs.themeMode == ThemeMode.LIGHT

    val backgroundColor = if (isLight) Color(0xFFF6F8FC) else Color(0xFF121620)
    val cardColor = if (isLight) Color.White else Color(0xFF1C2230)
    val borderColor = if (isLight) Color(0xFFE2E8F0) else Color.White.copy(alpha = 0.12f)
    val textColor = if (isLight) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val mutedColor = textColor.copy(alpha = 0.68f)
    val accentColor = MaterialTheme.colorScheme.primary

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val view = LocalView.current
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { window ->
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                @Suppress("DEPRECATION")
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isStatusBarContrastEnforced = false
                    window.isNavigationBarContrastEnforced = false
                }
                window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = isLight
                controller.isAppearanceLightNavigationBars = isLight
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (prefs.fullScreenMode) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Cài đặt VMN Launchenr",
                        color = textColor,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng",
                            tint = textColor
                        )
                    }
                }

                // Nội dung cuộn
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Theme Mode
                    Text(
                        text = "Giao diện",
                        color = textColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = prefs.themeMode == mode
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdatePrefs(prefs.copy(themeMode = mode)) },
                                label = {
                                    Text(
                                        text = mode.label,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else textColor
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = cardColor,
                                    selectedContainerColor = accentColor
                                )
                            )
                        }
                    }

                    // Refresh Rate
                    Text(
                        text = "Tần số quét & Chuyển động",
                        color = textColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RefreshMode.entries.forEach { mode ->
                            val selected = prefs.refreshMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (selected) accentColor.copy(alpha = 0.18f) else cardColor
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) accentColor else borderColor,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onUpdatePrefs(prefs.copy(refreshMode = mode)) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = mode.label,
                                    color = textColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                RadioButton(
                                    selected = selected,
                                    onClick = { onUpdatePrefs(prefs.copy(refreshMode = mode)) }
                                )
                            }
                        }
                    }

                    // Full-screen immersion
                    SettingSwitchCard(
                        title = "Toàn màn hình",
                        subtitle = "Ẩn thanh trạng thái & điều hướng, vuốt mép để mở tạm",
                        checked = prefs.fullScreenMode,
                        cardColor = cardColor,
                        borderColor = borderColor,
                        textColor = textColor,
                        mutedColor = mutedColor,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(fullScreenMode = it)) }
                    )

                    // FPS Counter
                    SettingSwitchCard(
                        title = "Hiển thị FPS trực tiếp",
                        subtitle = "Hiện bộ đếm khung hình ở góc trên bên phải",
                        checked = prefs.showFps,
                        cardColor = cardColor,
                        borderColor = borderColor,
                        textColor = textColor,
                        mutedColor = mutedColor,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(showFps = it)) }
                    )

                    // System Wallpaper Sync
                    SettingSwitchCard(
                        title = "Theo hình nền máy",
                        subtitle = "Tự đồng bộ theo hình nền hệ thống (tự dùng preset nếu máy chặn)",
                        checked = prefs.useSystemWallpaper,
                        cardColor = cardColor,
                        borderColor = borderColor,
                        textColor = textColor,
                        mutedColor = mutedColor,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(useSystemWallpaper = it)) }
                    )

                    // Wallpaper Presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Hình nền Liquid Glass",
                            color = textColor,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        if (prefs.useSystemWallpaper) {
                            Text(
                                text = "Đang làm fallback",
                                color = mutedColor,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.alpha(if (prefs.useSystemWallpaper) 0.72f else 1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DEFAULT_WALLPAPER_PRESETS.chunked(3).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { preset ->
                                    val selected = prefs.wallpaperPresetId == preset.id
                                    val isPresetLight = preset.id.equals("pearl", ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(64.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color(preset.startColor), Color(preset.endColor))
                                                )
                                            )
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) accentColor else Color.White.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            .clickable {
                                                onUpdatePrefs(
                                                    prefs.copy(
                                                        wallpaperPresetId = preset.id,
                                                        useSystemWallpaper = false
                                                    )
                                                )
                                            }
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = preset.name.split(" ").first(),
                                            color = if (isPresetLight) Color(0xFF0F172A) else Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = if (isPresetLight) Color(0xFF0F172A) else accentColor,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Blur slider
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardColor)
                            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Độ mờ hậu cảnh: ${prefs.wallpaperBlurDp.toInt()} dp",
                            color = textColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Slider(
                            value = prefs.wallpaperBlurDp,
                            onValueChange = { onUpdatePrefs(prefs.copy(wallpaperBlurDp = it)) },
                            valueRange = 0f..24f
                        )
                    }

                    // Reset
                    OutlinedButton(
                        onClick = onResetDefault,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = Color(0xFFFF453A),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Khôi phục bố cục mặc định", color = Color(0xFFFF453A))
                    }

                    Spacer(Modifier.height(6.dp))
                }

                // Thanh nút đáy cố định
                HorizontalDivider(thickness = 1.dp, color = borderColor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(backgroundColor)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onAddPage,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text("+ Thêm trang", color = textColor, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text("Đóng", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    cardColor: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = mutedColor, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
