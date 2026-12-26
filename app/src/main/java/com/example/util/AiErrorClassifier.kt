package com.example.util

import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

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
        val other = nameOf(if (provider == AiProvider.GROQ) AiProvider.GEMINI else AiProvider.GROQ)
        val cause = causeOf(e, provider)
        val detail = if (withServerMessage) serverDetail(e) else ""
        return when (kindOf(e)) {
            AiErrorKind.INVALID_KEY -> "$cause Bấm vào biểu tượng 🔑 ở góc phải trên để nhập lại key.$detail"
            AiErrorKind.RATE_LIMIT ->
                "$cause Bạn chờ một lúc rồi thử lại, chuyển sang $other hoặc thêm key dự phòng trong biểu tượng 🔑."
            AiErrorKind.OVERLOADED -> "$cause Bạn thử lại sau hoặc bấm vào biểu tượng 🔑 để chuyển sang $other."
            AiErrorKind.OTHER -> "$cause$detail"
        }
    }

    /** Lý do AI lỗi cho các màn ngoài chat (Study Planner, Weekly Review): ở đó không có nút 🔑. */
    fun describeOutsideChat(e: Throwable, provider: AiProvider): String {
        val name = nameOf(provider)
        return when (e) {
            is HttpException -> when (kindOf(e)) {
                AiErrorKind.INVALID_KEY -> "${causeOf(e, provider)} Nhập lại key bằng biểu tượng 🔑 ở tab AI.${serverDetail(e)}"
                AiErrorKind.OTHER -> "${causeOf(e, provider)}${serverDetail(e)}"
                else -> "${causeOf(e, provider)} Bạn thử lại sau."
            }
            // JsonEncodingException cũng là IOException nhưng máy chủ đã trả lời, không phải mất mạng
            is JsonDataException, is JsonEncodingException -> unreadableReply(provider)
            is SocketTimeoutException -> "$name trả lời quá lâu. Bạn thử lại sau."
            is IOException -> "Không kết nối được tới $name. Bạn kiểm tra lại Internet."
            else -> "Gọi $name gặp lỗi không rõ nguyên nhân."
        }
    }

    fun missingKey(provider: AiProvider): String =
        "Chưa có ${nameOf(provider)} API Key. Nhập key bằng biểu tượng 🔑 ở tab AI."

    fun unreadableReply(provider: AiProvider): String =
        "${nameOf(provider)} có trả lời nhưng app không đọc được nội dung. Bạn thử lại."

    private fun nameOf(provider: AiProvider) = if (provider == AiProvider.GROQ) "Groq" else "Gemini"

    private fun causeOf(e: HttpException, provider: AiProvider): String {
        val name = nameOf(provider)
        return when (kindOf(e)) {
            AiErrorKind.INVALID_KEY -> "$name API Key không hợp lệ, hết hạn hoặc bị khoá (HTTP ${e.code()})."
            AiErrorKind.RATE_LIMIT -> "$name đã chạm giới hạn lượt gọi (HTTP ${e.code()})."
            AiErrorKind.OVERLOADED -> "Máy chủ $name đang quá tải (HTTP ${e.code()})."
            AiErrorKind.OTHER -> "Máy chủ $name báo lỗi (HTTP ${e.code()})."
        }
    }

    private fun serverDetail(e: HttpException): String =
        serverMessage(e).let { if (it.isBlank()) "" else " Máy chủ báo: $it" }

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
