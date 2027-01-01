package com.example.util

import com.example.models.DayPart
import com.example.models.Event
import com.example.models.EventCategory
import com.example.models.MeetingSlot
import com.example.models.SlotRequest
import com.example.models.SlotSearchResult
import com.example.models.Stay
import com.example.models.StayCalendar
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Tìm giờ trống từ lịch thật và nơi ở. Không phụ thuộc giao diện, DB hay AI. */
object SlotFinder {
    private val DAY_START = LocalTime.of(8, 0)
    private val DAY_END = LocalTime.of(22, 0)
    private val EARLIEST = LocalTime.of(5, 0)
    private val LATEST = LocalTime.of(23, 59)
    private const val STEP_MINUTES = 30L
    private const val LEAD_MINUTES = 60L
    private const val MOVE_BUFFER_HOURS = StayCalendar.MOVE_BUFFER_HOURS
    private const val TIGHT_GAP_MINUTES = 30L
    private const val MAX_OPTIONS = 3
    const val MAX_RANGE_DAYS = 31L

    private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    private val DATE_TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM")

    fun find(request: SlotRequest, events: List<Event>, stays: List<Stay>, now: LocalDateTime): SlotSearchResult {
        val rangeStart = request.from.atStartOfDay()
        val rangeEnd = minOf(request.to, request.from.plusDays(MAX_RANGE_DAYS - 1)).plusDays(1).atStartOfDay()
        val inRange = events.filter { it.startTime < rangeEnd && it.endTime > rangeStart }.sortedBy { it.startTime }
        val calendar = Calendar(
            request = request,
            busy = inRange.filter { takesTime(it) },
            allDay = inRange.filter { isAllDay(it) },
            stays = StayCalendar.mergeAdjacent(StayCalendar.overlapping(stays, rangeStart.minusDays(1), rangeEnd.plusDays(1)))
        )

        val inTime = candidates(request, rangeStart, rangeEnd).filter { it.start >= now.plusMinutes(LEAD_MINUTES) }
        val free = inTime.filter { slot -> calendar.busy.none { it.startTime < slot.end && it.endTime > slot.start } }
        val allowed = free.filter { request.isOnline || calendar.canMeetInPerson(it) }

        if (allowed.isEmpty()) {
            val reason = when {
                inTime.isEmpty() -> "Khoảng ngày và buổi này không còn khung nào đủ ${durationText(request.durationMinutes.toLong())}."
                free.isEmpty() -> "Lịch của bạn đã kín trong khoảng này."
                request.place.isBlank() -> "Các giờ trống đều sát lúc bạn đổi nơi ở (mình chừa $MOVE_BUFFER_HOURS tiếng trước và sau)."
                else -> "Các giờ trống trong khoảng này đều lúc bạn không ở ${request.place}, hoặc sát lúc đổi nơi ở (mình chừa $MOVE_BUFFER_HOURS tiếng trước và sau)."
            }
            val limit = if (request.to.plusDays(1).atStartOfDay() > rangeEnd) " (Mình chỉ tìm tối đa $MAX_RANGE_DAYS ngày.)" else ""
            return SlotSearchResult(emptyList(), emptyReason = "$reason$limit Bạn thử đổi ngày, đổi buổi hoặc họp online nhé.")
        }

        // Lấy lần lượt giờ tốt nhất, ưu tiên khác ngày rồi khác buổi để các lựa chọn không na ná nhau
        val scores = allowed.associateWith { calendar.score(it) }
        val picked = mutableListOf<MeetingSlot>()
        while (picked.size < MAX_OPTIONS) {
            val next = allowed
                .filter { slot -> picked.none { it.start < slot.end && it.end > slot.start } }
                .minByOrNull { slot ->
                    scores.getValue(slot) +
                        picked.count { it.start.toLocalDate() == slot.start.toLocalDate() } * 15 +
                        picked.count { partOf(it) == partOf(slot) } * 6
                } ?: break
            picked += next
        }
        val explained = picked.map { calendar.explain(it) }
        return SlotSearchResult(options = explained.sortedBy { it.start }, best = explained.first())
    }

    /** Lịch khác đang chiếm giờ của [slot], dùng để kiểm tra lại lúc người dùng bấm thêm. */
    fun clashWith(slot: MeetingSlot, events: List<Event>): Event? =
        events.firstOrNull { takesTime(it) && it.startTime < slot.end && it.endTime > slot.start }

    /** Sự kiện không ghi giờ (ví dụ hạn nộp bài) được đọc thành 00:00-23:59: chỉ nhắc, không coi là bận cả ngày. */
    private fun isAllDay(event: Event): Boolean =
        event.category.id != EventCategory.HOLIDAY.id && event.startTime.toLocalTime() == LocalTime.MIDNIGHT &&
            event.endTime == event.date.atTime(LATEST)

    private fun takesTime(event: Event): Boolean = event.category.id != EventCategory.HOLIDAY.id && !isAllDay(event)

    private fun candidates(request: SlotRequest, rangeStart: LocalDateTime, rangeEnd: LocalDateTime): List<MeetingSlot> {
        val windows = windows(request)
        return generateSequence(rangeStart.toLocalDate()) { it.plusDays(1) }
            .takeWhile { it.atStartOfDay() < rangeEnd }
            .flatMap { date ->
                windows.asSequence().flatMap { (from, to) ->
                    generateSequence(date.atTime(from)) { it.plusMinutes(STEP_MINUTES) }
                        .map { MeetingSlot(it, it.plusMinutes(request.durationMinutes.toLong())) }
                        .takeWhile { it.end <= date.atTime(to) }
                }
            }
            .distinct()
            .filter { slot -> request.exclude.none { it < slot.end && it.plusMinutes(request.durationMinutes.toLong()) > slot.start } }
            .toList()
    }

    /**
     * Các khung giờ trong ngày. Buổi liền nhau được gộp (sáng + chiều là 8h-18h). Khung giờ người dùng nêu rõ
     * được nới ra ngoài buổi và ngoài 8h-22h: "sáng, 6h-9h" là 6h-9h, "sau 22h" là tới hết ngày.
     */
    private fun windows(request: SlotRequest): List<Pair<LocalTime, LocalTime>> {
        val after = request.startAfter
        val before = request.endBefore
        fun tooShort(from: LocalTime, to: LocalTime) = Duration.between(from, to).toMinutes() < request.durationMinutes
        val explicit = (after ?: if (before != null && tooShort(DAY_START, before)) EARLIEST else DAY_START) to
            (before ?: if (after != null && tooShort(after, DAY_END)) LATEST else DAY_END)

        val parts = request.dayParts.distinct().sorted().fold(emptyList<Pair<LocalTime, LocalTime>>()) { merged, part ->
            val last = merged.lastOrNull()
            if (last != null && last.second == part.start) merged.dropLast(1) + (last.first to part.end)
            else merged + (part.start to part.end)
        }
        val cut = parts.mapIndexed { i, (from, to) ->
            val start = if (after == null) from else if (i == 0) after else maxOf(from, after)
            val end = if (before == null) to else if (i == parts.lastIndex) before else minOf(to, before)
            start to end
        }.filter { (from, to) -> from < to }
        return cut.ifEmpty { listOf(explicit) }
    }

    private fun partOf(slot: MeetingSlot): DayPart = when {
        slot.start.toLocalTime() < DayPart.AFTERNOON.start -> DayPart.MORNING
        slot.start.toLocalTime() < DayPart.EVENING.start -> DayPart.AFTERNOON
        else -> DayPart.EVENING
    }

    fun durationText(minutes: Long): String {
        val hours = minutes / 60
        val rest = minutes % 60
        return listOfNotNull(if (hours > 0) "$hours tiếng" else null, if (rest > 0) "$rest phút" else null)
            .joinToString(" ").ifEmpty { "0 phút" }
    }

    /** Lịch bận và nơi ở trong khoảng đang tìm. */
    private class Calendar(val request: SlotRequest, val busy: List<Event>, val allDay: List<Event>, val stays: List<Stay>) {
        private fun allDayOn(slot: MeetingSlot): Event? = allDay.firstOrNull { it.date == slot.start.toLocalDate() }

        private val moves = stays.flatMap { listOf(it.start, it.end) }.distinct()

        private fun moveNear(slot: MeetingSlot): LocalDateTime? = moves.firstOrNull {
            slot.start < it.plusHours(MOVE_BUFFER_HOURS) && slot.end > it.minusHours(MOVE_BUFFER_HOURS)
        }

        private fun staysAt(slot: MeetingSlot): List<Stay> = StayCalendar.overlapping(stays, slot.start, slot.end)

        fun canMeetInPerson(slot: MeetingSlot): Boolean {
            if (moveNear(slot) != null) return false
            // Hai chặng chồng nhau mà khác nơi thì coi như không ở nơi đó (doc 12 mục 3)
            return request.place.isBlank() || staysAt(slot).all { StayCalendar.isAt(it, request.place, stays) }
        }

        private fun previous(slot: MeetingSlot): Event? =
            busy.filter { it.endTime <= slot.start && it.endTime.toLocalDate() == slot.start.toLocalDate() }.maxByOrNull { it.endTime }

        private fun next(slot: MeetingSlot): Event? =
            busy.filter { it.startTime >= slot.end && it.startTime.toLocalDate() == slot.end.toLocalDate() }.minByOrNull { it.startTime }

        private fun gapBefore(slot: MeetingSlot): Long? = previous(slot)?.let { Duration.between(it.endTime, slot.start).toMinutes() }
        private fun gapAfter(slot: MeetingSlot): Long? = next(slot)?.let { Duration.between(slot.end, it.startTime).toMinutes() }

        private fun isTight(slot: MeetingSlot): Boolean =
            listOfNotNull(gapBefore(slot), gapAfter(slot)).any { it < TIGHT_GAP_MINUTES }

        /** Càng nhỏ càng tốt. */
        fun score(slot: MeetingSlot): Double {
            val startHour = slot.start.toLocalTime().toSecondOfDay() / 3600.0
            val lunch = slot.start.toLocalTime() < LocalTime.of(13, 0) && slot.end.toLocalTime() > LocalTime.NOON
            var score = ChronoUnit.DAYS.between(request.from, slot.start.toLocalDate()) * 2.0
            score += listOf(9.0, 14.0, 19.0).minOf { abs(it - startHour) }
            score += busy.count { it.startTime.toLocalDate() == slot.start.toLocalDate() } * 1.5
            if (slot.start.minute != 0) score += 1
            if (lunch) score += 4
            if (isTight(slot)) score += 20
            if (allDayOn(slot) != null) score += 10
            if (request.isOnline && moveNear(slot) != null) score += 50
            if (!request.isOnline && staysAt(slot).isEmpty()) score += 100
            return score
        }

        fun explain(slot: MeetingSlot): MeetingSlot {
            val reasons = mutableListOf<String>()
            val warnings = mutableListOf<String>()

            val staying = staysAt(slot)
            val move = moveNear(slot)
            when {
                move != null -> warnings += "Gần lúc bạn đổi nơi ở (${move.format(DATE_TIME)})"
                staying.isNotEmpty() -> reasons += "Lúc này bạn ở ${staying.joinToString(" hoặc ") { it.placeName }}"
                !request.isOnline -> warnings += "Chưa ghi nơi ở lúc này, bạn kiểm tra lại"
            }

            val wholeDay = allDayOn(slot)
            if (wholeDay != null) warnings += "Ngày này có \"${wholeDay.title}\" (không ghi giờ)"

            val before = previous(slot)
            val after = next(slot)
            if (before == null && after == null) {
                val dayHasEvent = busy.any { it.startTime.toLocalDate() == slot.start.toLocalDate() }
                if (!dayHasEvent && wholeDay == null) reasons += "Ngày này chưa có lịch nào"
            }
            before?.let { describeGap(gapBefore(slot)!!, "sau", it, it.endTime, reasons, warnings) }
            after?.let { describeGap(gapAfter(slot)!!, "trước", it, it.startTime, reasons, warnings) }
            return slot.copy(reasons = reasons, warnings = warnings)
        }

        private fun describeGap(
            gap: Long, side: String, event: Event, at: LocalDateTime,
            reasons: MutableList<String>, warnings: MutableList<String>
        ) {
            val name = "\"${event.title}\" (${at.format(TIME)})"
            when {
                gap == 0L -> warnings += "Sát ngay $side $name"
                gap < TIGHT_GAP_MINUTES -> warnings += "Chỉ cách $gap phút $side $name"
                else -> reasons += "${durationText(gap).replaceFirstChar { it.uppercase() }} $side $name"
            }
        }
    }
}
