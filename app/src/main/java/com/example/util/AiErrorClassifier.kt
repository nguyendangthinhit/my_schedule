package com.example.util

import org.json.JSONObject
import retrofit2.HttpException

enum class AiErrorKind { INVALID_KEY, RATE_LIMIT, OVERLOADED, OTHER }

/** Phân loại lỗi gọi Gemini/Groq và soạn câu báo cho người dùng. */
object AiErrorClassifier {

    fun kindOf(e: Throwable): AiErrorKind {
        if (e !is HttpException) return AiErrorKind.OTHER
        return when (e.code()) {
            401 -> AiErrorKind.INVALID_KEY
            // Gemini báo key sai/hết hạn bằng 400, key bị khoá bằng 403; Groq báo tài khoản bị khoá bằng 400.
            // Các lỗi 400/403 khác không phải do key.
            400, 403 -> if (isAboutApiKey(errorBody(e))) AiErrorKind.INVALID_KEY else AiErrorKind.OTHER
            429 -> AiErrorKind.RATE_LIMIT
            502, 503, 504 -> AiErrorKind.OVERLOADED
            else -> AiErrorKind.OTHER
        }
    }

    /** Key khác có thể chạy được. Lỗi do nội dung yêu cầu (400, 404...) thì key nào cũng lỗi như nhau. */
    fun shouldTryNextKey(e: Throwable): Boolean =
        kindOf(e) != AiErrorKind.OTHER || (e is HttpException && e.code() in setOf(403, 413))

    /** [withServerMessage] = false cho phần chữ được lưu và gửi lại cho AI: câu của máy chủ có thể chứa dữ liệu lạ. */
    fun describe(e: HttpException, provider: AiProvider, withServerMessage: Boolean = true): String {
        val name = if (provider == AiProvider.GROQ) "Groq" else "Gemini"
        val other = if (provider == AiProvider.GROQ) "Gemini" else "Groq"
        val serverMessage = if (withServerMessage) serverMessage(e) else ""
        val detail = if (serverMessage.isBlank()) "" else " Máy chủ báo: $serverMessage"
        return when (kindOf(e)) {
            AiErrorKind.INVALID_KEY ->
                "$name API Key không hợp lệ, hết hạn hoặc bị khoá (HTTP ${e.code()}). Bấm vào biểu tượng 🔑 ở góc phải trên để nhập lại key.$detail"
            AiErrorKind.RATE_LIMIT ->
                "$name đã chạm giới hạn lượt gọi (HTTP 429). Bạn chờ một lúc rồi thử lại, chuyển sang $other hoặc thêm key dự phòng trong biểu tượng 🔑."
            AiErrorKind.OVERLOADED ->
                "Máy chủ $name đang quá tải (HTTP ${e.code()}). Bạn thử lại sau hoặc bấm vào biểu tượng 🔑 để chuyển sang $other."
            AiErrorKind.OTHER -> "Máy chủ $name báo lỗi (HTTP ${e.code()}).$detail"
        }
    }

    private fun isAboutApiKey(body: String) =
        listOf("API_KEY_INVALID", "invalid_api_key", "API key", "CONSUMER_SUSPENDED", "organization_restricted")
            .any { body.contains(it, ignoreCase = true) }

    /** Google chép nguyên key vào câu báo lỗi khi key bị khoá. */
    private val KEY_PATTERN = Regex("""api_key:[^\s'"]+|AIza[\w-]+|gsk_\w+""", RegexOption.IGNORE_CASE)

    private fun serverMessage(e: HttpException): String {
        val body = errorBody(e)
        val message = try {
            JSONObject(body).getJSONObject("error").getString("message")
        } catch (_: Exception) {
            body
        }
        return message.replace(KEY_PATTERN, "[key]").trim().take(300)
    }

    /** Đọc bằng `peek`: thân lỗi chỉ đọc được một lần, mà lỗi được xem lại ở nhiều nơi. */
    private fun errorBody(e: HttpException): String = try {
        e.response()?.errorBody()?.source()?.peek()?.readUtf8().orEmpty()
    } catch (_: Exception) {
        ""
    }
}
