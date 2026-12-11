package com.example.viewmodel

import com.example.data.entities.EventEntity
import com.example.models.sourceLabelOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EventSourceAndMergeTest {
    @Test
    fun sourceLabel_onlyForExternalSources() {
        assertNull(sourceLabelOf("app"))
        assertNull(sourceLabelOf(""))
        assertEquals("Gmail", sourceLabelOf("gmail"))
        assertEquals("Google Chat", sourceLabelOf("google_chat"))
        assertEquals("Zalo", sourceLabelOf("zalo"))
    }

    @Test
    fun editingGmailEvent_keepsSourceExternalIdAndColumnsTheScreenCannotEdit() {
        val stored = EventEntity(
            id = "e1", title = "Phỏng vấn", description = "cũ", boardId = "b1", startDate = "2026-12-20",
            startTime = "09:00", endTime = "10:00", location = "Tầng 3", reminderNote = "Mang CV",
            source = "gmail", externalId = "msg-123", createdAt = 100
        )
        // Màn sửa dựng lại dòng từ model UI: không có source/external_id/location
        val edited = EventEntity(
            id = "e1", title = "Phỏng vấn vòng 2", description = "mới", boardId = "b2", startDate = "2026-12-21",
            startTime = "14:00", endTime = "15:00", isCompleted = true, hasReminder = true, isImportant = true
        )

        val merged = mergeEditedEvent(stored, edited)

        assertEquals("Phỏng vấn vòng 2", merged.title)
        assertEquals("mới", merged.description)
        assertEquals("b2", merged.boardId)
        assertEquals("2026-12-21", merged.startDate)
        assertEquals("14:00", merged.startTime)
        assertEquals(true, merged.isCompleted)
        assertEquals(true, merged.isImportant)
        assertEquals("gmail", merged.source)
        assertEquals("msg-123", merged.externalId)
        assertEquals("Tầng 3", merged.location)
        assertEquals("Mang CV", merged.reminderNote)
        assertEquals(100L, merged.createdAt)
    }
}
