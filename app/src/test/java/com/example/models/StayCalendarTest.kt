package com.example.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Ví dụ của user: ở quê từ 28/12 đến 9h sáng 31/12, sau đó ở Đà Nẵng đến hết 3/1. */
class StayCalendarTest {
    private val que = Stay("1", "Quê", LocalDateTime.of(2026, 12, 28, 0, 0), LocalDateTime.of(2026, 12, 31, 9, 0), "#22C55E")
    private val daNang = Stay("2", "Đà Nẵng", LocalDateTime.of(2026, 12, 31, 9, 0), LocalDateTime.of(2027, 1, 4, 0, 0), "#0EA5E9")
    private val stays = listOf(daNang, que)

    private fun on(month: Int, day: Int, year: Int = 2026) = StayCalendar.segmentsOn(stays, LocalDate.of(year, month, day))

    @Test
    fun movingDay_isSplitAtNine() {
        val segments = on(12, 31)
        assertEquals(listOf("Quê", "Đà Nẵng"), segments.map { it.stay.placeName })
        assertEquals(listOf(0f to 9f, 9f to 24f), segments.map { it.startHour to it.endHour })
        assertEquals("Quê đến 09:00 → Đà Nẵng từ 09:00", StayCalendar.describeDay(segments))
    }

    @Test
    fun fullDays_haveOnePlace_andDaysOutsideHaveNone() {
        assertEquals("Quê", StayCalendar.describeDay(on(12, 28)))
        assertEquals("Đà Nẵng", StayCalendar.describeDay(on(1, 3, 2027)))
        assertTrue(on(12, 27).isEmpty())
        assertTrue(on(1, 4, 2027).isEmpty())
    }

    @Test
    fun shortVisit_showsBothTimes() {
        val visit = Stay("3", "Huế", LocalDateTime.of(2027, 1, 5, 8, 30), LocalDateTime.of(2027, 1, 5, 17, 0), "#F59E0B")
        val segments = StayCalendar.segmentsOn(listOf(visit), LocalDate.of(2027, 1, 5))
        assertEquals(8.5f, segments.single().startHour)
        assertEquals("Huế 08:30-17:00", StayCalendar.describeDay(segments))
    }

    @Test
    fun rangeText_saysEndOfDayInsteadOfNextMidnight() {
        assertEquals("28/12/2026 → 09:00 31/12/2026", StayCalendar.describeRange(que))
        assertEquals("09:00 31/12/2026 → hết 03/01/2027", StayCalendar.describeRange(daNang))
    }

    @Test
    fun between_includesOnlyVisibleStays() {
        val january = StayCalendar.between(stays, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31))
        assertEquals(listOf("Đà Nẵng"), january.map { it.placeName })
    }

    @Test
    fun color_isReusedForKnownPlace_andUnusedForNewPlace() {
        assertEquals("#22C55E", StayCalendar.colorFor(" quê ", stays))
        assertNotEquals("#22C55E", StayCalendar.colorFor("Huế", stays))
        assertNotEquals("#0EA5E9", StayCalendar.colorFor("Huế", stays))
    }

    @Test
    fun formColor_followsTheNameWhileTyping() {
        assertEquals("#22C55E", StayCalendar.suggestedColor("Quê", null, stays))
        // Gõ tiếp thành nơi khác thì không giữ màu của "Quê"
        assertNotEquals("#22C55E", StayCalendar.suggestedColor("Quê ngoại", null, stays))
    }

    @Test
    fun formColor_whenRenaming_keepsOwnColorOnlyIfNoOtherStayUsesIt() {
        assertEquals("#22C55E", StayCalendar.suggestedColor("Huế", que, stays))
        val secondQue = que.copy(id = "3", start = que.start.plusDays(30), end = que.end.plusDays(30))
        assertNotEquals("#22C55E", StayCalendar.suggestedColor("Huế", secondQue, stays + secondQue))
    }

    /** Kéo từ server về có thể có hai chặng chồng nhau; app không tự lưu như vậy. */
    @Test
    fun overlappingStays_mergeOnlyAtTheSamePlace_andAllShow() {
        val longer = que.copy(id = "3", placeName = "quê ", start = que.start.plusDays(1), end = que.end.plusHours(3))
        val merged = StayCalendar.mergeAdjacent(listOf(que, longer, daNang))
        assertEquals(listOf(que.start to longer.end, daNang.start to daNang.end), merged.map { it.start to it.end })
        assertEquals(3, StayCalendar.segmentsOn(listOf(que, longer, daNang), LocalDate.of(2026, 12, 31)).size)
    }
}
