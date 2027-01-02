package com.example.sync

import androidx.room.withTransaction
import com.example.data.AppDatabase
import com.example.data.entities.NoteEntity
import com.example.data.stampAfter
import com.example.models.NoteRules
import com.example.models.textHash
import com.example.models.toDraft
import com.example.util.DateUtils
import java.time.Instant
import java.time.LocalDateTime

/**
 * Server không nhận bản ghi chú vừa đẩy (`stale`): gộp được thì gộp, không thì giữ cả hai bản, không để mất chữ nào
 * (notes-design-web-and-app.md mục 3.3). So với dòng đang có trong Room, vì chủ có thể đã gõ tiếp trong lúc gửi, và với
 * bản gốc (bản server mà máy này thấy gần nhất) để biết bên nào đổi chữ, bên nào chỉ đổi ghim.
 */
internal class NoteStaleResolver(private val db: AppDatabase, private val clock: () -> Long) {

    /** Trả về true khi còn dòng phải đẩy ngay: bản trùng vừa tách, bản vừa gộp, hoặc chữ gõ sau lần lưu server đã nhận. */
    suspend fun resolve(sent: NoteEntity, serverRow: SyncRow): Boolean = db.withTransaction {
        val dao = db.syncDao()
        val server = SyncRowMappers.noteFromRow(serverRow)
        val local = dao.note(sent.id) ?: sent
        val base = local.baseUpdatedAt
        dao.clearRejection("notes", sent.id)

        // Server giữ lần lưu trước của chính máy này (mất câu trả lời), hoặc vừa khôi phục từ bản sao lưu cũ hơn bản gốc:
        // không ai sửa gì, bản ở máy đi tiếp từ đó
        if (isOwnSave(sent, local, server) || (base != null && server.updatedAt < base)) {
            dao.markNoteSynced(server)
            return@withTransaction local.updatedAt != server.updatedAt
        }
        val typedHere = local.textHash() != local.baseTextHash && !local.toDraft().sameText(server.toDraft())
        val typedThere = server.textHash() != local.baseTextHash
        var splitOff = false
        suspend fun split(note: NoteEntity) {
            dao.upsertNote(copyOf(note))
            splitOff = true
        }
        val merged = when {
            local.updatedAt == base -> server // ở máy chưa sửa gì
            local.deletedAt != null -> {
                // Nơi khác vừa sửa thì không xoá; chữ chưa từng lên server thì còn trong Thùng rác
                if (typedHere && !local.toDraft().isBlank) split(local)
                server
            }
            server.isShell -> { // đã xoá hẳn ở nơi khác, nhưng ở đây vừa sửa, ghim hoặc khôi phục
                split(local)
                server
            }
            !typedHere -> if (server.deletedAt == null) server.withPin(local) else server
            !typedThere && server.deletedAt == null -> // nơi khác chỉ đổi ghim
                server.copy(title = local.title, body = local.body, label = local.label, updatedAt = after(local, server), dirty = true)
                    .withPin(local)
            else -> {
                split(local)
                server
            }
        }
        dao.upsertNote(merged)
        splitOff || merged.dirty
    }

    /** Trùng mốc mà khác chữ (đồng hồ từng chạy nhanh rồi chỉnh lại) là bản của nơi khác, không phải của mình. */
    private fun isOwnSave(sent: NoteEntity, local: NoteEntity, server: NoteEntity) =
        if (server.updatedAt == sent.updatedAt) server.toDraft() == sent.toDraft() && server.deletedAt == sent.deletedAt
        else local.mayHaveSent(server.updatedAt)

    /** Giữ ghim mà chủ vừa đổi ở máy này; không đổi ghim ở đây thì theo server. */
    private fun NoteEntity.withPin(local: NoteEntity): NoteEntity =
        if (local.isPinned == local.basePinned || local.isPinned == isPinned) this
        else copy(isPinned = local.isPinned, updatedAt = after(local, this), dirty = true)

    /** Mốc mới hơn cả hai bản: server mới nhận, và màn viết đang mở biết là dòng đã đổi. */
    private fun after(local: NoteEntity, server: NoteEntity) = stampAfter(maxOf(local.updatedAt, server.updatedAt), clock())

    /** Giữ nguyên `updated_at` của bản bị tách: màn viết đang mở dựa vào đó để biết bản trùng chưa ai sửa. */
    private fun copyOf(local: NoteEntity) = NoteEntity(
        id = NoteRules.copyId(local.id, local.updatedAt),
        title = NoteRules.copyTitle(local.title, LocalDateTime.ofInstant(Instant.ofEpochMilli(clock()), DateUtils.EVENT_ZONE)),
        body = local.body, label = local.label, isPinned = false,
        createdAt = clock(), updatedAt = local.updatedAt, deletedAt = local.deletedAt
    )
}
