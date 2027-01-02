package com.example.util

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDateTime
import java.util.TimeZone

/** D-24: giờ sự kiện là giờ Việt Nam; máy đặt múi giờ khác vẫn kêu đúng thời điểm thật. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventZoneAlarmTest {
    private val originalZone = TimeZone.getDefault()

    @After
    fun tearDown() = TimeZone.setDefault(originalZone)

    @Test
    fun phoneInParis_alarmStillFollowsVietnamTime() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        NotificationHelper.scheduleEventReminder(
            context, eventId = "zone-test", title = "Họp", note = "",
            startTime = LocalDateTime.of(2030, 1, 10, 14, 0), offsetMinutes = 15
        )

        // 13:45 giờ Việt Nam (UTC+7) = 06:45 UTC, không phải 13:45 giờ Paris
        // Lúc khởi động app cũng đặt chuông ở luồng nền, nên phải tìm đúng chuông của sự kiện này
        val alarm = shadowOf(alarmManager).scheduledAlarms.toList().single {
            it.operation?.let { op -> shadowOf(op).savedIntent.getStringExtra("EXTRA_EVENT_ID") } == "zone-test"
        }
        assertEquals(Instant.parse("2030-01-10T06:45:00Z").toEpochMilli(), alarm.triggerAtMs)
    }
}
