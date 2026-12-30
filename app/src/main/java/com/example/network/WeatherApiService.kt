package com.example.network

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/** Dịch vụ có thể trả null ở từng phần tử khi thiếu số liệu. */
@JsonClass(generateAdapter = true)
data class OpenMeteoDaily(
    @Json(name = "time") val time: List<String> = emptyList(),
    @Json(name = "weathercode") val weathercode: List<Int?> = emptyList(),
    @Json(name = "temperature_2m_max") val tempMax: List<Double?> = emptyList(),
    @Json(name = "temperature_2m_min") val tempMin: List<Double?> = emptyList(),
    @Json(name = "precipitation_probability_max") val rainChance: List<Int?> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OpenMeteoHourly(
    @Json(name = "time") val time: List<String> = emptyList(),
    @Json(name = "temperature_2m") val temperature: List<Double?> = emptyList(),
    @Json(name = "weathercode") val weathercode: List<Int?> = emptyList(),
    @Json(name = "precipitation_probability") val rainChance: List<Int?> = emptyList(),
    @Json(name = "precipitation") val rain: List<Double?> = emptyList(),
    @Json(name = "cloud_cover") val cloudCover: List<Int?> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OpenMeteoResponse(
    @Json(name = "daily") val daily: OpenMeteoDaily? = null,
    @Json(name = "hourly") val hourly: OpenMeteoHourly? = null
)

interface WeatherApiService {
    @GET("v1/forecast")
    suspend fun get7DayForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("daily") daily: String = "weathercode,temperature_2m_max,temperature_2m_min,precipitation_probability_max",
        @Query("hourly") hourly: String = "temperature_2m,weathercode,precipitation_probability,precipitation,cloud_cover",
        @Query("timezone") timezone: String = "Asia/Ho_Chi_Minh", // ngày/giờ dự báo theo giờ VN như cả app (D-24)
        @Query("forecast_days") forecastDays: Int = 7
    ): OpenMeteoResponse

    companion object {
        private const val BASE_URL = "https://api.open-meteo.com/"

        fun create(baseUrl: String = BASE_URL): WeatherApiService {
            // Không log HTTP: địa chỉ có toạ độ của người dùng
            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()

            val moshi = Moshi.Builder()
                .add(KotlinJsonAdapterFactory())
                .build()

            return Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(WeatherApiService::class.java)
        }
    }
}
