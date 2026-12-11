package com.example.util

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import java.time.ZoneId
import java.util.TimeZone

/** Toàn app theo giờ Việt Nam (D-24), kể cả khi máy đặt múi giờ khác hoặc vừa đổi múi giờ. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VietnamTimeZoneTest {
    private val originalZone = TimeZone.getDefault()

    @After
    fun tearDown() = TimeZone.setDefault(originalZone)

    @Test
    fun appStart_setsVietnamAsDefaultZone() {
        ApplicationProvider.getApplicationContext<Context>() // MyApplication.onCreate đã chạy
        assertEquals(ZoneId.of("Asia/Ho_Chi_Minh"), ZoneId.systemDefault())
    }

    @Test
    fun timeZoneChangedBroadcast_restoresVietnamZone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris")) // như Android làm khi user đổi múi giờ

        context.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(ZoneId.of("Asia/Ho_Chi_Minh"), ZoneId.systemDefault())
    }
}
