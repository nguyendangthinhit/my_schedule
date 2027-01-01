package com.example.util

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.MyApplication
import com.example.data.AppDatabase
import com.example.data.DefaultBoards
import com.example.data.EventRepository
import com.example.data.dao.ScheduleDao
import com.example.data.entities.BoardEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.ReminderEntity
import com.example.viewmodel.ScheduleViewModel
import com.example.widget.ScheduleWidgetActionReceiver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.coroutines.CoroutineContext

/** Việc đã xong, đã xoá hoặc đã tắt nhắc thì chuông đã đặt phải bị huỷ, dù thay đổi đến từ app, widget hay đồng bộ. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MyApplication::class)
class ReminderCancelTest {
    private val app get() = ApplicationProvider.getApplicationContext<MyApplication>()
    private val tomorrow = LocalDate.now().plusDays(1).toString()
    private lateinit var db: AppDatabase
    private lateinit var repository: EventRepository

    private val event = EventEntity(
        id = "alarm-test", title = "Họp", boardId = "b1", startDate = tomorrow, startTime = "09:00", hasReminder = true
    )

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        repository = EventRepository(db.scheduleDao())
        repository.insertBoard(BoardEntity(id = "b1", name = "Việc", colorHex = "#3B82F6"))
        repository.insertEvent(event, listOf(ReminderEntity(eventId = event.id, remindBeforeMinutes = 15)))
        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository)
        assertTrue("Chuông phải được đặt trước", isArmed(event.id))
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun isArmed(eventId: String): Boolean {
        val alarms = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).scheduledAlarms
        return alarms.any { alarm ->
            alarm.operation?.let { shadowOf(it).savedIntent.getStringExtra("EXTRA_EVENT_ID") } == eventId
        }
    }

    private suspend fun waitUntil(condition: suspend () -> Boolean) =
        withTimeoutOrNull(5_000) { while (!condition()) delay(20); true } ?: false

    @Test
    fun reschedule_cancelsAlarmOfEventCompletedElsewhere() = runBlocking {
        repository.setEventCompletion(event.id, tomorrow, true) // ví dụ: agent đánh dấu xong, app kéo về
        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository)
        assertFalse(isArmed(event.id))
    }

    @Test
    fun reschedule_cancelsAlarmWhenReminderIsTurnedOff() = runBlocking {
        repository.updateEvent(repository.getEventById(event.id)!!.copy(hasReminder = false), emptyList())
        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository)
        assertFalse(isArmed(event.id))
    }

    @Test
    fun reschedule_cancelsOldAlarmWhenEventMovesToThePast() = runBlocking {
        val yesterday = LocalDate.now().minusDays(1).toString()
        repository.updateEvent(repository.getEventById(event.id)!!.copy(startDate = yesterday), listOf(ReminderEntity(eventId = event.id, remindBeforeMinutes = 15)))
        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository)
        assertFalse(isArmed(event.id))
    }

    /** Đồng bộ có thể chỉ kéo về dòng danh mục đã xoá, chưa kéo các sự kiện của nó. */
    @Test
    fun reschedule_cancelsAlarmWhenOnlyTheBoardIsDeleted() = runBlocking {
        val dao = db.scheduleDao()
        dao.updateBoard(dao.getBoardById("b1")!!.copy(deletedAt = 1L))
        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository)
        assertFalse(isArmed(event.id))
    }

    /** Lượt đầu đã đọc danh sách thì việc được tick và lượt hai chạy: lượt đầu không được đặt lại chuông vừa huỷ. */
    @Test
    fun overlappingReschedules_doNotRearmCompletedEvent() = runBlocking {
        val listRead = CompletableDeferred<Unit>()
        val realDao = db.scheduleDao()
        val slowRepository = EventRepository(object : ScheduleDao by realDao {
            override suspend fun getAllActiveEventsWithReminders(): List<EventEntity> {
                val snapshot = realDao.getAllActiveEventsWithReminders()
                listRead.complete(Unit)
                delay(500)
                return snapshot
            }
        })
        val first = launch(Dispatchers.IO) { NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, slowRepository) }
        listRead.await()
        repository.setEventCompletion(event.id, tomorrow, true)
        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository)
        first.join()
        assertFalse(isArmed(event.id))
    }

    /** Lượt gọi từ màn hình mà luồng giao diện không chạy tiếp được thì các lượt sau vẫn phải đặt được chuông. */
    @Test
    fun passStartedOnAStuckMainThread_doesNotBlockTheNextOnes() = runBlocking {
        val stuck = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = Unit
        }
        val screen = CoroutineScope(stuck)
        screen.launch(start = CoroutineStart.UNDISPATCHED) { NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository) }
        assertNotNull(withTimeoutOrNull(5_000) { NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, repository) })
        screen.cancel()
    }

    @Test
    fun tickAndUntickInApp_cancelsThenRearms() = runBlocking {
        val viewModel = ScheduleViewModel(repository)
        viewModel.toggleEventCompletion(viewModel.events.first { it.isNotEmpty() }.single(), app)
        assertTrue("Tick phải huỷ chuông", waitUntil { !isArmed(event.id) })
        viewModel.toggleEventCompletion(viewModel.events.first { it.single().isCompleted }.single(), app)
        assertTrue("Bỏ tick phải đặt lại chuông", waitUntil { isArmed(event.id) })
    }

    @Test
    fun deleteInApp_cancelsAlarm() = runBlocking {
        val viewModel = ScheduleViewModel(repository)
        viewModel.events.first { it.isNotEmpty() }
        viewModel.deleteEvent(event.id, app)
        assertTrue(waitUntil { !isArmed(event.id) })
    }

    @Test
    fun tickFromWidget_cancelsAlarm() = runBlocking {
        val today = LocalDate.now().toString()
        val id = app.repository.insertEvent(
            EventEntity(title = "Việc tối", boardId = DefaultBoards.BOARD_WORK_ID, startDate = today, startTime = "09:00", hasReminder = true),
            emptyList()
        )
        // Đặt chuông trực tiếp ở ngày mai để test không phụ thuộc giờ chạy
        NotificationHelper.scheduleEventReminder(app, id, "Việc tối", "", LocalDate.now().plusDays(1).atTime(9, 0), 15)
        assertTrue(isArmed(id))

        ScheduleWidgetActionReceiver().onReceive(
            app,
            Intent(ScheduleWidgetActionReceiver.ACTION_TOGGLE_TASK).putExtra(ScheduleWidgetActionReceiver.EXTRA_EVENT_ID, id)
        )

        assertTrue(waitUntil { !isArmed(id) })
        assertTrue(app.repository.getEventById(id)!!.isCompleted)
    }
}
