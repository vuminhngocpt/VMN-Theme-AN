package com.vmn.launchenr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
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
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Cài đặt VMN Launchenr", fontSize = 19.sp, fontWeight = FontWeight.Bold)

            // Theme Mode
            Text("Giao diện", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.themeMode == mode,
                        onClick = { onUpdatePrefs(prefs.copy(themeMode = mode)) },
                        label = { Text(mode.label) }
                    )
                }
            }

            // Refresh Rate
            Text("Tần số quét & Chuyển động", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RefreshMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (prefs.refreshMode == mode) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                else Color.White.copy(alpha = 0.06f)
                            )
                            .clickable { onUpdatePrefs(prefs.copy(refreshMode = mode)) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(mode.label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        RadioButton(selected = prefs.refreshMode == mode, onClick = { onUpdatePrefs(prefs.copy(refreshMode = mode)) })
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hiển thị FPS trực tiếp", fontSize = 14.sp)
                Switch(checked = prefs.showFps, onCheckedChange = { onUpdatePrefs(prefs.copy(showFps = it)) })
            }

            // Wallpaper Presets
            Text("Hình nền Liquid Glass", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            DEFAULT_WALLPAPER_PRESETS.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { preset ->
                        val selected = prefs.wallpaperPresetId == preset.id
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brush.verticalGradient(listOf(Color(preset.startColor), Color(preset.endColor))))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onUpdatePrefs(prefs.copy(wallpaperPresetId = preset.id)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(preset.name.split(" ").first(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Text("Độ mờ hậu cảnh: ${prefs.wallpaperBlurDp.toInt()} dp", fontSize = 13.sp)
            Slider(
                value = prefs.wallpaperBlurDp,
                onValueChange = { onUpdatePrefs(prefs.copy(wallpaperBlurDp = it)) },
                valueRange = 0f..24f
            )

            // Page & Reset Actions
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onAddPage, modifier = Modifier.weight(1f)) {
                    Text("+ Thêm trang")
                }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Đóng")
                }
            }

            TextButton(onClick = onResetDefault, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Khôi phục bố cục mặc định", color = Color(0xFFFF453A))
            }
        }
    }
}
