package com.example.sync

import com.example.data.entities.BoardEntity
import com.example.data.entities.EventCompletionEntity
import com.example.data.entities.EventEntity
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
    val markClean: suspend (id: String, sentUpdatedAt: Long) -> Unit,
    /** Khoá ngoại: dòng cha phải có ở Room trước khi ghi dòng con. */
    val parentExists: suspend (SyncRow) -> Boolean = { true },
    val afterApply: suspend (E) -> Unit = {},
    /** Kéo về có thay đổi thì phải đặt lại chuông và làm mới widget (doc 14 mục 4.3). */
    val affectsAlarms: Boolean = true
)

/**
 * Thứ tự cha trước con: boards -> events -> reminders -> event_completions -> stays (doc 14 mục 1).
 * `stays` không có cha, đặt sau cùng để sự kiện được đẩy và kéo trước.
 */
internal fun syncTables(dao: SyncDao): List<SyncTable<*>> = listOf(
    SyncTable<BoardEntity>(
        name = "boards", pending = dao::pendingBoards, toRow = SyncRowMappers::boardToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::board, fromRow = SyncRowMappers::boardFromRow,
        upsert = dao::upsertBoard, markClean = dao::markBoardClean
    ),
    SyncTable<EventEntity>(
        name = "events", pending = dao::pendingEvents, toRow = SyncRowMappers::eventToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::event, fromRow = SyncRowMappers::eventFromRow,
        upsert = dao::upsertEvent, markClean = dao::markEventClean,
        parentExists = { dao.board(it.str("board_id")) != null }
    ),
    SyncTable<ReminderEntity>(
        name = "reminders", pending = dao::pendingReminders, toRow = SyncRowMappers::reminderToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::reminder, fromRow = SyncRowMappers::reminderFromRow,
        upsert = dao::upsertReminder, markClean = dao::markReminderClean,
        parentExists = { dao.event(it.str("event_id")) != null },
        afterApply = { if (it.deletedAt == null) dao.enableEventReminder(it.eventId) else dao.disableEventReminderIfNoneLeft(it.eventId) }
    ),
    SyncTable<EventCompletionEntity>(
        name = "event_completions", pending = dao::pendingCompletions, toRow = SyncRowMappers::completionToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::completion, fromRow = { row, _ -> SyncRowMappers.completionFromRow(row) },
        upsert = dao::upsertCompletion, markClean = dao::markCompletionClean,
        parentExists = { dao.event(it.str("event_id")) != null }
    ),
    // Ghi thẳng, không kiểm tra chồng giờ như màn nhập: hai chặng chồng nhau vẫn hiện để người dùng sửa (doc 14 mục 4.2)
    SyncTable<StayEntity>(
        name = "stays", pending = dao::pendingStays, toRow = SyncRowMappers::stayToRow,
        idOf = { it.id }, updatedAtOf = { it.updatedAt }, isDirty = { it.dirty },
        findLocal = dao::stay, fromRow = { row, _ -> SyncRowMappers.stayFromRow(row) },
        upsert = dao::upsertStay, markClean = dao::markStayClean,
        affectsAlarms = false
    )
)
