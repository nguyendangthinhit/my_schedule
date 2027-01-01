package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException

/**
 * Tự đồng bộ liên tục trong lúc app đang hiện trên màn hình, để lịch agent hoặc máy khác vừa thêm, sửa, xoá tự hiện ra
 * mà không phải bấm "Đồng bộ ngay". Không đi qua WorkManager: việc nền sau khi lỗi có thể phải chờ rất lâu mới chạy lại.
 * Lúc app đóng thì theo nhịp 15 phút của [SyncAlarmReceiver] (máy Redmi không có FCM để server gọi dậy).
 */
internal class LiveSync(
    private val isOnline: () -> Boolean,
    private val sync: suspend () -> SyncOutcome
) {
    /** Chạy tới khi coroutine bị huỷ (app rời màn hình). Chờ trước rồi mới đồng bộ: lúc mở app đã có một lần riêng. */
    suspend fun run() {
        var wait = INTERVAL_MS
        while (true) {
            delay(wait)
            wait = turn(wait)
        }
    }

    /**
     * Một lượt, trả về thời gian chờ tới lượt sau. Mất mạng thì bỏ lượt, không ghi lỗi vào Cài đặt.
     * Vòng này chạy trong Activity: lỗi lọt ra ngoài (hỏi trạng thái mạng, đọc Keystore, ghi DataStore...) sẽ làm sập app.
     */
    private suspend fun turn(wait: Long): Long = try {
        if (isOnline()) nextWait(wait, sync()) else wait
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("CalendarSync", "Tự đồng bộ lỗi: ${e.javaClass.simpleName}")
        nextWait(wait, SyncOutcome.Failed(retryable = true, message = "Lỗi: ${e.javaClass.simpleName}"))
    }

    companion object {
        /** Mỗi lượt 5 yêu cầu kéo, tức 20 yêu cầu/phút; agent lịch giới hạn 120/phút. */
        const val INTERVAL_MS = 15_000L
        const val MAX_WAIT_MS = 5 * 60_000L

        /** Server lỗi thì giãn dần để không dồn thêm tải; ổn lại thì về nhịp thường. */
        fun nextWait(current: Long, outcome: SyncOutcome): Long =
            if (outcome is SyncOutcome.Failed) minOf(current * 2, MAX_WAIT_MS) else INTERVAL_MS

        fun isOnline(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
            return manager.getNetworkCapabilities(manager.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
    }
}
