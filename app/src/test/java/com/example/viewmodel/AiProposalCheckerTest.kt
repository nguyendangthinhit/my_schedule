package com.example.viewmodel

import com.example.models.Event
import com.example.models.EventCategory
import com.example.models.ai.AISuggestedScheduleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric: cần org.json thật (JVM thường chỉ có bản giả)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiProposalCheckerTest {

    private val day = LocalDate.of(2026, 12, 1)

    private fun event(id: String, title: String, start: String, end: String) = Event(
        id = id,
        title = title,
        startTime = LocalDateTime.of(day, LocalTime.parse(start)),
        endTime = LocalDateTime.of(day, LocalTime.parse(end)),
        category = EventCategory.WORK
    )

    private fun item(title: String, start: String, end: String, date: LocalDate = day) = AISuggestedScheduleItem(
        title = title,
        date = date,
        startTime = LocalTime.parse(start),
        endTime = LocalTime.parse(end)
    )

    // ---- Xóa ----

    private val events = listOf(
        event("id-1", "Họp nhóm", "09:00", "10:00"),
        event("id-2", "Học Toán", "14:00", "16:00")
    )
    private val refMap = mapOf("E1" to "id-1", "E2" to "id-2")

    @Test
    fun `no delete block returns text untouched`() {
        val r = AiProposalChecker.extractDeletions("Chào bạn", refMap, events)
        assertFalse(r.hadBlock)
        assertTrue(r.candidates.isEmpty())
        assertNull(r.note)
        assertEquals("Chào bạn", r.text)
    }

    @Test
    fun `valid refs map to real events with no warning`() {
        val r = AiProposalChecker.extractDeletions("Xóa nhé\n```delete_json\n[\"E1\", \"e2\"]\n```", refMap, events)
        assertEquals(listOf("id-1", "id-2"), r.candidates.map { it.eventId })
        assertNull(r.note)
        assertEquals("Xóa nhé", r.text)
    }

    @Test
    fun `invented refs are dropped and reported`() {
        val r = AiProposalChecker.extractDeletions("```delete_json\n[\"E1\", \"E9\"]\n```", refMap, events)
        assertEquals(listOf("id-1"), r.candidates.map { it.eventId })
        assertNotNull(r.note)
        assertTrue(r.note!!.contains("E9"))
        assertTrue(r.note!!.contains("1 khớp"))
    }

    @Test
    fun `all refs invented deletes nothing and says so`() {
        val r = AiProposalChecker.extractDeletions("```delete_json\n[\"E8\", \"E9\"]\n```", refMap, events)
        assertTrue(r.hadBlock)
        assertTrue(r.candidates.isEmpty())
        assertTrue(r.note!!.contains("chưa xóa lịch nào"))
    }

    @Test
    fun `empty or unreadable delete list deletes nothing and says so`() {
        val empty = AiProposalChecker.extractDeletions("```delete_json\n[]\n```", refMap, events)
        assertTrue(empty.hadBlock && empty.candidates.isEmpty() && empty.note != null)

        val broken = AiProposalChecker.extractDeletions("delete_json [\"E1\", ", refMap, events)
        // Khối không đóng thì không khớp mẫu: coi như không có đề xuất xóa, không xóa gì
        assertTrue(broken.candidates.isEmpty())
    }

    @Test
    fun `duplicate refs count once`() {
        val r = AiProposalChecker.extractDeletions("```delete_json\n[\"E1\", \"E1\"]\n```", refMap, events)
        assertEquals(1, r.candidates.size)
        assertNull(r.note)
    }

    // ---- Thêm ----

    @Test
    fun `identical existing event is flagged and unticked`() {
        val out = AiProposalChecker.annotate(listOf(item("họp nhóm", "09:00", "10:00")), events).single()
        assertFalse(out.isSelected)
        assertTrue(out.warnings.any { it.contains("giống hệt") })
    }

    @Test
    fun `overlapping event is warned but stays ticked`() {
        val out = AiProposalChecker.annotate(listOf(item("Cà phê", "09:30", "10:30")), events).single()
        assertTrue(out.isSelected)
        assertTrue(out.warnings.single().contains("Họp nhóm"))
    }

    @Test
    fun `back-to-back events do not count as overlap`() {
        val out = AiProposalChecker.annotate(listOf(item("Cà phê", "10:00", "11:00")), events).single()
        assertTrue(out.warnings.isEmpty())
        assertTrue(out.isSelected)
    }

    @Test
    fun `other day does not clash`() {
        val out = AiProposalChecker.annotate(listOf(item("Họp nhóm", "09:00", "10:00", day.plusDays(1))), events).single()
        assertTrue(out.warnings.isEmpty())
    }

    @Test
    fun `duplicate inside the same batch is flagged`() {
        val out = AiProposalChecker.annotate(
            listOf(item("Ôn bài", "20:00", "21:00"), item("ôn bài", "20:00", "21:00")),
            emptyList()
        )
        assertTrue(out[0].isSelected && out[0].warnings.isEmpty())
        assertFalse(out[1].isSelected)
        assertTrue(out[1].warnings.single().contains("Trùng"))
    }

    @Test
    fun `event pending deletion is ignored so move or edit is not flagged`() {
        // "Dời họp nhóm 09:00 -> 09:30": xóa id-1 + thêm bản mới đụng giờ bản cũ
        val moved = item("Họp nhóm", "09:30", "10:30")
        val same = item("Họp nhóm", "09:00", "10:00")
        val out = AiProposalChecker.annotate(listOf(moved, same), events, ignoreEventIds = setOf("id-1"))
        assertTrue(out.all { it.warnings.isEmpty() && it.isSelected })
    }

    @Test
    fun `end not after start is treated as one hour when checking overlap`() {
        // 09:30 -> 09:00 (sai) sẽ được lưu thành 09:30-10:30, đụng Họp nhóm 09:00-10:00
        val out = AiProposalChecker.annotate(listOf(item("Cà phê", "09:30", "09:00")), events).single()
        assertTrue(out.warnings.any { it.contains("Đụng giờ") })
    }

    @Test
    fun `existing warnings are kept`() {
        val src = item("Mới", "20:00", "21:00").copy(warnings = listOf("AI không ghi ngày"))
        val out = AiProposalChecker.annotate(listOf(src), events).single()
        assertEquals(listOf("AI không ghi ngày"), out.warnings)
    }
}
