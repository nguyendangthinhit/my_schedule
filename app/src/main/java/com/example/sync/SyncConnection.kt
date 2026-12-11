package com.example.sync

import retrofit2.HttpException
import java.io.IOException
import kotlin.math.abs

/**
 * Kết nối điện thoại với agent lịch (doc 14 mục 8.1) và kiểm tra kết nối/lệch đồng hồ (mục 3.3, 7).
 * Thử `/sync/v1/status` bằng token mới trước; chỉ lưu khi agent lịch chấp nhận.
 */
class SyncConnection internal constructor(
    private val engine: SyncEngine,
    private val credentials: SyncCredentialsStore,
    private val state: SyncStateStore,
    private val apiFactory: (SyncCredentials) -> SyncApi,
    private val clock: () -> Long = System::currentTimeMillis
) {
    sealed class Result {
        /** `clockSkewMs`: giờ server trừ giờ máy; null nếu server không trả giờ. */
        data class Ok(val clockSkewMs: Long?) : Result()
        data class Error(val message: String) : Result()
    }

    /** Quét QR -> thử kết nối -> lưu vào Keystore, xoá con trỏ cũ -> đồng bộ lần đầu. */
    suspend fun connectFromQr(qrText: String?): Result {
        val parsed = SyncQrPayload.parse(qrText)
        if (parsed is SyncQrPayload.Result.Invalid) return Result.Error(parsed.reason)
        val newCredentials = (parsed as SyncQrPayload.Result.Ok).credentials
        val check = checkStatus(newCredentials)
        if (check is Result.Ok) {
            engine.connect(newCredentials)
            engine.sync()
        }
        return check
    }

    /** Nút "Kiểm tra kết nối": dùng token đang lưu. */
    suspend fun checkCurrent(): Result {
        val current = credentials.load() ?: return Result.Error("Chưa kết nối")
        return checkStatus(current)
    }

    private suspend fun checkStatus(creds: SyncCredentials): Result = try {
        val sentAt = clock()
        val serverTime = apiFactory(creds).status().serverTime
        val receivedAt = clock()
        val skew = serverTime?.let { it - (sentAt + receivedAt) / 2 }
        state.setClockSkew(skew)
        Result.Ok(skew)
    } catch (e: HttpException) {
        Result.Error(if (e.code() == 401) "Token sai hoặc đã bị thu hồi" else "Agent lịch báo lỗi HTTP ${e.code()}")
    } catch (e: IOException) {
        Result.Error("Không kết nối được agent lịch, kiểm tra mạng")
    } catch (e: IllegalArgumentException) {
        Result.Error(e.message ?: "Địa chỉ không hợp lệ")
    }

    companion object {
        /** Lệch quá 2 phút thì cảnh báo, chưa tự bù (doc 14 mục 7). */
        const val CLOCK_SKEW_WARNING_MS = 2 * 60 * 1000L

        fun isSkewTooLarge(skewMs: Long?) = skewMs != null && abs(skewMs) > CLOCK_SKEW_WARNING_MS
    }
}
