package com.example.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.entities.WeatherForecastEntity
import com.example.data.entities.WeatherHourEntity
import com.example.models.DayWeather
import com.example.ui.components.DayWeatherSection
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DayWeatherSectionTest {
    @get:Rule val rule = createComposeRule()
    private val day = LocalDate.of(2026, 12, 31)
    private val now = LocalDateTime.of(2026, 12, 30, 20, 0)
    private val updatedAt = now.minusHours(5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val weather = DayWeather.from(
        listOf(WeatherForecastEntity("2026-12-31", 21, 27, 3, 20, updatedAt)),
        (0..23).map { WeatherHourEntity(day.atTime(it, 0).toString(), 22.0, it, 0.0, 80, 3) }
    ).single()

    @Test
    fun showsRainSourceAndTime_andOpensTheFourParts() {
        rule.setContent { DayWeatherSection(day, weather, ready = true, now = now) }
        rule.onNodeWithText("27°/21°C  mưa 20%").assertExists()
        rule.onNodeWithText("Dự báo: Open-Meteo.com · cập nhật 15:00 30/12").assertExists()
        rule.onAllNodesWithTag("weather_part").assertCountEquals(0)
        rule.onNodeWithTag("weather_summary").performClick()
        rule.onAllNodesWithTag("weather_part").assertCountEquals(4)
        rule.onNodeWithText("Nhiều mây, mưa 11%").assertExists()
    }

    @Test
    fun missingForecast_isSaidOnlyForTheForecastDaysAndWhenReady() {
        rule.setContent {
            DayWeatherSection(day, null, ready = true, now = now)
            DayWeatherSection(day, null, ready = false, now = now)
            DayWeatherSection(day.plusDays(6), null, ready = true, now = now)
            DayWeatherSection(day.minusDays(2), null, ready = true, now = now)
        }
        rule.onAllNodesWithTag("weather_missing").assertCountEquals(1)
    }
}
