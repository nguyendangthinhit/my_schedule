package com.example.sync

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.entities.BoardEntity
import com.example.data.entities.EventCompletionEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.NoteEntity
import com.example.models.textHash
import com.example.data.entities.ReminderEntity
import com.example.data.entities.StayEntity
import com.example.data.entities.SyncRejectionEntity

/**
 * Truy vấn riêng cho đồng bộ. Ghi từ server dùng @Upsert (INSERT rồi UPDATE), không dùng REPLACE:
 * REPLACE xoá dòng cũ và kéo theo xoá dây chuyền reminders/completions qua khoá ngoại.
 */
@Dao
internal interface SyncDao {
    // Dòng chờ đẩy: dirty và chưa bị server từ chối ở đúng phiên bản (updated_at) này
    @Query("""SELECT * FROM boards t WHERE t.dirty = 1 AND NOT EXISTS (SELECT 1 FROM sync_rejections r
        WHERE r.table_name = 'boards' AND r.row_id = t.id AND r.updated_at = t.updated_at)""")
    suspend fun pendingBoards(): List<BoardEntity>

    @Query("""SELECT * FROM events t WHERE t.dirty = 1 AND NOT EXISTS (SELECT 1 FROM sync_rejections r
        WHERE r.table_name = 'events' AND r.row_id = t.id AND r.updated_at = t.updated_at)""")
    suspend fun pendingEvents(): List<EventEntity>

    @Query("""SELECT * FROM reminders t WHERE t.dirty = 1 AND NOT EXISTS (SELECT 1 FROM sync_rejections r
        WHERE r.table_name = 'reminders' AND r.row_id = t.id AND r.updated_at = t.updated_at)""")
    suspend fun pendingReminders(): List<ReminderEntity>

    @Query("""SELECT * FROM event_completions t WHERE t.dirty = 1 AND NOT EXISTS (SELECT 1 FROM sync_rejections r
        WHERE r.table_name = 'event_completions' AND r.row_id = t.id AND r.updated_at = t.updated_at)""")
    suspend fun pendingCompletions(): List<EventCompletionEntity>

    @Query("""SELECT * FROM stays t WHERE t.dirty = 1 AND NOT EXISTS (SELECT 1 FROM sync_rejections r
        WHERE r.table_name = 'stays' AND r.row_id = t.id AND r.updated_at = t.updated_at)""")
    suspend fun pendingStays(): List<StayEntity>

    @Query("""SELECT * FROM notes t WHERE t.dirty = 1 AND NOT EXISTS (SELECT 1 FROM sync_rejections r
        WHERE r.table_name = 'notes' AND r.row_id = t.id AND r.updated_at = t.updated_at)""")
    suspend fun pendingNotes(): List<NoteEntity>

    /** Nhớ phiên bản sắp gửi ([NoteEntity.unanswered]); giữ 20 bản gần nhất (mốc 13 chữ số và dấu phẩy). */
    @Query("""UPDATE notes SET unanswered =
        SUBSTR(CASE WHEN unanswered = '' THEN '' ELSE unanswered || ',' END || :sentUpdatedAt, -279)
        WHERE id = :id AND (',' || unanswered || ',') NOT LIKE ('%,' || :sentUpdatedAt || ',%')""")
    suspend fun rememberSentNote(id: String, sentUpdatedAt: Long)

    // Chỉ bỏ dirty khi người dùng chưa sửa tiếp dòng đó trong lúc đang gửi (doc 14 mục 4.1)
    @Query("UPDATE boards SET dirty = 0 WHERE id = :id AND updated_at = :sentUpdatedAt")
    suspend fun markBoardClean(id: String, sentUpdatedAt: Long)

    @Query("UPDATE events SET dirty = 0 WHERE id = :id AND updated_at = :sentUpdatedAt")
    suspend fun markEventClean(id: String, sentUpdatedAt: Long)

    @Query("UPDATE reminders SET dirty = 0 WHERE id = :id AND updated_at = :sentUpdatedAt")
    suspend fun markReminderClean(id: String, sentUpdatedAt: Long)

    @Query("UPDATE event_completions SET dirty = 0 WHERE id = :id AND updated_at = :sentUpdatedAt")
    suspend fun markCompletionClean(id: String, sentUpdatedAt: Long)

    @Query("UPDATE stays SET dirty = 0 WHERE id = :id AND updated_at = :sentUpdatedAt")
    suspend fun markStayClean(id: String, sentUpdatedAt: Long)

    /** Server đang giữ bản [version]: luôn ghi làm mốc so, kể cả khi chủ đã gõ tiếp; thiếu nó thì sinh bản trùng giả. */
    @Query("""UPDATE notes SET base_updated_at = :version, base_text_hash = :textHash, base_is_pinned = :pinned,
        unanswered = '', dirty = (updated_at <> :version) WHERE id = :id""")
    suspend fun setNoteBase(id: String, version: Long, textHash: String, pinned: Boolean)

    suspend fun markNoteSynced(onServer: NoteEntity) =
        setNoteBase(onServer.id, onServer.updatedAt, onServer.textHash(), onServer.isPinned)

    @Query("SELECT * FROM boards WHERE id = :id LIMIT 1")
    suspend fun board(id: String): BoardEntity?

    @Query("SELECT * FROM events WHERE id = :id LIMIT 1")
    suspend fun event(id: String): EventEntity?

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun reminder(id: String): ReminderEntity?

    @Query("SELECT * FROM event_completions WHERE id = :id LIMIT 1")
    suspend fun completion(id: String): EventCompletionEntity?

    @Query("SELECT * FROM stays WHERE id = :id LIMIT 1")
    suspend fun stay(id: String): StayEntity?

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun note(id: String): NoteEntity?

    @Upsert suspend fun upsertBoard(row: BoardEntity)
    @Upsert suspend fun upsertEvent(row: EventEntity)
    @Upsert suspend fun upsertReminder(row: ReminderEntity)
    @Upsert suspend fun upsertCompletion(row: EventCompletionEntity)
    @Upsert suspend fun upsertStay(row: StayEntity)
    @Upsert suspend fun upsertNote(row: NoteEntity)

    /** Sự kiện có mốc nhắc từ server thì bật chuông (cột cục bộ, không đổi dirty). */
    @Query("UPDATE events SET has_reminder = 1 WHERE id = :eventId AND has_reminder = 0")
    suspend fun enableEventReminder(eventId: String)

    /** Mốc nhắc cuối cùng đã bị xoá ở máy khác thì tắt chuông ở đây; không thì lần sửa sau sẽ tạo lại mốc nhắc. */
    @Query("""UPDATE events SET has_reminder = 0 WHERE id = :eventId AND is_important = 0
        AND NOT EXISTS (SELECT 1 FROM reminders WHERE event_id = :eventId AND deleted_at IS NULL)""")
    suspend fun disableEventReminderIfNoneLeft(eventId: String)

    @Upsert suspend fun upsertRejection(row: SyncRejectionEntity)

    @Query("DELETE FROM sync_rejections WHERE table_name = :table AND row_id = :id")
    suspend fun clearRejection(table: String, id: String)

    /**
     * Dòng con bị từ chối chỉ vì server chưa có dòng cha: bỏ dấu để gửi lại, vì khi dòng cha được sửa và lên được
     * thì `updated_at` của dòng con không đổi, nó sẽ kẹt mãi. Lỗi khác vẫn chờ người dùng sửa chính dòng đó.
     */
    @Query("DELETE FROM sync_rejections WHERE error = 'parent_missing'")
    suspend fun clearParentMissingRejections()

    @Query("DELETE FROM sync_rejections")
    suspend fun clearAllRejections()

    @Query("SELECT * FROM events WHERE dirty = 0 AND source = 'app'")
    suspend fun cleanAppEvents(): List<EventEntity>

    @Query("UPDATE boards SET dirty = 1")
    suspend fun markBoardsDirty()

    @Query("UPDATE events SET dirty = 1 WHERE id NOT IN (:localOnly)")
    suspend fun markEventsDirtyExcept(localOnly: List<String>)

    @Query("UPDATE reminders SET dirty = (event_id NOT IN (:localOnly))")
    suspend fun markRemindersDirtyExcept(localOnly: List<String>)

    @Query("UPDATE event_completions SET dirty = (event_id NOT IN (:localOnly))")
    suspend fun markCompletionsDirtyExcept(localOnly: List<String>)

    @Query("UPDATE stays SET dirty = 1")
    suspend fun markStaysDirty()

    /** Giữ nguyên `updated_at`, `base_updated_at`: server đã có thì trả `stale` với đúng bản này, không sinh bản trùng. */
    @Query("UPDATE notes SET dirty = 1")
    suspend fun markNotesDirty()

    @Query("SELECT COUNT(*) FROM sync_rejections")
    suspend fun rejectionCount(): Int

    /** Số dòng chờ đẩy (dirty), kể cả dòng bị từ chối; hiện trong Cài đặt. */
    @Query("""SELECT (SELECT COUNT(*) FROM boards WHERE dirty = 1) + (SELECT COUNT(*) FROM events WHERE dirty = 1)
        + (SELECT COUNT(*) FROM reminders WHERE dirty = 1) + (SELECT COUNT(*) FROM event_completions WHERE dirty = 1)
        + (SELECT COUNT(*) FROM stays WHERE dirty = 1) + (SELECT COUNT(*) FROM notes WHERE dirty = 1)""")
    suspend fun dirtyCount(): Int
}
