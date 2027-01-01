package com.example.network

import android.content.Context
import android.util.Log
import com.example.data.EventRepository
import com.example.util.WeatherHelper
import com.example.util.WeatherLocationResolver
import com.example.widget.WidgetUpdateHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Lấy dự báo mới rồi vẽ lại widget: khi mở app và khi app đóng. */
object WeatherRefresh {
    const val MAX_AGE_MS = 60 * 60 * 1000L
    /** Có dự báo nhưng chưa biết máy ở đâu (ví dụ chưa bật định vị): sớm thử lại. */
    const val RETRY_LOCATION_MS = 10 * 60 * 1000L
    private const val BACKGROUND_TIMEOUT_MS = 15_000L
    private val lock = Mutex()

    /**
     * App đang mở: theo vị trí hiện tại của máy, không lấy được thì theo vị trí lần trước.
     * Trả về dự báo này dùng được bao lâu (ms) trước khi nên lấy lại; 0 là không lấy được.
     */
    suspend fun atDeviceLocation(
        context: Context, repository: EventRepository, weather: WeatherSyncRepository = WeatherSyncRepository(repository)
    ): Long {
        val located = WeatherLocationResolver.locate(context)
        val fetched = lock.withLock { fetch(context, weather, located ?: WeatherLocationResolver.lastOrDefault(context)) }
        return if (!fetched) 0L else if (located != null) MAX_AGE_MS else RETRY_LOCATION_MS
    }

    /**
     * App đóng: chỉ lấy khi dự báo đã quá một giờ, theo vị trí lấy được lần mở app gần nhất.
     * Không hỏi vị trí ở nền: app không xin quyền đó.
     */
    suspend fun inBackgroundIfStale(
        context: Context, repository: EventRepository, weather: WeatherSyncRepository = WeatherSyncRepository(repository)
    ) {
        if (!WeatherHelper.isWeatherEnabled(context)) return
        try {
            withTimeoutOrNull(BACKGROUND_TIMEOUT_MS) { // không giữ lâu lượt đồng bộ lịch đang chờ
                lock.withLock {
                    val age = System.currentTimeMillis() - (repository.getWeatherUpdatedAt() ?: 0L)
                    // Âm: đồng hồ máy vừa bị chỉnh lùi
                    if (age !in 0..MAX_AGE_MS) fetch(context, weather, WeatherLocationResolver.lastOrDefault(context))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // thời tiết lỗi không được làm hỏng lượt đồng bộ lịch
            Log.w("WeatherSync", "Không cập nhật được dự báo ở nền: ${e.javaClass.simpleName}")
        }
    }

    private suspend fun fetch(context: Context, weather: WeatherSyncRepository, place: Pair<Double, Double>): Boolean =
        weather.sync7DaysWeather(lat = place.first, lon = place.second)
            .also {
                if (!it) return@also
                WeatherLocationResolver.saveForecastPlace(context, place)
                WidgetUpdateHelper.updateAllWidgets(context)
            }
}
