package com.example.models

import com.example.models.ai.AISuggestedScheduleItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class DayPart(val start: LocalTime, val end: LocalTime) {
    MORNING(LocalTime.of(8, 0), LocalTime.of(12, 0)),
    AFTERNOON(LocalTime.of(12, 0), LocalTime.of(18, 0)),
    EVENING(LocalTime.of(18, 0), LocalTime.of(22, 0))
}

/** Điều kiện tìm giờ do AI hiểu từ lời người dùng; app tự tính giờ trống theo điều kiện này. */
data class SlotRequest(
    val title: String,
    val from: LocalDate,
    val to: LocalDate,
    val durationMinutes: Int,
    val isOnline: Boolean,
    /** Tỉnh/thành hoặc nơi ở để đối chiếu với các chặng; trống nếu không rõ. */
    val place: String = "",
    /** Trống nghĩa là buổi nào cũng được. */
    val dayParts: List<DayPart> = emptyList(),
    val startAfter: LocalTime? = null,
    val endBefore: LocalTime? = null,
    /** Các giờ đã gợi ý mà người dùng không chọn. */
    val exclude: List<LocalDateTime> = emptyList(),
    val categoryType: String = "MEETING",
    val note: String = "",
    /** Người dùng nhờ nhắc buổi này. */
    val remind: Boolean = false
)

data class MeetingSlot(
    val start: LocalDateTime,
    val end: LocalDateTime,
    val reasons: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    /** Ví dụ "T5 31/12, 14:00-15:00". */
    val label: String
        get() {
            val day = if (start.dayOfWeek.value == 7) "CN" else "T${start.dayOfWeek.value + 1}"
            return "$day ${start.format(DATE)}, ${start.format(TIME)}-${end.format(TIME)}"
        }

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

/** Kết quả tìm giờ: [options] theo thứ tự thời gian; không có thì [emptyReason] nói vì sao. */
data class SlotSearchResult(
    val options: List<MeetingSlot>,
    val best: MeetingSlot? = null,
    val emptyReason: String? = null
)

/** Thẻ chọn giờ trong chat: chỉ chọn và thêm được MỘT giờ. */
data class SlotProposal(
    val request: SlotRequest,
    val options: List<MeetingSlot>,
    val best: MeetingSlot,
    val selected: MeetingSlot = best,
    val added: MeetingSlot? = null,
    /** Câu báo khi giờ đang chọn không còn dùng được. */
    val notice: String? = null,
    /** Đã có thẻ mới hơn cho cùng buổi này: khoá thẻ cũ để không thêm hai lần. */
    val replaced: Boolean = false,
    /** Người dùng bật chuông nhắc cho giờ sẽ thêm. */
    val hasReminder: Boolean = false,
    val reminderOffsetMins: Int = DEFAULT_REMINDER_OFFSET_MINS,
    val isImportant: Boolean = false
) {
    val isOpen: Boolean get() = added == null && !replaced

    fun toScheduleItem(slot: MeetingSlot) = AISuggestedScheduleItem(
        title = request.title,
        date = slot.start.toLocalDate(),
        startTime = slot.start.toLocalTime(),
        endTime = slot.end.toLocalTime(),
        categoryType = request.categoryType,
        reminderNote = listOf(whereText, request.note).filter { it.isNotBlank() }.joinToString(" · "),
        hasReminder = hasReminder,
        reminderOffsetMins = reminderOffsetMins,
        isImportant = isImportant
    )

    val whereText: String
        get() = when {
            request.isOnline -> "Online"
            request.place.isNotBlank() -> "Tại ${request.place}"
            else -> ""
        }

    /** Gửi kèm cho AI ở lượt sau, để AI hiểu "giờ khác đi" hoặc "chọn cái thứ hai". */
    fun describeForModel(): String = buildString {
        append("[App đã hiện thẻ chọn giờ cho \"${request.title}\": ")
        append(options.mapIndexed { i, o -> "${i + 1}) ${o.start} đến ${o.end.toLocalTime()}" }.joinToString("; "))
        append(if (added != null) ". Người dùng đã thêm giờ ${added.start} vào lịch]" else ". Người dùng chưa thêm giờ nào]")
    }
}
