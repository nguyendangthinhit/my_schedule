package com.example.data

import androidx.room.withTransaction
import com.example.data.dao.NoteDao
import com.example.data.entities.NoteEntity
import com.example.models.NoteDraft
import com.example.models.NoteRules
import com.example.models.toDraft
import com.example.util.DateUtils
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

/** Kết quả một lần lưu từ màn viết. */
sealed interface NoteSaveResult {
    /** Không có gì để ghi (chưa sửa gì, hoặc đang trống). */
    data object Unchanged : NoteSaveResult
    /** Màn viết theo [note] từ đây. [movedToCopy]: chữ đang gõ đã thành ghi chú khác, vì nơi khác vừa sửa ghi chú gốc. */
    data class Saved(val note: NoteEntity, val movedToCopy: Boolean = false) : NoteSaveResult
    /** Nơi khác đã xoá ghi chú này và ở đây không có chữ nào mới. */
    data object DeletedElsewhere : NoteSaveResult
}

/** Ghi chú trong Room (bản làm việc). [onLocalWrite] được gọi sau mỗi lần người dùng ghi để hẹn đồng bộ. */
class NoteRepository(
    private val db: AppDatabase,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val onLocalWrite: () -> Unit = {}
) {
    private val dao: NoteDao get() = db.noteDao()

    val notes: Flow<List<NoteEntity>> get() = dao.observeNotes()
    val trash: Flow<List<NoteEntity>> get() = dao.observeTrash()
    fun observe(id: String): Flow<NoteEntity?> = dao.observe(id)

    /**
     * Lưu [draft] của ghi chú [id]. [baseline] là dòng Room mà màn viết đang dựa vào (null: ghi chú mới). Dòng đã bị đồng
     * bộ thay trong lúc gõ thì không ghi đè: chữ đang gõ thành bản trùng, như luật của đồng bộ (doc ghi chú mục 3.3).
     */
    suspend fun save(id: String, baseline: NoteEntity?, draft: NoteDraft): NoteSaveResult {
        var wrote = false
        val result = db.withTransaction {
            val row = dao.find(id)
            val (result, toWrite) = when {
                row == null -> if (draft.isBlank) UNCHANGED else saved(newNote(id, draft))
                baseline == null || row.updatedAt == baseline.updatedAt -> when {
                    row.deletedAt != null -> GONE
                    draft.isBlank || draft == row.toDraft() -> UNCHANGED
                    else -> saved(edited(row, draft))
                }
                else -> saveOverChangedRow(row, baseline, draft)
            }
            if (toWrite != null) {
                dao.upsert(toWrite)
                wrote = true
            }
            result
        }
        if (wrote) onLocalWrite()
        return result
    }

    private suspend fun saveOverChangedRow(row: NoteEntity, baseline: NoteEntity, draft: NoteDraft): Decision {
        val before = baseline.toDraft()
        val typed = !draft.sameText(before)
        val copyId = NoteRules.copyId(row.id, baseline.updatedAt)
        val existingCopy = dao.find(copyId)
        // Lượt đồng bộ vừa tách bản đang mở thành bản trùng: viết tiếp vào bản trùng đó
        if (existingCopy != null && existingCopy.deletedAt == null && (!typed || existingCopy.updatedAt == baseline.updatedAt)) {
            return savedOrSame(existingCopy, draft.rebase(before, existingCopy.toDraft()), movedToCopy = true)
        }
        if (!typed || draft.isBlank || draft.sameText(row.toDraft())) {
            if (row.deletedAt != null) return GONE
            val pinned = if (draft.isPinned != before.isPinned) draft.isPinned else row.isPinned
            return savedOrSame(row, row.toDraft().copy(isPinned = pinned))
        }
        if (row.deletedAt == null && before.sameText(row.toDraft())) { // nơi khác chỉ ghim hoặc bỏ ghim
            return savedOrSame(row, draft.rebase(before, row.toDraft()))
        }
        val title = NoteRules.copyTitle(draft.title, LocalDateTime.ofInstant(Instant.ofEpochMilli(now()), DateUtils.EVENT_ZONE))
        val freeId = if (existingCopy == null) copyId else UUID.randomUUID().toString()
        return saved(newNote(freeId, draft.copy(title = title, isPinned = false)), movedToCopy = true)
    }

    private fun newNote(id: String, draft: NoteDraft): NoteEntity {
        val time = now()
        return NoteEntity(id, draft.title, draft.body, draft.label, draft.isPinned, createdAt = time, updatedAt = time)
    }

    private fun edited(row: NoteEntity, draft: NoteDraft) = row.copy(
        title = draft.title, body = draft.body, label = draft.label, isPinned = draft.isPinned,
        updatedAt = stampAfter(row.updatedAt, now()), dirty = true
    )

    private fun saved(note: NoteEntity, movedToCopy: Boolean = false) = Decision(NoteSaveResult.Saved(note, movedToCopy), note)

    /** Bản rỗng không bao giờ được ghi; không có gì đổi thì chỉ trả dòng đang có. */
    private fun savedOrSame(row: NoteEntity, draft: NoteDraft, movedToCopy: Boolean = false): Decision =
        if (draft.isBlank || draft == row.toDraft()) Decision(NoteSaveResult.Saved(row, movedToCopy), null)
        else saved(edited(row, draft), movedToCopy)

    /** Trả về dòng vừa vào Thùng rác, để hoàn tác bằng [restore]; null nếu không có gì để xoá. */
    suspend fun moveToTrash(id: String): NoteEntity? {
        val trashed = db.withTransaction { if (dao.moveToTrash(id, now()) > 0) dao.find(id) else null }
        if (trashed != null) onLocalWrite()
        return trashed
    }

    /**
     * [trashedVersion]: `updated_at` lúc xoá, khi hoàn tác ngay. Nơi khác cũng vừa sửa thì đồng bộ có thể đã tách chữ ở
     * đây thành bản trùng trong Thùng rác: lấy lại đúng bản đó.
     */
    suspend fun restore(id: String, trashedVersion: Long? = null) = write {
        val copy = trashedVersion?.let { dao.restore(NoteRules.copyId(id, it), now()) } ?: 0
        if (copy > 0) copy else dao.restore(id, now())
    }

    /** Xoá hẳn chữ của ghi chú đang ở Thùng rác; không khôi phục được. */
    suspend fun deleteForever(id: String) = write { dao.deleteForever(id, now()) }

    private suspend fun write(action: suspend () -> Int): Boolean {
        val changed = action() > 0
        if (changed) onLocalWrite()
        return changed
    }

    private data class Decision(val result: NoteSaveResult, val toWrite: NoteEntity?)

    private companion object {
        val UNCHANGED = Decision(NoteSaveResult.Unchanged, null)
        val GONE = Decision(NoteSaveResult.DeletedElsewhere, null)
    }
}
