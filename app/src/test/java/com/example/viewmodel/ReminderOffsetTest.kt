package com.example.viewmodel

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.EventRepository
import com.example.data.entities.BoardEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.ReminderEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Mốc nhắc người dùng đã chọn không được về 15 phút khi bấm hoàn thành hoặc sửa chỗ khác của sự kiện. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderOffsetTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: EventRepository
    private lateinit var viewModel: ScheduleViewModel

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repository = EventRepository(db.scheduleDao())
        repository.insertBoard(BoardEntity(id = "b1", name = "Việc", colorHex = "#3B82F6"))
        repository.insertEvent(
            EventEntity(id = "e1", title = "Thi", boardId = "b1", startDate = "2026-12-30", hasReminder = true),
            listOf(ReminderEntity(id = "r1", eventId = "e1", remindBeforeMinutes = 1440))
        )
        viewModel = ScheduleViewModel(repository)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun shown() = viewModel.events.first { it.isNotEmpty() }.single()

    /** Chờ ViewModel ghi xong (nó ghi trong coroutine riêng). */
    private suspend fun waitForStored(condition: (EventEntity) -> Boolean) = withTimeout(10_000) {
        while (!condition(repository.getEventById("e1")!!)) delay(20)
        delay(200) // phần ghi mốc nhắc và dấu hoàn thành ngay sau dòng sự kiện
    }

    @Test
    fun screenShowsStoredOffset_andEditingTitleKeepsIt() = runBlocking {
        assertEquals(1440, shown().reminderTimeOffsetMins)
        viewModel.updateEvent(shown().copy(title = "Thi cuối kỳ"))
        waitForStored { it.title == "Thi cuối kỳ" }
        assertEquals(listOf(1440), repository.getRemindersForEvent("e1").map { it.remindBeforeMinutes })
    }

    @Test
    fun ticking_changesOnlyCompletion() = runBlocking {
        viewModel.toggleEventCompletion(shown(), ApplicationProvider.getApplicationContext())
        waitForStored { it.isCompleted }
        assertEquals(listOf(1440), repository.getRemindersForEvent("e1").map { it.remindBeforeMinutes })
        val stored = repository.getEventById("e1")!!
        assertNull("sự kiện không ghi giờ không bị gán 00:00", stored.startTime)
        assertNull(stored.endTime)
    }
}
