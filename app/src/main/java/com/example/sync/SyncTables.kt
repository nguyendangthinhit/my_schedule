package com.example.sync

import com.example.data.entities.BoardEntity
import com.example.data.entities.EventCompletionEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.NoteEntity
import com.example.data.entities.ReminderEntity
import com.example.data.entities.StayEntity

/** Cách đồng bộ một bảng; engine dùng chung một luồng push/pull cho mọi bảng. */
internal class SyncTable<E : Any>(
    val name: String,
    val pending: suspend () -> List<E>,
    val toRow: (E) -> SyncRow,
    val idOf: (E) -> String,
    val updatedAtOf: (E) -> Long,
    val isDirty: (E) -> Boolean,
    val findLocal: suspend (String) -> E?,
    val fromRow: (SyncRow, E?) -> E,
    val upsert: suspend (E) -> Unit,
    /** Server đã nhận dòng vừa gửi. */
    val markClean: suspend (sent: E) -> Unit,
    /** Khoá ngoại: dòng cha phải có ở Room trước khi ghi dòng con. */
    val parentExists: suspend (SyncRow) -> Boolean = { true },
    val afterApply: suspend (E) -> Unit = {},
    /** Kéo về có thay đổi thì phải đặt lại chuông và làm mới widget (doc 14 mục 4.3). */
    val affectsAlarms: Boolean = true,
    /** Không dính tới lịch: chỉ chạy sau khi lịch đã đẩy và kéo xong, để lỗi ở đây không chặn lịch. */
    val afterCalendar: Boolean = false,
    val pushBatchSize: Int = SyncApi.PUSH_BATCH_SIZE,
    val pullPageSize: Int = SyncApi.PULL_PAGE_SIZE,
    /** Gọi ngay trước khi gửi một lô, để còn nhớ đã gửi gì nếu mất câu trả lời. */
    val beforeSend: suspend (List<E>) -> Unit = {},
    /** Xử lý `stale` riêng của bảng; null thì bản server thắng. Trả về true khi cần đẩy thêm một lượt ngay. */
    val resolveStale: (suspend (sent: E, serverRow: SyncRow) -> Boolean)? = null,
    /** Kéo về không bao giờ đè lên dòng còn chờ đẩy, dù bản server mới hơn. */
    val keepsDirtyRowsOnPull: Boolean = false
)

/**
 * Thứ tự cha trước con: boards -> events -> reminders -> event_completions -> stays (doc 14 mục 1), rồi `notes`.
 * `stays` không có cha, đặt sau sự kiện để sự kiện được đẩy và kéo trước.
 */
internal fun syncTables(dao: SyncDao, staleNotes: NoteStaleResolver): List<SyncTable<*>> = listOf(
    SyncTable<BoardEntity>(
        name = "boards", pending = dao::pendingBoards, toRow = SyncRowMappers::boardToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::board, fromRow = SyncRowMappers::boardFromRow,
        upsert = dao::upsertBoard, markClean = { dao.markBoardClean(it.id, it.updatedAt) }
    ),
    SyncTable<EventEntity>(
        name = "events", pending = dao::pendingEvents, toRow = SyncRowMappers::eventToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::event, fromRow = SyncRowMappers::eventFromRow,
        upsert = dao::upsertEvent, markClean = { dao.markEventClean(it.id, it.updatedAt) },
        parentExists = { dao.board(it.str("board_id")) != null }
    ),
    SyncTable<ReminderEntity>(
        name = "reminders", pending = dao::pendingReminders, toRow = SyncRowMappers::reminderToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::reminder, fromRow = SyncRowMappers::reminderFromRow,
        upsert = dao::upsertReminder, markClean = { dao.markReminderClean(it.id, it.updatedAt) },
        parentExists = { dao.event(it.str("event_id")) != null },
        afterApply = { if (it.deletedAt == null) dao.enableEventReminder(it.eventId) else dao.disableEventReminderIfNoneLeft(it.eventId) }
    ),
    SyncTable<EventCompletionEntity>(
        name = "event_completions", pending = dao::pendingCompletions, toRow = SyncRowMappers::completionToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::completion, fromRow = { row, _ -> SyncRowMappers.completionFromRow(row) },
        upsert = dao::upsertCompletion, markClean = { dao.markCompletionClean(it.id, it.updatedAt) },
        parentExists = { dao.event(it.str("event_id")) != null }
    ),
    // Ghi thẳng, không kiểm tra chồng giờ như màn nhập: hai chặng chồng nhau vẫn hiện để người dùng sửa (doc 14 mục 4.2)
    SyncTable<StayEntity>(
        name = "stays", pending = dao::pendingStays, toRow = SyncRowMappers::stayToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::stay, fromRow = { row, _ -> SyncRowMappers.stayFromRow(row) },
        upsert = dao::upsertStay, markClean = { dao.markStayClean(it.id, it.updatedAt) },
        affectsAlarms = false
    ),
    // Hai nơi cùng sửa thì giữ cả hai bản, không theo "bản sửa sau thắng" (notes-design-web-and-app.md mục 3, 5.3)
    SyncTable<NoteEntity>(
        name = "notes", pending = dao::pendingNotes, toRow = SyncRowMappers::noteToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::note, fromRow = { row, _ -> SyncRowMappers.noteFromRow(row) },
        upsert = dao::upsertNote, markClean = dao::markNoteSynced,
        affectsAlarms = false, afterCalendar = true, pushBatchSize = 20, pullPageSize = 50,
        beforeSend = { batch -> batch.forEach { dao.rememberSentNote(it.id, it.updatedAt) } },
        resolveStale = staleNotes::resolve, keepsDirtyRowsOnPull = true
    )
)
