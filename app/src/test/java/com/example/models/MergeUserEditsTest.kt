package com.example.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Lưu màn sửa khi sự kiện vừa đổi ở máy khác: chỉ ghi những gì người dùng thật sự sửa. */
class MergeUserEditsTest {
    private val nine = LocalDateTime.of(2027, 1, 5, 9, 0)
    private val opened = Event(id = "e1", title = "Hop", startTime = nine, endTime = nine.plusHours(1), category = EventCategory.WORK)

    @Test
    fun `untouched fields take the newer synced values`() {
        val current = opened.copy(
            startTime = nine.plusHours(3), endTime = nine.plusHours(4), isCompleted = true, hasReminder = true, reminderTimeOffsetMins = 30
        )
        val merged = mergeUserEdits(opened, opened.copy(title = "Họp"), current)
        assertEquals(current.copy(title = "Họp"), merged)
    }

    @Test
    fun `edited fields win and start goes with end`() {
        val edited = opened.copy(endTime = nine.plusHours(2), hasReminder = true, isImportant = true)
        val merged = mergeUserEdits(opened, edited, opened.copy(startTime = nine.plusHours(3), endTime = nine.plusHours(4)))
        assertEquals(nine to nine.plusHours(2), merged.startTime to merged.endTime)
        assertTrue(merged.hasReminder && merged.isImportant)
    }

    @Test
    fun `turning the bell off also clears important, other edits keep it`() {
        val loud = opened.copy(hasReminder = true, isImportant = true)
        assertFalse(mergeUserEdits(loud, loud.copy(hasReminder = false, isImportant = false), loud).isImportant)
        val silentImportant = opened.copy(isImportant = true)
        assertTrue(mergeUserEdits(silentImportant, silentImportant.copy(title = "x", isImportant = false), silentImportant).isImportant)
    }

    @Test
    fun `offset text`() {
        assertEquals(listOf("15 phút", "1 giờ", "1 ngày", "90 phút"), listOf(15, 60, 1440, 90).map(::reminderOffsetText))
    }
}
