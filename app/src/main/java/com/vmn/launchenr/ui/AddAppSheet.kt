package com.vmn.launchenr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.vmn.launchenr.model.LauncherState

@Composable
fun AddAppSheet(
    state: LauncherState,
    currentPage: Int,
    onDismiss: () -> Unit,
    onRestoreApp: (String) -> Unit
) {
    val removedApps = state.removedAppIds.mapNotNull { state.apps[it] }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Thêm ứng dụng (Trang ${currentPage + 1})", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (removedApps.isEmpty()) {
                Text("Không có ứng dụng nào đã gỡ.", fontSize = 13.sp, color = Color.Gray)
            } else {
                removedApps.forEach { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { onRestoreApp(app.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(app.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("+ Khôi phục", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    }
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text("Đóng")
            }
        }
    }
}
