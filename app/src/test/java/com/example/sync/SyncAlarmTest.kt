package com.example.sync

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.MyApplication
import com.example.data.DefaultBoards
import com.example.data.entities.EventEntity
import com.example.data.entities.ReminderEntity
import com.example.util.DateUtils
import com.example.util.NotificationHelper
import com.example.util.NotificationReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** App đóng, điện thoại nằm yên: lịch agent thêm vẫn phải về máy và vẫn báo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MyApplication::class)
class SyncAlarmTest {
    private val app get() = ApplicationProvider.getApplicationContext<MyApplication>()
    private val alarms get() = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager)

    private fun syncAlarms() = alarms.scheduledAlarms.filter {
        shadowOf(it.operation).savedIntent.component?.className == SyncAlarmReceiver::class.java.name
    }

    @Test
    fun appStart_armsOneWakeUpThatAlsoRunsInDoze() {
        SyncAlarmReceiver.schedule(app)
        val alarm = syncAlarms().single() // hẹn lại thì thay, không chồng thêm
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertTrue(alarm.isAllowWhileIdle)
        assertTrue(alarm.triggerAtMs - System.currentTimeMillis() in 1..SyncAlarmReceiver.INTERVAL_MS)
        val receivers = app.packageManager.queryBroadcastReceivers(Intent(app, SyncAlarmReceiver::class.java), 0)
        assertNotNull("Chưa khai báo trong manifest", receivers.firstOrNull())
    }

    private fun rings() = shadowOf(app).broadcastIntents.count { it.component?.className == NotificationReceiver::class.java.name }

    @Test
    fun lateArrival_ringsOnce_onlyWhileTheEventIsStillAhead() = runBlocking {
        Thread.sleep(2000) // chờ lượt đặt chuông lúc mở app xong
        suspend fun add(id: String, start: LocalDateTime) = app.repository.insertEvent(
            EventEntity(
                id = id, title = id, boardId = DefaultBoards.BOARD_WORK_ID, startDate = start.toLocalDate().toString(),
                startTime = start.toLocalTime().toString().take(5), hasReminder = true
            ),
            listOf(ReminderEntity(eventId = id, remindBeforeMinutes = 30))
        )
        val now = LocalDateTime.now(DateUtils.EVENT_ZONE)
        add("soon", now.plusMinutes(10))
        add("past", now.minusMinutes(10))

        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, app.repository)
        assertEquals("đặt lại chuông thường không được báo lại", 0, rings())
        NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(app, app.repository, setOf("soon", "past"))
        assertEquals(1, rings())
    }
}
