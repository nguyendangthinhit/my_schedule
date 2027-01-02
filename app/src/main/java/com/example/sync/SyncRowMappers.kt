package com.example.sync

import com.example.data.entities.BoardEntity
import com.example.data.entities.EventCompletionEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.NoteEntity
import com.example.models.textHash
import com.example.data.entities.ReminderEntity
import com.example.data.entities.StayEntity
import com.example.util.EventTimeRules

/**
 * Chuyển entity Room <-> dòng đồng bộ (cột theo doc 13 mục 3). Khi ghi bản server vào Room, giữ nguyên
 * cột chỉ có ở app (doc 14 mục 4.2 bước 3) và đặt `dirty = false`. Thiếu cột bắt buộc -> IllegalArgumentException.
 */
internal object SyncRowMappers {

    fun boardToRow(b: BoardEntity): SyncRow = mapOf(
        "id" to b.id, "name" to b.name, "color_hex" to b.colorHex, "is_visible" to b.isVisible,
        "sort_order" to b.sortOrder, "updated_at" to b.updatedAt, "deleted_at" to b.deletedAt
    )

    fun boardFromRow(r: SyncRow, local: BoardEntity?): BoardEntity = BoardEntity(
        id = r.str("id"), name = r.str("name"), colorHex = r.str("color_hex"),
        isVisible = r.bool("is_visible", local?.isVisible ?: true),
        sortOrder = r.longOrNull("sort_order")?.toInt() ?: local?.sortOrder ?: 0,
        updatedAt = r.long("updated_at"), deletedAt = r.longOrNull("deleted_at"), dirty = false
    )

    fun eventToRow(e: EventEntity): SyncRow = mapOf(
        "id" to e.id, "title" to e.title, "date" to e.startDate, "start_time" to e.startTime,
        // Sự kiện lưu từ trước khi có luật này vẫn có thể kết thúc "trước" giờ bắt đầu
        "end_time" to EventTimeRules.endWithinDay(e.startTime, e.endTime), "location" to e.location, "reminder_note" to e.reminderNote,
        "board_id" to e.boardId, "is_completed" to e.isCompleted, "description" to e.description,
        "is_all_day" to e.isAllDay, "is_important" to e.isImportant, "created_at" to e.createdAt,
        "source" to e.source, "external_id" to e.externalId,
        "updated_at" to e.updatedAt, "deleted_at" to e.deletedAt
    )

    /**
     * Sự kiện mới kéo về không tự bật chuông (user chốt 2027-01-01, thay D-24): `has_reminder` không có trên server.
     * Chuông chỉ bật khi sự kiện được đánh dấu quan trọng, hoặc có mốc nhắc kéo về sau đó (`SyncDao.enableEventReminder`).
     */
    fun eventFromRow(r: SyncRow, local: EventEntity?): EventEntity {
        val isCompleted = r.bool("is_completed", false)
        val deletedAt = r.longOrNull("deleted_at")
        val isImportant = r.bool("is_important", false)
        val base = local ?: EventEntity(title = "", boardId = "", startDate = "")
        val becameImportant = isImportant && !base.isImportant
        return base.copy(
            id = r.str("id"), title = r.str("title"), startDate = r.str("date"), boardId = r.str("board_id"),
            startTime = r.strOrNull("start_time"), endTime = r.strOrNull("end_time"),
            location = r.strOrNull("location"), reminderNote = r.strOrNull("reminder_note"),
            description = r.strOrNull("description"), isCompleted = isCompleted,
            isAllDay = r.bool("is_all_day", false), isImportant = isImportant,
            hasReminder = base.hasReminder || becameImportant,
            createdAt = r.longOrNull("created_at") ?: base.createdAt,
            source = r.strOrNull("source") ?: base.source, externalId = r.strOrNull("external_id"),
            updatedAt = r.long("updated_at"), deletedAt = deletedAt, dirty = false
        )
    }

    fun reminderToRow(m: ReminderEntity): SyncRow = mapOf(
        "id" to m.id, "event_id" to m.eventId, "remind_before_minutes" to m.remindBeforeMinutes,
        "updated_at" to m.updatedAt, "deleted_at" to m.deletedAt
    )

    /** Giữ `is_triggered`, `notification_id` (trạng thái chuông của máy này); đổi mốc nhắc thì cho kêu lại. */
    fun reminderFromRow(r: SyncRow, local: ReminderEntity?): ReminderEntity {
        val minutes = r.long("remind_before_minutes").toInt()
        return ReminderEntity(
            id = r.str("id"), eventId = r.str("event_id"), remindBeforeMinutes = minutes,
            isTriggered = local?.takeIf { it.remindBeforeMinutes == minutes }?.isTriggered ?: false,
            notificationId = local?.notificationId,
            updatedAt = r.long("updated_at"), deletedAt = r.longOrNull("deleted_at"), dirty = false
        )
    }

    fun completionToRow(c: EventCompletionEntity): SyncRow = mapOf(
        "id" to c.id, "event_id" to c.eventId, "occurrence_date" to c.occurrenceDate,
        "completed_at" to c.completedAt, "updated_at" to c.updatedAt,
        // Dòng bỏ tick từ trước Room v4 chỉ có `is_completed = 0`; server không có cột đó, nên gửi như đã xoá mềm
        "deleted_at" to (c.deletedAt ?: c.updatedAt.takeIf { !c.isCompleted })
    )

    /** `is_completed` chỉ có ở app; app quy ước bỏ tick = xoá mềm, nên suy ra từ `deleted_at`. */
    fun completionFromRow(r: SyncRow): EventCompletionEntity {
        val deletedAt = r.longOrNull("deleted_at")
        return EventCompletionEntity(
            id = r.str("id"), eventId = r.str("event_id"), occurrenceDate = r.str("occurrence_date"),
            isCompleted = deletedAt == null, completedAt = r.long("completed_at"),
            updatedAt = r.long("updated_at"), deletedAt = deletedAt, dirty = false
        )
    }

    fun stayToRow(s: StayEntity): SyncRow = mapOf(
        "id" to s.id, "place_name" to s.placeName, "start_at" to s.startAt, "end_at" to s.endAt,
        "color_hex" to s.colorHex, "created_at" to s.createdAt, "updated_at" to s.updatedAt, "deleted_at" to s.deletedAt
    )

    fun stayFromRow(r: SyncRow): StayEntity = StayEntity(
        id = r.str("id"), placeName = r.str("place_name"), startAt = r.str("start_at"), endAt = r.str("end_at"),
        colorHex = r.str("color_hex"), createdAt = r.long("created_at"),
        updatedAt = r.long("updated_at"), deletedAt = r.longOrNull("deleted_at"), dirty = false
    )

    fun noteToRow(n: NoteEntity): SyncRow = mapOf(
        "id" to n.id, "title" to n.title, "body" to n.body, "label" to n.label, "is_pinned" to n.isPinned,
        "created_at" to n.createdAt, "updated_at" to n.updatedAt, "deleted_at" to n.deletedAt,
        "base_updated_at" to n.baseUpdatedAt
    )

    fun noteFromRow(r: SyncRow): NoteEntity = NoteEntity(
        id = r.str("id"), title = r.str("title"), body = r.str("body"), label = r.strOrNull("label"),
        isPinned = r.bool("is_pinned", false), createdAt = r.long("created_at"),
        updatedAt = r.long("updated_at"), deletedAt = r.longOrNull("deleted_at"),
        baseUpdatedAt = r.long("updated_at"), basePinned = r.bool("is_pinned", false), dirty = false
    ).let { it.copy(baseTextHash = it.textHash()) }
}

// JSON số đi qua Moshi thành Double; epoch ms (< 2^53) vẫn chính xác.
internal fun SyncRow.str(key: String): String =
    this[key] as? String ?: throw IllegalArgumentException("Thiếu cột $key")

internal fun SyncRow.strOrNull(key: String): String? = this[key] as? String

internal fun SyncRow.long(key: String): Long = longOrNull(key) ?: throw IllegalArgumentException("Thiếu cột $key")

internal fun SyncRow.longOrNull(key: String): Long? = (this[key] as? Number)?.toLong()

internal fun SyncRow.bool(key: String, default: Boolean): Boolean = when (val v = this[key]) {
    is Boolean -> v
    is Number -> v.toInt() != 0
    else -> default
}
