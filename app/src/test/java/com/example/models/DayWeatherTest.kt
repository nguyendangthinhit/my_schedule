package com.example.models

import com.example.data.entities.WeatherForecastEntity
import com.example.data.entities.WeatherHourEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Tính buổi giống `agent-core/agent_core/weather.py`: mốc 9:00 là của khoảng 8:00-9:00. */
class DayWeatherTest {
    private val day = LocalDate.of(2026, 12, 31)
    private val yesterday = day.minusDays(1).atTime(20, 0)

    /** Mỗi mốc giờ h: mưa h%, h/10 mm, mây 50%, nhiệt độ h độ, mã trời theo [code]. */
    private fun hour(h: Int, code: Int? = 1, date: LocalDate = day) = WeatherHourEntity(
        time = date.atStartOfDay().plusHours(h.toLong()).toString(), temperature = h.toDouble(),
        rainChance = h, rain = h / 10.0, cloudCover = 50, weatherCode = code
    )

    private fun weather(hours: List<WeatherHourEntity>, rainChance: Int? = 90) =
        DayWeather.from(listOf(WeatherForecastEntity("2026-12-31", 20, 27, 3, rainChance, 1L)), hours).single()

    @Test
    fun parts_useTheHoursThatEndInsideThem() {
        val parts = weather((0..24).map { hour(it, code = if (it == 7) 61 else 1) }).parts(yesterday)
        assertEquals(listOf("Sáng", "Trưa", "Chiều", "Tối"), parts.map { it.name })
        val morning = parts.first()
        assertEquals(11, morning.rainChance)                 // các mốc 7..11
        assertEquals(0.7 + 0.8 + 0.9 + 1.0 + 1.1, morning.rainMm!!, 1e-9)
        assertEquals(7 to 11, morning.tempMin to morning.tempMax)
        assertEquals("mã xấu nhất", 61, morning.code)
        assertEquals("mốc 11:00 không tính vào buổi trưa", 12, parts[1].tempMin)
        assertEquals(23, parts.last().rainChance)
        assertEquals(50, morning.cloudCover)
        assertEquals("26,5 làm tròn như Python", 26, 26.5.roundLikeAgent())
    }

    @Test
    fun today_onlyCountsTheHoursLeft() {
        val weather = weather((0..24).map { hour(it) })
        val parts = weather.parts(day.atTime(15, 40))
        assertEquals(listOf("Chiều" to 15, "Tối" to 18), parts.map { it.name to it.startHour })
        assertEquals(16, parts.first().tempMin)
        assertEquals("cả ngày là 90%, phần còn lại tới mốc 24:00", 24, weather.rainChance(day.atTime(15, 40)))
        assertEquals(24, weather.rainChance(day.atTime(23, 30)))
        assertTrue(weather.parts(day.atTime(23, 0)).isEmpty())
        assertTrue(weather.parts(day.plusDays(1).atTime(1, 0)).isEmpty())
    }

    @Test
    fun otherDays_useTheDailyChance_andMidnightBelongsToTheDayBefore() {
        val weather = weather(listOf(hour(0), hour(24)))
        assertEquals(90, weather.rainChance(yesterday))
        assertEquals("mốc 00:00 đầu ngày là của hôm trước", 24, weather.rainChance(day.atTime(0, 0)))
    }

    @Test
    fun missingNumbers_stayEmpty() {
        val empty = DayWeather.from(listOf(WeatherForecastEntity("2026-12-31", null, 27, null, null, 1L)), emptyList()).single()
        assertNull(empty.temperatureText)
        assertNull(empty.tempAvg)
        assertEquals("", empty.emoji)
        assertNull(empty.rainChance(yesterday))
        assertTrue(empty.parts(yesterday).isEmpty())
        val noNumbers = (7..11).map { hour(it).copy(temperature = null, rainChance = null, rain = null, cloudCover = null, weatherCode = null) }
        assertTrue(weather(noNumbers).parts(yesterday).isEmpty())
        val onlyRain = weather(listOf(hour(8).copy(temperature = null, cloudCover = null, weatherCode = null))).parts(yesterday).single()
        assertEquals(8, onlyRain.rainChance)
        assertNull(onlyRain.tempMin)
        assertNull(onlyRain.code)
    }
}
