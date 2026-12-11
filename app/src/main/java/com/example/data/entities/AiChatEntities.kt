package com.example.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Một cuộc chat với trợ lý AI. Chỉ cục bộ, không đồng bộ lên agent lịch. */
@Entity(tableName = "ai_conversations")
data class AiConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

/**
 * Một tin nhắn trong cuộc chat (chỉ phần chữ; thẻ đề xuất thêm/xoá lịch không lưu, user chốt 2026-12-11).
 * `role`: `user` hoặc `model`. Xoá cuộc chat thì xoá luôn tin nhắn của nó.
 */
@Entity(
    tableName = "ai_chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = AiConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversation_id")]
)
data class AiChatMessageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "conversation_id") val conversationId: String,
    val role: String,
    val text: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)
