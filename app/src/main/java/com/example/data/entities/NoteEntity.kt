package com.example.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Một ghi chú (docs/agent-chinh/notes-design-web-and-app.md mục 2), đồng bộ với agent lịch và trang web của agent chính.
 * `deleted_at` có giá trị là đang ở Thùng rác; thêm cả ba cột chữ rỗng là đã xoá hẳn, chỉ còn cái vỏ để máy khác xoá theo.
 * Các cột từ `base_updated_at` trở đi chỉ có ở máy này.
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val body: String = "",
    val label: String? = null,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    /** `updated_at` của bản server mà máy này đã thấy gần nhất; null nếu chưa từng lên server. */
    @ColumnInfo(name = "base_updated_at") val baseUpdatedAt: Long? = null,
    /** Dấu của tiêu đề, nội dung, nhãn ở bản đó ([com.example.models.textHash]): biết bên nào đổi chữ, bên nào chỉ đổi ghim. */
    @ColumnInfo(name = "base_text_hash") val baseTextHash: String? = null,
    @ColumnInfo(name = "base_is_pinned") val basePinned: Boolean = false,
    /**
     * Các `updated_at` đã gửi lên mà chưa nhận được câu trả lời, cách nhau bằng dấu phẩy. Server có thể đã lưu một trong
     * số đó; không nhớ thì khi chủ đã gõ tiếp, bản của chính mình trông như nơi khác sửa và sinh bản trùng giả.
     */
    val unanswered: String = "",
    val dirty: Boolean = true
) {
    /** Đã xoá hẳn: chỉ còn cái vỏ. */
    val isShell: Boolean get() = deletedAt != null && title.isEmpty() && body.isEmpty()

    fun mayHaveSent(version: Long): Boolean = version.toString() in unanswered.split(',')
}
