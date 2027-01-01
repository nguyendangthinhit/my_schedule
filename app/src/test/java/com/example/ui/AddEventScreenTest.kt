package com.example.ui

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.EventRepository
import com.example.data.entities.BoardEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.ReminderEntity
import com.example.ui.screens.AddEventScreen
import com.example.viewmodel.ScheduleViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Màn thêm/sửa: chuông mặc định tắt; đồng bộ chạy trong lúc đang sửa không làm mất nội dung. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddEventScreenTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var db: AppDatabase
    private lateinit var repository: EventRepository
    private val stored = EventEntity(
        id = "e1", title = "Hop", boardId = "b1", startDate = "2027-01-05", startTime = "09:00", endTime = "10:00"
    )

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repository = EventRepository(db.scheduleDao())
        repository.insertBoard(BoardEntity(id = "b1", name = "Việc", colorHex = "#3B82F6"))
        repository.insertEvent(stored, emptyList())
        Unit
    }

    @After
    fun tearDown() = db.close()

    /** Room báo thay đổi từ luồng nền về luồng chính, nên phải cho luồng chính chạy trong lúc chờ. */
    private fun waitFor(condition: () -> Boolean) = rule.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun open(eventId: String?): ScheduleViewModel {
        val viewModel = ScheduleViewModel(repository)
        rule.setContent { AddEventScreen(viewModel, eventId = eventId, onBack = {}) }
        waitFor { viewModel.events.value.any { it.id == "e1" } }
        rule.waitForIdle()
        return viewModel
    }

    private fun event() = runBlocking { repository.getEventById("e1") }

    @Test
    fun newEvent_hasNoReminderUntilTheUserTurnsItOn() {
        open(null)
        rule.onNodeWithTag("switch_reminder").performScrollTo().assertIsOff().performClick().assertIsOn()
    }

    @Test
    fun changesSyncedWhileEditing_areKept_andSoIsTheTyping() {
        val viewModel = open("e1")
        rule.onNode(hasSetTextAction() and hasText("Hop")).performTextReplacement("Họp nhóm")
        // Máy khác dời giờ và bật nhắc trong lúc đang gõ
        runBlocking {
            repository.updateEvent(
                event()!!.copy(startDate = "2027-01-06", startTime = "14:00", endTime = "15:00", hasReminder = true),
                listOf(ReminderEntity(eventId = "e1", remindBeforeMinutes = 30))
            )
        }
        waitFor { viewModel.events.value.any { it.startHour == 14 && it.reminderTimeOffsetMins == 30 } }
        rule.onNodeWithTag("btn_save_event_bottom").performScrollTo().performClick()
        waitFor { event()!!.title == "Họp nhóm" }

        val saved = event()!!
        assertEquals(listOf("2027-01-06", "14:00", "15:00"), listOf(saved.startDate, saved.startTime, saved.endTime))
        assertTrue(saved.hasReminder)
        waitFor { runBlocking { repository.getRemindersForEvent("e1").map { it.remindBeforeMinutes } == listOf(30) } }
    }

    @Test
    fun eventDeletedElsewhereWhileEditing_isNotAddedAgain() {
        val viewModel = open("e1")
        runBlocking { repository.deleteEventById("e1") }
        waitFor { viewModel.events.value.none { it.id == "e1" } }
        rule.onNodeWithTag("btn_save_event_bottom").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(runBlocking { repository.getAllEventsList() }.isEmpty())
    }
}
