package com.example.viewmodel

/**
 * Chọn tin nhắn gửi kèm cho model: lấy từ tin mới nhất ngược về trước, tối đa [maxChars] ký tự
 * (thay cho mốc cứng 10 tin). Luôn giữ tin cuối (câu hỏi hiện tại) dù dài hơn giới hạn.
 * Gemini bắt buộc lượt đầu là của người dùng nên bỏ các tin model ở đầu.
 */
object ChatContextWindow {
    /** ~8 000 ký tự hội thoại, cộng thêm system prompt + dữ liệu lịch; vừa giới hạn token/phút gói miễn phí. */
    const val DEFAULT_MAX_CHARS = 8_000

    fun select(messages: List<ChatMessage>, maxChars: Int = DEFAULT_MAX_CHARS): List<ChatMessage> {
        val usable = messages.filter { !it.isLoading && !it.isError && it.text.isNotBlank() }
        if (usable.isEmpty()) return emptyList()

        val picked = ArrayDeque<ChatMessage>()
        var total = 0
        for (msg in usable.asReversed()) {
            if (picked.isNotEmpty() && total + msg.textForModel.length > maxChars) break
            picked.addFirst(msg)
            total += msg.textForModel.length
        }
        return picked.dropWhile { it.role == MessageRole.MODEL }
    }
}
