package com.example.models

import com.example.data.entities.WeatherForecastEntity
import com.example.data.entities.WeatherHourEntity
import java.time.LocalDate
import java.time.LocalDateTime

/** Làm tròn như `round` của Python (26,5 thành 26), để app và agent chính ra cùng một số. */
internal fun Double.roundLikeAgent(): Int = Math.rint(this).toInt()

/** Một buổi trong ngày. Trường null là dịch vụ không có số liệu. */
data class WeatherPart(
    val name: String,
    val startHour: Int,
    val endHour: Int,
    val code: Int?,
    val rainChance: Int?,
    val rainMm: Double?,
    val cloudCover: Int?,
    val tempMin: Int?,
    val tempMax: Int?
)

data class WeatherHour(
    val time: LocalDateTime,
    val temperature: Double?,
    val rainChance: Int?,
    val rainMm: Double?,
    val cloudCover: Int?,
    val code: Int?
)

/**
 * Dự báo của một ngày. Các buổi được tính lúc hiện (không lưu sẵn), để hôm nay luôn bỏ các giờ đã qua, kể cả khi
 * dự báo lấy từ nhiều giờ trước. Cách tính giống `agent-core/agent_core/weather.py` để app và agent chính nói giống nhau.
 */
data class DayWeather(
    val date: LocalDate,
    val tempMin: Int?,
    val tempMax: Int?,
    val code: Int?,
    private val dayRainChance: Int?,
    val updatedAt: Long,
    private val hours: List<WeatherHour> = emptyList()
) {
    val emoji: String get() = WeatherSky.emoji(code)
    val description: String get() = WeatherSky.describe(code)
    val tempAvg: Int? get() = if (tempMin == null || tempMax == null) null else ((tempMin + tempMax) / 2.0).roundLikeAgent()

    /** "31°/26°C", null khi thiếu một trong hai số. */
    val temperatureText: String? get() = if (tempMin == null || tempMax == null) null else "$tempMax°/$tempMin°C"

    /** Khả năng mưa cao nhất của ngày; hôm nay chỉ tính phần còn lại. */
    fun rainChance(now: LocalDateTime): Int? =
        if (date != now.toLocalDate()) dayRainChance
        else marks(now.hour, 24).mapNotNull { it.rainChance }.maxOrNull()

    /** Các buổi còn lại của ngày, bỏ buổi đã qua và buổi không có số liệu. */
    fun parts(now: LocalDateTime): List<WeatherPart> = PARTS.mapNotNull { (name, from, end) ->
        val start = if (date == now.toLocalDate()) maxOf(from, now.hour) else from
        if (start >= end || date.isBefore(now.toLocalDate())) return@mapNotNull null
        val marks = marks(start, end)
        val temperatures = marks.mapNotNull { it.temperature }
        WeatherPart(
            name = name, startHour = start, endHour = end,
            code = marks.mapNotNull { it.code }.maxOrNull(), // mã lớn hơn là trời xấu hơn
            rainChance = marks.mapNotNull { it.rainChance }.maxOrNull(),
            rainMm = marks.mapNotNull { it.rainMm }.takeIf { it.isNotEmpty() }?.sum(),
            cloudCover = marks.mapNotNull { it.cloudCover }.takeIf { it.isNotEmpty() }?.average()?.roundLikeAgent(),
            tempMin = temperatures.minOrNull()?.roundLikeAgent(),
            tempMax = temperatures.maxOrNull()?.roundLikeAgent()
        ).takeIf { it.code != null || it.rainChance != null || it.rainMm != null || it.tempMin != null || it.cloudCover != null }
    }

    /** Mốc 9:00 là của khoảng 8:00-9:00, nên khoảng [start, end) lấy các mốc từ start+1 đến end. */
    private fun marks(start: Int, end: Int): List<WeatherHour> {
        val midnight = date.atStartOfDay()
        return hours.filter { it.time > midnight.plusHours(start.toLong()) && it.time <= midnight.plusHours(end.toLong()) }
    }

    companion object {
        private val PARTS = listOf(Triple("Sáng", 6, 11), Triple("Trưa", 11, 14), Triple("Chiều", 14, 18), Triple("Tối", 18, 23))

        /** Ghép dòng ngày với các dòng giờ; dòng có ngày giờ không đọc được bị bỏ qua. */
        fun from(days: List<WeatherForecastEntity>, hours: List<WeatherHourEntity>): List<DayWeather> {
            val readHours = hours.mapNotNull { h ->
                runCatching { LocalDateTime.parse(h.time) }.getOrNull()
                    ?.let { WeatherHour(it, h.temperature, h.rainChance, h.rain, h.cloudCover, h.weatherCode) }
            }
            // Mốc 00:00 là giờ cuối của ngày hôm trước
            val byDate = readHours.groupBy { it.time.minusHours(1).toLocalDate() }
            return days.mapNotNull { d ->
                val date = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: return@mapNotNull null
                DayWeather(date, d.tempMin, d.tempMax, d.weatherCode, d.rainChance, d.updatedAt, byDate[date].orEmpty())
            }
        }
    }
}

/** Mã trời WMO sang biểu tượng và chữ (cùng câu chữ với agent chính). */
object WeatherSky {
    fun emoji(code: Int?): String = when (code) {
        0 -> "☀️"
        1 -> "🌤️"
        2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57 -> "🌦️"
        61, 63, 65, 80, 81, 82 -> "🌧️"
        66, 67, 71, 73, 75, 77, 85, 86 -> "🌨️"
        95, 96, 99 -> "⛈️"
        else -> ""
    }

    fun describe(code: Int?): String = when (code) {
        0 -> "Trời quang"
        1 -> "Ít mây"
        2 -> "Mây rải rác"
        3 -> "Nhiều mây"
        45, 48 -> "Sương mù"
        51, 53 -> "Mưa phùn"
        55 -> "Mưa phùn dày"
        56, 57 -> "Mưa phùn lạnh giá"
        61 -> "Mưa nhỏ"
        63 -> "Mưa vừa"
        65 -> "Mưa to"
        66, 67 -> "Mưa lạnh giá"
        71 -> "Tuyết nhẹ"
        73 -> "Tuyết"
        75 -> "Tuyết dày"
        77 -> "Tuyết hạt"
        80 -> "Mưa rào nhẹ"
        81 -> "Mưa rào"
        82 -> "Mưa rào to"
        85 -> "Mưa tuyết"
        86 -> "Mưa tuyết dày"
        95 -> "Dông"
        96, 99 -> "Dông kèm mưa đá"
        else -> "Không rõ"
    }
}
