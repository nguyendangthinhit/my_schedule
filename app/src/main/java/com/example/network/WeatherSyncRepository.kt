package com.example.network

import android.util.Log
import com.example.data.EventRepository
import com.example.data.entities.WeatherForecastEntity
import com.example.data.entities.WeatherHourEntity
import com.example.models.roundLikeAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

class WeatherSyncRepository(
    private val repository: EventRepository,
    private val apiService: WeatherApiService = WeatherApiService.create(),
    private val now: () -> Long = System::currentTimeMillis
) {

    /**
     * Lấy dự báo 7 ngày kể từ hôm nay và thay bản đang lưu. Lỗi mạng hoặc trả lời không có ngày nào thì không ghi gì:
     * dự báo cũ được giữ nguyên cùng giờ cập nhật của nó. Trả về true nếu đã có dự báo mới.
     */
    suspend fun sync7DaysWeather(lat: Double, lon: Double): Boolean = withContext(Dispatchers.IO) {
        try {
            val response = apiService.get7DayForecast(latitude = lat, longitude = lon)
            val days = days(response.daily, now())
            if (days.isEmpty()) return@withContext false
            repository.replaceWeather(days, hours(response.hourly))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("WeatherSync", "Không lấy được dự báo: ${e.javaClass.simpleName}") // không ghi toạ độ
            false
        }
    }

    private fun days(daily: OpenMeteoDaily?, updatedAt: Long): List<WeatherForecastEntity> =
        daily?.time.orEmpty().mapIndexedNotNull { i, day ->
            runCatching { LocalDate.parse(day) }.getOrNull() ?: return@mapIndexedNotNull null
            WeatherForecastEntity(
                date = day,
                tempMin = daily?.tempMin?.getOrNull(i)?.roundLikeAgent(),
                tempMax = daily?.tempMax?.getOrNull(i)?.roundLikeAgent(),
                weatherCode = daily?.weathercode?.getOrNull(i),
                rainChance = daily?.rainChance?.getOrNull(i),
                updatedAt = updatedAt
            )
        }.filter { it.tempMin != null || it.tempMax != null || it.weatherCode != null || it.rainChance != null }

    private fun hours(hourly: OpenMeteoHourly?): List<WeatherHourEntity> =
        hourly?.time.orEmpty().mapIndexedNotNull { i, time ->
            runCatching { LocalDateTime.parse(time) }.getOrNull() ?: return@mapIndexedNotNull null
            WeatherHourEntity(
                time = time,
                temperature = hourly?.temperature?.getOrNull(i),
                rainChance = hourly?.rainChance?.getOrNull(i),
                rain = hourly?.rain?.getOrNull(i),
                cloudCover = hourly?.cloudCover?.getOrNull(i),
                weatherCode = hourly?.weathercode?.getOrNull(i)
            )
        }
}
