package com.example.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Dự báo từng ngày, lấy từ Open-Meteo. Chỉ là cache trên máy, không đồng bộ.
 * Cột null nghĩa là dịch vụ không trả số đó: để trống, không tự điền.
 */
@Entity(tableName = "weather_forecasts")
data class WeatherForecastEntity(
    @PrimaryKey val date: String,   // "yyyy-MM-dd"
    val tempMin: Int?,              // °C
    val tempMax: Int?,              // °C
    val weatherCode: Int?,          // mã trời WMO
    val rainChance: Int?,           // khả năng mưa cao nhất trong ngày, %
    val updatedAt: Long
)

/** Dự báo từng giờ, để tính theo buổi. Lượng mưa ở mốc 09:00 là mưa từ 08:00 đến 09:00. */
@Entity(tableName = "weather_hours")
data class WeatherHourEntity(
    @PrimaryKey val time: String,   // "yyyy-MM-ddTHH:mm", giờ Việt Nam
    val temperature: Double?,       // °C
    val rainChance: Int?,           // %
    val rain: Double?,              // mm
    val cloudCover: Int?,           // %
    val weatherCode: Int?
)
