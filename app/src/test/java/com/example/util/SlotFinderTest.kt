package com.example.util

import com.example.models.DayPart
import com.example.models.Event
import com.example.models.EventCategory
import com.example.models.SlotRequest
import com.example.models.Stay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Ví dụ của người dùng: 28/12 đến 9h 31/12 ở quê, sau đó ở Đà Nẵng tới hết 3/1. */
class SlotFinderTest {
    private val now = LocalDateTime.of(2026, 12, 30, 20, 0)
    private val stays = listOf(
        stay("Quê", "2026-12-28T00:00", "2026-12-31T09:00"),
        stay("Đà Nẵng", "2026-12-31T09:00", "2027-01-04T00:00")
    )

    private fun stay(place: String, start: String, end: String) =
        Stay(place + start, place, LocalDateTime.parse(start), LocalDateTime.parse(end), "#22C55E")

    private fun event(title: String, start: String, end: String, category: EventCategory = EventCategory.WORK) =
        Event(title = title, startTime = LocalDateTime.parse(start), endTime = LocalDateTime.parse(end), category = category)

    private fun request(
        online: Boolean = false,
        place: String = "Đà Nẵng",
        from: LocalDate = LocalDate.of(2026, 12, 30),
        to: LocalDate = LocalDate.of(2027, 1, 3),
        parts: List<DayPart> = emptyList(),
        minutes: Int = 60
    ) = SlotRequest("Họp với Bạn", from, to, minutes, online, place, parts)

    @Test
    fun `offers three separate options on different days`() {
        val result = SlotFinder.find(request(), emptyList(), stays, now)
        assertEquals(3, result.options.size)
        assertEquals(3, result.options.map { it.start.toLocalDate() }.distinct().size)
        assertEquals(result.options.sortedBy { it.start }, result.options)
        assertTrue(result.best in result.options)
        assertTrue(result.options.all { "Lúc này bạn ở Đà Nẵng" in it.reasons && it.warnings.isEmpty() })
    }

    @Test
    fun `in person meeting keeps two hours after arriving`() {
        val day = LocalDate.of(2026, 12, 31)
        val result = SlotFinder.find(request(from = day, to = day, parts = listOf(DayPart.MORNING)), emptyList(), stays, now)
        assertEquals(listOf(LocalDateTime.of(2026, 12, 31, 11, 0)), result.options.map { it.start })
    }

    @Test
    fun `in person meeting at the wrong place finds nothing and says why`() {
        val result = SlotFinder.find(request(place = "Quê", from = LocalDate.of(2027, 1, 1)), emptyList(), stays, now)
        assertTrue(result.options.isEmpty())
        assertNull(result.best)
        assertTrue(result.emptyReason!!, result.emptyReason!!.contains("không ở Quê"))
    }

    @Test
    fun `place written differently by the AI is still the recorded place`() {
        listOf("TP Đà Nẵng", "da nang", "Thành phố Đà Nẵng").forEach {
            assertEquals(it, 3, SlotFinder.find(request(place = it), emptyList(), stays, now).options.size)
        }
    }

    @Test
    fun `online meeting near the move is allowed with a warning`() {
        val day = LocalDate.of(2026, 12, 31)
        val result = SlotFinder.find(
            request(online = true, from = day, to = day, parts = listOf(DayPart.MORNING), minutes = 240), emptyList(), stays, now
        )
        assertTrue(result.options.single().warnings.single().contains("đổi nơi ở (09:00 31/12)"))
    }

    @Test
    fun `days without a recorded stay come after known ones and carry a warning`() {
        val result = SlotFinder.find(request(from = LocalDate.of(2027, 1, 3), to = LocalDate.of(2027, 1, 6)), emptyList(), stays, now)
        assertEquals(LocalDate.of(2027, 1, 3), result.best!!.start.toLocalDate())
        val unknown = result.options.filter { it.start.toLocalDate() > LocalDate.of(2027, 1, 3) }
        assertTrue(unknown.all { it.warnings.any { w -> w.contains("Chưa ghi nơi ở") } })
    }

    @Test
    fun `never overlaps a busy event but ignores holidays`() {
        val day = LocalDate.of(2027, 1, 1)
        val events = listOf(
            event("Học Kotlin", "2027-01-01T08:00", "2027-01-01T10:30"),
            event("Tết Dương lịch", "2027-01-01T00:00", "2027-01-01T23:59", EventCategory.HOLIDAY)
        )
        val result = SlotFinder.find(request(from = day, to = day, parts = listOf(DayPart.MORNING)), events, stays, now)
        assertEquals(LocalTime.of(11, 0), result.best!!.start.toLocalTime())
        assertTrue(result.options.all { it.start >= LocalDateTime.of(2027, 1, 1, 10, 30) })
        assertTrue(result.best!!.reasons.toString(), result.best!!.reasons.contains("30 phút sau \"Học Kotlin\" (10:30)"))
    }

    @Test
    fun `an event right before the slot is warned`() {
        val day = LocalDate.of(2027, 1, 1)
        val events = listOf(event("Học", "2027-01-01T08:00", "2027-01-01T11:00"))
        val result = SlotFinder.find(request(from = day, to = day, parts = listOf(DayPart.MORNING)), events, stays, now)
        assertTrue(result.options.single().warnings.single().contains("Sát ngay sau \"Học\""))
    }

    @Test
    fun `past and too soon times are skipped`() {
        val today = now.toLocalDate()
        val result = SlotFinder.find(request(online = true, from = today, to = today), emptyList(), emptyList(), now)
        assertEquals(listOf(LocalDateTime.of(2026, 12, 30, 21, 0)), result.options.map { it.start })
        val tooLate = SlotFinder.find(request(online = true, from = today, to = today), emptyList(), emptyList(), now.withHour(21).withMinute(30))
        assertTrue(tooLate.emptyReason!!.contains("không còn khung nào đủ 1 tiếng"))
    }

    @Test
    fun `explicit hours win over the default day`() {
        val day = LocalDate.of(2027, 1, 2)
        val request = request(from = day, to = day).copy(startAfter = LocalTime.of(6, 0), endBefore = LocalTime.of(7, 30))
        val times = SlotFinder.find(request, emptyList(), stays, now).options.map { it.start.toLocalTime() }
        assertEquals(LocalTime.of(6, 0), times.single())
    }

    @Test
    fun `times already offered are not offered again`() {
        val first = SlotFinder.find(request(), emptyList(), stays, now).options
        val second = SlotFinder.find(request().copy(exclude = first.map { it.start }), emptyList(), stays, now).options
        assertEquals(3, second.size)
        assertTrue(second.none { s -> first.any { it.start < s.end && it.end > s.start } })
    }

    @Test
    fun `a full calendar is reported`() {
        val events = listOf(event("Trại", "2026-12-30T00:00", "2027-01-04T00:00"))
        assertTrue(SlotFinder.find(request(), events, stays, now).emptyReason!!.contains("đã kín"))
    }

    @Test
    fun `two stays in a row at one place are not a move`() {
        val split = listOf(
            stay("Đà Nẵng", "2026-12-31T00:00", "2027-01-01T10:00"),
            stay("đà nẵng", "2027-01-01T10:00", "2027-01-04T00:00")
        )
        val day = LocalDate.of(2027, 1, 1)
        val result = SlotFinder.find(request(from = day, to = day, parts = listOf(DayPart.MORNING), minutes = 240), emptyList(), split, now)
        assertEquals(1, result.options.size)
    }

    @Test
    fun `clash check finds the event taking the slot`() {
        val slot = SlotFinder.find(request(), emptyList(), stays, now).best!!
        assertNull(SlotFinder.clashWith(slot, emptyList()))
        assertNotNull(SlotFinder.clashWith(slot, listOf(Event(title = "X", startTime = slot.start, endTime = slot.end, category = EventCategory.WORK))))
    }

    private fun onlineTimes(minutes: Int, parts: List<DayPart> = emptyList(), after: String? = null, before: String? = null): List<LocalTime> {
        val day = LocalDate.of(2027, 1, 2)
        val r = request(online = true, from = day, to = day, parts = parts, minutes = minutes)
            .copy(startAfter = after?.let(LocalTime::parse), endBefore = before?.let(LocalTime::parse))
        return SlotFinder.find(r, emptyList(), emptyList(), now).options.map { it.start.toLocalTime() }
    }

    @Test
    fun `explicit hours may go outside the day part`() {
        assertEquals(listOf(LocalTime.of(6, 0)), onlineTimes(180, listOf(DayPart.MORNING), "06:00", "09:00"))
        assertEquals(listOf(LocalTime.of(18, 0)), onlineTimes(300, listOf(DayPart.EVENING), before = "23:00"))
        assertEquals(listOf(LocalTime.of(22, 0)), onlineTimes(90, after = "22:00"))
        assertEquals(listOf(LocalTime.of(5, 0)), onlineTimes(180, before = "08:00"))
    }

    @Test
    fun `day part still limits the side the user did not state`() {
        assertEquals(listOf(LocalTime.of(15, 0)), onlineTimes(180, listOf(DayPart.AFTERNOON), after = "15:00"))
    }

    @Test
    fun `morning and afternoon together are one window`() {
        assertEquals(1, onlineTimes(480, listOf(DayPart.AFTERNOON, DayPart.MORNING)).size)
    }

    @Test
    fun `another time never overlaps a long one already offered`() {
        val first = SlotFinder.find(request(minutes = 120), emptyList(), stays, now).options
        val second = SlotFinder.find(request(minutes = 120).copy(exclude = first.map { it.start }), emptyList(), stays, now).options
        assertTrue(second.isNotEmpty())
        assertTrue(second.none { s -> first.any { it.start < s.end && it.end > s.start } })
    }

    @Test
    fun `event without a time warns but does not block the day`() {
        val day = LocalDate.of(2027, 1, 2)
        val deadline = event("Hạn nộp báo cáo", "2027-01-02T00:00", "2027-01-02T23:59")
        val result = SlotFinder.find(request(from = day, to = day), listOf(deadline), stays, now)
        assertEquals(3, result.options.size)
        assertTrue(result.options.all { it.warnings.single().contains("Hạn nộp báo cáo") })
        assertNull(SlotFinder.clashWith(result.best!!, listOf(deadline)))
    }

    @Test
    fun `overlapping stays at two places count as being at neither`() {
        val both = stays + stay("Huế", "2027-01-01T00:00", "2027-01-04T00:00")
        val day = LocalDate.of(2027, 1, 2)
        assertTrue(SlotFinder.find(request(from = day, to = day), emptyList(), both, now).options.isEmpty())
        assertEquals(3, SlotFinder.find(request(from = day, to = day), emptyList(), stays, now).options.size)
    }
}
