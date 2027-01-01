package com.example.util

import com.example.models.Stay
import com.example.models.StayCalendar
import com.example.models.ai.AISuggestedScheduleItem
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Cảnh báo khi lịch AI đề xuất diễn ra ở nơi người dùng không có mặt. Chỉ báo, không chặn. Cùng luật với agent chính
 * (D-42, `docs/agent-chinh/calendar-agent-mcp-tools.md` mục 6). App tự so, không gửi kết quả cho AI.
 */
object PlaceWarning {
    private val DATE_TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM")

    /** Câu cảnh báo cho [item], null nếu không có gì cần báo. Chưa ghi nơi ở nào (không dùng tính năng) thì không báo. */
    fun of(item: AISuggestedScheduleItem, stays: List<Stay>): String? {
        if (stays.isEmpty() || item.isOnline == true) return null
        // Chỉ xét quanh ngày đó, như agent chính: tên ghi khác đi từ lâu không làm sai kết quả hôm nay
        val near = StayCalendar.between(stays, item.date.minusDays(1), item.date.plusDays(1))
        // Ghi chú đúng bằng tên một nơi đã ghi ("Quê") thì đó là nơi diễn ra
        val place = item.place.ifBlank { item.reminderNote.takeIf { note -> note.isNotBlank() && near.any { StayCalendar.isAt(it, note, near) } }.orEmpty() }
        if (place.isBlank() && item.isOnline == null) return null

        val (start, end) = item.period
        val spans = StayCalendar.mergeAdjacent(near)
        val here = StayCalendar.overlapping(spans, start, end)
        val hereNames = here.map { it.placeName.trim() }.distinctBy { it.lowercase() }.joinToString(" và ")

        if (place.isBlank()) return if (here.isEmpty()) null else "Lúc đó bạn ở $hereNames, bạn xem lại địa điểm"
        if (here.isEmpty()) return "Chưa ghi nơi ở lúc đó, bạn kiểm tra lại"
        if (here.any { !StayCalendar.isAt(it, place, spans) }) return "Việc này ở $place, nhưng lúc đó bạn ở $hereNames"

        // Việc cả ngày không có giờ để tính "sát": chỉ báo khi đổi nơi trong chính ngày đó
        val isAllDay = start.toLocalTime() == LocalTime.MIDNIGHT && !end.isBefore(start.toLocalDate().atTime(23, 59))
        val buffer = if (isAllDay) 0L else StayCalendar.MOVE_BUFFER_HOURS
        return spans.flatMap { listOf(it.start, it.end) }
            .filter { start < it.plusHours(buffer) && end > it.minusHours(buffer) }
            .minByOrNull { distance(it, start, end) }
            ?.let { "Sát lúc bạn đổi nơi ở (${it.format(DATE_TIME)})" }
    }

    private fun distance(move: LocalDateTime, start: LocalDateTime, end: LocalDateTime): Duration =
        maxOf(Duration.between(move, start), Duration.between(end, move), Duration.ZERO)
}
