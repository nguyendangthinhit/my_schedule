package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.MyApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Đặt lại toàn bộ chuông nhắc khi Android đã xóa chúng:
 * - khởi động lại máy (BOOT_COMPLETED, và QUICKBOOT_POWERON của một số hãng như Xiaomi/HTC);
 * - cập nhật/cài đè app (MY_PACKAGE_REPLACED): AlarmManager cũng xóa báo thức của app khi app bị thay.
 *
 * Dùng goAsync() để hệ thống giữ tiến trình đến khi đặt lại xong. Không phụ thuộc Google Play Services
 * (cần cho ROM nội địa của Xiaomi). Lưu ý: HyperOS/MIUI vẫn có thể chặn receiver này nếu app chưa được
 * bật "Tự khởi động"; code không tự bật được, xem docs/deployment.md.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED_ACTIONS) return
        val app = context.applicationContext as? MyApplication ?: return

        val pending: PendingResult? = goAsync() // null khi gọi trực tiếp (ví dụ trong test)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, app.repository)
            } catch (e: Exception) {
                Log.w(TAG, "Không đặt lại được chuông sau ${intent.action}: ${e.message}")
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"

        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON"
        )
    }
}
