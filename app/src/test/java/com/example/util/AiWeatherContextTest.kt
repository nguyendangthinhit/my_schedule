package com.example.util

import com.example.data.entities.WeatherForecastEntity
import com.example.data.entities.WeatherHourEntity
import com.example.models.DayWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** AI trong chat chỉ nói thời tiết theo dự báo app đang có. */
class AiWeatherContextTest {
    private val day = LocalDate.of(2027, 1, 2)
    private val updatedAt = day.atTime(6, 30).atZone(DateUtils.EVENT_ZONE).toInstant().toEpochMilli()
    private val weather = DayWeather.from(
        listOf(-1L, 0L, 1L).map { WeatherForecastEntity(day.plusDays(it).toString(), 21, 27, 61, 70, updatedAt) },
        (1..24).map { WeatherHourEntity(day.atStartOfDay().plusHours(it.toLong()).toString(), 20.0 + it / 10.0, it, 0.1, 50, 3) }
    )

    @Test
    fun neededOnlyWhenTheUserAsksAboutWeather() {
        listOf("mai có mưa không", "3 ngày tới ngày nào nắng", "thoi tiet cuoi tuan", "cuối tuần đi chơi được không", "mai co mua khong",
            "mai có cần mang ô không", "mai có giông không", "mai rét không", "mai bao nhiêu độ", "mai troi the nao", "mai lanh khong", "mai co bao khong")
            .forEach { assertTrue(it, AiWeatherContext.isNeeded(listOf(it))) }
        listOf("tuần này mình học mấy buổi", "mua sách lúc 9h", "tuan nay co bao nhieu viec", "viec nay nang qua", "may gio hop", "giong hom qua", "thêm lịch gym", "")
            .forEach { assertFalse(it, AiWeatherContext.isNeeded(listOf(it))) }
    }

    @Test
    fun listsTheDaysAheadByPart_withoutHoursThatArePast() {
        val text = AiWeatherContext.build(weather, atDevice = true, now = day.atTime(15, 40))
        assertFalse("ngày đã qua", text.contains("01/01/2027"))
        assertTrue(text, text.contains("02/01/2027: 27°/21°C, khả năng mưa 24%"))
        assertTrue(text, text.contains("- Chiều (15h-18h): nhiều mây, khả năng mưa 18%, lượng mưa 0.3 mm, mây 50%, 22-22°C"))
        assertFalse(text, text.contains("Sáng ("))
        assertTrue(text, text.contains("03/01/2027: 27°/21°C, khả năng mưa 70%"))
        assertTrue(text, text.contains("cập nhật 06:30 02/01"))
        assertFalse(text, text.contains("Đà Nẵng"))
        assertFalse(text, text.contains("cũ hơn một ngày"))
        assertTrue(AiWeatherContext.build(weather, true, day.plusDays(1).atTime(8, 0)).contains("cũ hơn một ngày"))
        assertTrue("vị trí mặc định phải nói rõ", AiWeatherContext.build(weather, false, day.atTime(8, 0)).contains("Đà Nẵng (nơi mặc định"))
    }

    @Test
    fun withoutForecast_saysWhyInsteadOfGuessing() {
        val now = day.atTime(8, 0)
        assertTrue(AiWeatherContext.build(null, true, now).contains("đang tắt thời tiết"))
        listOf(emptyList(), weather).forEachIndexed { i, old ->
            val text = AiWeatherContext.build(old, true, now.plusDays(i * 5L)) // dự báo cũ, mọi ngày đã qua
            assertTrue(text, text.contains("chưa tải được") && text.contains("KHÔNG đoán"))
            assertEquals(2, text.trim().lines().size)
        }
    }
}
