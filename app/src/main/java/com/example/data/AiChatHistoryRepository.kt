package com.example.data

import androidx.room.withTransaction
import com.example.data.dao.AiChatDao
import com.example.data.entities.AiChatMessageEntity
import com.example.data.entities.AiConversationEntity
import kotlinx.coroutines.flow.Flow

/**
 * Lưu lịch sử chat AI trong Room (chỉ trên máy). Cuộc chat chỉ được tạo khi có tin nhắn đầu tiên,
 * tên cuộc chat lấy từ câu hỏi đầu tiên của người dùng.
 */
class AiChatHistoryRepository(private val db: AppDatabase) {
    private val dao: AiChatDao get() = db.aiChatDao()

    val conversations: Flow<List<AiConversationEntity>> get() = dao.observeConversations()

    suspend fun latestConversation(): AiConversationEntity? = dao.getLatestConversation()

    suspend fun messages(conversationId: String): List<AiChatMessageEntity> = dao.getMessages(conversationId)

    /** Ghi một tin (thời điểm [createdAt] giữ đúng thứ tự); cuộc chat chưa có thì tạo, tên lấy từ [titleSource]. */
    suspend fun appendMessage(
        conversationId: String,
        messageId: String,
        role: String,
        text: String,
        createdAt: Long,
        titleSource: String
    ) {
        db.withTransaction {
            dao.insertConversation(
                AiConversationEntity(id = conversationId, title = titleFrom(titleSource), createdAt = createdAt, updatedAt = createdAt)
            )
            dao.insertMessage(
                AiChatMessageEntity(id = messageId, conversationId = conversationId, role = role, text = text, createdAt = createdAt)
            )
            dao.touchConversation(conversationId, createdAt)
        }
    }

    suspend fun deleteConversation(conversationId: String) = dao.deleteConversation(conversationId)

    companion object {
        private const val TITLE_MAX_CHARS = 60

        internal fun titleFrom(text: String): String {
            val oneLine = text.trim().replace(Regex("\\s+"), " ")
            if (oneLine.isEmpty()) return "Cuộc chat mới"
            return if (oneLine.length <= TITLE_MAX_CHARS) oneLine else oneLine.take(TITLE_MAX_CHARS).trimEnd() + "…"
        }
    }
}
