package com.example.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.entities.WeatherForecastEntity
import com.example.data.entities.WeatherHourEntity
import com.example.util.DateUtils
import com.example.util.WeatherHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Widget từng hiện "☀️ 32°C • Nắng quang đãng" khi không có dự báo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetWeatherTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun load() = runBlocking { WidgetDataHelper.loadWidgetData(context) }.let { it.weatherFull to it.weatherShort }

    private fun save(day: WeatherForecastEntity?, hours: List<WeatherHourEntity> = emptyList()) = runBlocking {
        AppDatabase.getDatabase(context).scheduleDao().replaceWeather(listOfNotNull(day), hours)
    }

    @Test
    fun shortDate_namesTheWeekday() {
        assertEquals("T6, 01/01", DateUtils.formatWidgetShortDate(LocalDate.of(2027, 1, 1)))
        assertEquals("CN, 03/01", DateUtils.formatWidgetShortDate(LocalDate.of(2027, 1, 3)))
    }

    @Test
    fun showsOnlyWhatIsKnown() {
        val today = LocalDate.now().toString()
        save(null)
        assertEquals("Chưa có dự báo" to "", load())
        save(WeatherForecastEntity(today, 21, 27, 61, 40, 1L))
        assertEquals("🌧️ 24°C • Mưa nhỏ" to "🌧️ 24°C", load())
        save(WeatherForecastEntity(today, null, 27, 61, 40, 1L))
        assertEquals("🌧️ • Mưa nhỏ" to "🌧️", load())
        // Khả năng mưa của phần còn lại hôm nay; mưa của đêm qua và của ngày mai không tính
        val midnight = LocalDate.now().atStartOfDay()
        val hours = (0..25).map { h ->
            WeatherHourEntity(midnight.plusHours(h.toLong()).toString(), 24.0, if (h in 1..24) 40 else 99, 0.0, 50, 61)
        }
        save(WeatherForecastEntity(today, 21, 27, 61, 80, 1L), hours)
        assertEquals("🌧️ 24°C 💧40%" to "🌧️ 24°C 💧40%", load())
        WeatherHelper.setWeatherEnabled(context, false)
        assertEquals("" to "", load())
    }
}
