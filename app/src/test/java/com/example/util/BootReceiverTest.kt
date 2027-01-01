package com.example.util

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.MyApplication
import com.example.data.DefaultBoards
import com.example.data.entities.EventEntity
import com.example.data.entities.ReminderEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MyApplication::class)
class BootReceiverTest {

    private val app get() = ApplicationProvider.getApplicationContext<MyApplication>()

    @Test
    fun manifestRegistersBootReceiverForAllRestartActions() {
        val pm = app.packageManager
        val info = pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(info.requestedPermissions!!.contains("android.permission.RECEIVE_BOOT_COMPLETED"))

        for (action in BootReceiver.HANDLED_ACTIONS) {
            val receivers = pm.queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0)
            assertTrue(
                "Chưa đăng ký BootReceiver cho $action",
                receivers.any { it.activityInfo.name == BootReceiver::class.java.name }
            )
        }
    }

    /** Mô phỏng: máy khởi động lại làm mất chuông, receiver phải đặt lại từ dữ liệu trong Room. */
    @Test
    fun bootCompleted_rearmsReminderOfFutureEvent() = runBlocking {
        val repository = app.repository
        // MyApplication.onCreate tự đặt chuông ở nền; chờ nó xong để không lẫn với kết quả của receiver
        Thread.sleep(2000)
        val date = LocalDate.now().plusDays(1).toString()
        val eventId = repository.insertEvent(
            EventEntity(
                title = "Họp quan trọng", boardId = DefaultBoards.BOARD_WORK_ID,
                startDate = date, startTime = "09:00", hasReminder = true
            ),
            listOf(ReminderEntity(eventId = "", remindBeforeMinutes = 15))
        )

        // Chuông do thao tác thêm/mở app đặt; xóa đi để giống trạng thái sau khi máy khởi động lại
        NotificationHelper.cancelEventReminder(app, eventId)
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadow = shadowOf(alarmManager)
        // Bỏ qua báo thức đồng bộ 15 phút, chỉ xét chuông của sự kiện
        fun reminderAlarm() = shadow.scheduledAlarms.firstOrNull {
            shadowOf(it.operation).savedIntent.component?.className == NotificationReceiver::class.java.name
        }
        assertNull("Chuông phải đã bị xóa", reminderAlarm())

        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        val armed = waitFor { reminderAlarm() }
        assertNotNull("Sau BOOT_COMPLETED chuông phải được đặt lại", armed)
        assertTrue(armed!!.triggerAtMs > System.currentTimeMillis())
    }

    private fun <T> waitFor(timeoutMs: Long = 5000, block: () -> T?): T? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            block()?.let { return it }
            Thread.sleep(50)
        }
        return null
    }
}
