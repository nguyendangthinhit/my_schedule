package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sync.SyncConnection
import com.example.ui.theme.PrimaryPurple
import com.example.viewmodel.SyncSettingsUiState
import com.example.viewmodel.SyncSettingsViewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mục "Đồng bộ lịch" trong Cài đặt: quét QR do lệnh trên laptop in ra để kết nối agent lịch (doc 14 mục 8.1),
 * "Đồng bộ ngay", kiểm tra kết nối, trạng thái lần cuối, số dòng chờ/lỗi, cảnh báo lệch giờ (mục 4.4, 7).
 * Quét bằng ZXing ngay trên máy, không cần Google Play Services (máy Redmi ROM nội địa).
 */
@Composable
fun SyncSettingsCard(viewModel: SyncSettingsViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        // contents == null: người dùng huỷ quét
        if (result.contents != null) viewModel.onQrScanned(result.contents)
    }
    val launchScan = {
        scanLauncher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Quét mã QR kết nối in trên terminal laptop")
                .setBeepEnabled(false)
                .setOrientationLocked(true) // giữ dọc theo manifest (CaptureActivity: portrait)
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth().testTag("sync_settings_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudSync, contentDescription = null, tint = PrimaryPurple, modifier = Modifier.size(22.dp))
                Text(
                    "  Đồng bộ lịch với agent",
                    fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface
                )
            }
            SyncStatusLines(state)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = launchScan,
                    enabled = !state.busy,
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (state.connectedHost == null) "  Kết nối (quét QR)" else "  Quét lại QR", fontSize = 13.sp)
                }
                if (state.connectedHost != null) {
                    OutlinedButton(onClick = viewModel::syncNow, enabled = !state.busy) {
                        Text("Đồng bộ ngay", fontSize = 13.sp)
                    }
                }
            }
            if (state.connectedHost != null) {
                OutlinedButton(onClick = viewModel::checkConnection, enabled = !state.busy) {
                    Text("Kiểm tra kết nối", fontSize = 13.sp)
                }
            }
            if (state.busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            state.notice?.let {
                Spacer(modifier = Modifier.height(2.dp))
                Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SyncStatusLines(state: SyncSettingsUiState) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val warn = Color(0xFFDC2626)
    when {
        state.connectedHost == null -> Text(
            "Chưa kết nối. Lịch chỉ nằm trên máy. Chạy lệnh tạo token trên laptop rồi quét mã QR.",
            fontSize = 12.sp, color = muted
        )
        state.authFailed -> Text("Token bị từ chối hoặc đã thu hồi. Hãy tạo token mới và quét lại.", fontSize = 12.sp, color = warn)
        else -> Text("Đã kết nối: ${state.connectedHost}", fontSize = 12.sp, color = muted)
    }
    if (state.connectedHost == null) return
    val last = state.lastRunAt?.let { SimpleDateFormat("HH:mm dd/MM", Locale.getDefault()).format(Date(it)) }
    Text(
        when {
            last == null -> "Chưa đồng bộ lần nào"
            state.lastRunOk == true -> "Lần cuối $last: ổn (${state.lastRunMessage.orEmpty()})"
            else -> "Lần cuối $last: lỗi (${state.lastRunMessage.orEmpty()})"
        },
        fontSize = 12.sp, color = if (state.lastRunOk == false) warn else muted
    )
    Text("Chờ đẩy lên: ${state.pendingRows} dòng · Bị từ chối: ${state.rejectedRows} dòng", fontSize = 12.sp,
        color = if (state.rejectedRows > 0) warn else muted)
    if (SyncConnection.isSkewTooLarge(state.clockSkewMs)) {
        Text(
            "Đồng hồ máy lệch giờ server hơn 2 phút: xung đột có thể phân xử sai. Bật giờ tự động trong cài đặt máy.",
            fontSize = 12.sp, color = warn
        )
    }
}
