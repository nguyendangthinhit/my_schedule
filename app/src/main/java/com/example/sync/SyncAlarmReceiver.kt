package com.example.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.MyApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Đồng bộ khi app đóng và máy nằm yên: cứ 15 phút báo thức đánh thức app một lần để kéo lịch mới về và đặt chuông.
 * WorkManager không đủ: máy để yên lâu (Doze) thì Android dồn việc nền lại, có thể chậm nhiều giờ, nên việc hẹn lúc 17h
 * được agent thêm lúc 13h có thể không kịp kêu. Báo thức kiểu "while idle" vẫn chạy trong Doze và không cần FCM.
 */
class SyncAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? MyApplication ?: return
        val pending: PendingResult? = goAsync() // null khi gọi trực tiếp trong test
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Chưa kết nối agent lịch thì thôi đánh thức máy; lần rời app sau sẽ hẹn lại
                if (app.syncCredentials.load() == null) return@launch
                schedule(app)
                withTimeoutOrNull(MAX_RUN_MS) { app.syncEngine.sync() }
            } catch (e: Exception) {
                Log.w(TAG, "Đồng bộ theo báo thức lỗi: ${e.javaClass.simpleName}")
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        private const val TAG = "CalendarSync"
        const val INTERVAL_MS = 15 * 60_000L
        /** Android cho receiver chạy nền tối đa 60 giây. */
        private const val MAX_RUN_MS = 45_000L

        /** Hẹn lượt kế tiếp sau 15 phút; gọi lại thì thay lượt đang hẹn. */
        fun schedule(context: Context) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val pendingIntent = PendingIntent.getBroadcast(
                context, 0, Intent(context, SyncAlarmReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val at = System.currentTimeMillis() + INTERVAL_MS
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
            } catch (e: SecurityException) { // người dùng đã thu quyền báo thức chính xác
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
            }
        }
    }
}
