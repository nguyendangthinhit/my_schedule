package com.example.sync

import org.json.JSONException
import org.json.JSONObject

/**
 * Đọc mã QR kết nối đồng bộ (doc 14 mục 8.1): `{ "url": "<địa chỉ agent lịch>", "token": "<token đồng bộ>" }`.
 * Nội dung QR là dữ liệu, không phải lệnh: chỉ nhận đúng hai trường, url phải HTTPS.
 */
object SyncQrPayload {
    sealed class Result {
        data class Ok(val credentials: SyncCredentials) : Result()
        data class Invalid(val reason: String) : Result()
    }

    fun parse(text: String?): Result {
        if (text.isNullOrBlank()) return Result.Invalid("Không đọc được mã QR")
        val json = try {
            JSONObject(text.trim())
        } catch (e: JSONException) {
            return Result.Invalid("Đây không phải mã kết nối đồng bộ")
        }
        val url = json.optString("url").trim()
        val token = json.optString("token").trim()
        return when {
            // Mã ghép app agent (repo Agent) trỏ tới relay WebSocket, không phải agent lịch
            url.startsWith("wss://") -> Result.Invalid("Đây là mã của app agent, không phải mã đồng bộ lịch")
            url.isEmpty() || token.isEmpty() -> Result.Invalid("Mã QR thiếu địa chỉ hoặc token")
            !url.startsWith("https://") -> Result.Invalid("Địa chỉ agent lịch phải dùng HTTPS")
            token.any { it.isWhitespace() } -> Result.Invalid("Token không hợp lệ")
            else -> Result.Ok(SyncCredentials(url, token))
        }
    }
}
