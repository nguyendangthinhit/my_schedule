package com.example.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MyApplication
import com.example.network.WeatherRefresh
import java.util.concurrent.TimeUnit

/** Chạy một lần đồng bộ nền; lỗi mạng/5xx thì để WorkManager thử lại với backoff. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? MyApplication ?: return Result.failure()
        val outcome = app.syncEngine.sync()
        // Nhờ cùng nhịp này để widget có dự báo mới khi không mở app, kể cả khi chưa kết nối agent lịch
        WeatherRefresh.inBackgroundIfStale(app, app.repository)
        return when (outcome) {
            is SyncOutcome.Success, is SyncOutcome.Skipped -> Result.success()
            SyncOutcome.AuthFailed -> Result.failure()
            is SyncOutcome.Failed -> if (outcome.retryable) Result.retry() else Result.failure()
        }
    }
}

/**
 * Khi nào đồng bộ (doc 14 mục 4.4): định kỳ 15 phút khi có mạng; vài giây sau mỗi lần người dùng ghi
 * (gộp nhiều lần ghi liên tiếp); khi mở app. Trong lúc app đang hiện thì [LiveSync] lo thêm; máy nằm yên lâu thì [SyncAlarmReceiver] lo. Chưa có token thì worker tự bỏ qua.
 */
object SyncScheduler {
    private const val TAG = "CalendarSync"
    private const val PERIODIC_WORK = "calendar_sync_periodic"
    private const val NOW_WORK = "calendar_sync_now"
    private const val AFTER_WRITE_WORK = "calendar_sync_after_write"
    const val AFTER_WRITE_DELAY_SECONDS = 2L

    private val networkConstraint = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun schedulePeriodic(context: Context) = safely {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraint)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * `delaySeconds = 0` (mở app): KEEP, không huỷ lần đang chạy (onStart gọi cả khi xoay màn hình).
     * Có độ trễ (sau khi ghi): REPLACE = debounce, nhiều lần ghi liên tiếp gộp thành một lần đồng bộ.
     * Hai tên việc khác nhau; Mutex trong SyncEngine bảo đảm không chạy chồng.
     */
    fun requestSync(context: Context, delaySeconds: Long = 0) = safely {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(networkConstraint)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                if (delaySeconds == 0L) NOW_WORK else AFTER_WRITE_WORK,
                if (delaySeconds == 0L) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE,
                request
            )
    }

    // WorkManager chưa khởi tạo (ví dụ trong unit test) không được làm sập app
    private inline fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Không hẹn được đồng bộ: ${e.message}")
        }
    }
}
