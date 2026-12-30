package com.example.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.entities.WeatherForecastEntity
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

    private fun save(day: WeatherForecastEntity?) = runBlocking {
        AppDatabase.getDatabase(context).scheduleDao().replaceWeather(listOfNotNull(day), emptyList())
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
        WeatherHelper.setWeatherEnabled(context, false)
        assertEquals("" to "", load())
    }
}
