package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Chọn toạ độ để lấy dự báo thời tiết: vị trí thật của máy (LocationManager của Android, không cần
 * Google Play Services nên chạy được trên ROM Xiaomi nội địa) -> vị trí lấy được lần trước -> Đà Nẵng.
 */
object WeatherLocationResolver {
    /** Dùng khi chưa từng lấy được vị trí (chưa cấp quyền hoặc tắt định vị). */
    val DEFAULT_COORDINATES: Pair<Double, Double> = 16.0544 to 108.2022 // Đà Nẵng

    private const val PREFS_NAME = "app_weather_prefs"
    private const val KEY_LAST_LAT = "last_location_lat"
    private const val KEY_LAST_LON = "last_location_lon"
    private const val KEY_FORECAST_LOCATED = "forecast_located"
    private const val FRESH_LOCATION_MAX_AGE_MS = 30 * 60 * 1000L
    private const val CURRENT_FIX_TIMEOUT_MS = 10_000L

    suspend fun resolve(context: Context): Pair<Double, Double> = locate(context) ?: lastOrDefault(context)

    /** Vị trí máy lúc này, đã lưu lại; null khi không lấy được. */
    suspend fun locate(context: Context): Pair<Double, Double>? {
        val appContext = context.applicationContext
        val location = if (WeatherHelper.hasLocationPermission(appContext)) {
            try { findDeviceLocation(appContext) } catch (_: Exception) { null }
        } else null

        if (location != null) {
            val coords = location.latitude to location.longitude
            saveLastCoordinates(appContext, coords)
            return coords
        }
        return null
    }

    /** Không hỏi vị trí máy: vị trí lấy được lần trước, chưa có thì Đà Nẵng. */
    fun lastOrDefault(context: Context): Pair<Double, Double> = loadLastCoordinates(context) ?: DEFAULT_COORDINATES

    /** Ghi khi lấy xong dự báo: vị trí đã lưu có thể mới hơn dự báo, nếu lần lấy sau đó lỗi mạng. */
    fun saveForecastPlace(context: Context, place: Pair<Double, Double>) = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putBoolean(KEY_FORECAST_LOCATED, place != DEFAULT_COORDINATES).apply()

    /** false: dự báo đang lưu là của nơi mặc định (Đà Nẵng), không phải nơi của máy. */
    fun isForecastLocated(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_FORECAST_LOCATED, false)

    /** Vị trí đã biết còn mới (< 30 phút) thì dùng luôn; không thì hỏi vị trí hiện tại, mạng trước rồi GPS. */
    @SuppressLint("MissingPermission")
    private suspend fun findDeviceLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val enabledProviders = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }

        val newestKnown = (enabledProviders + LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.elapsedRealtimeNanos }
        if (newestKnown != null && ageMs(newestKnown) <= FRESH_LOCATION_MAX_AGE_MS) return newestKnown

        for (provider in enabledProviders) {
            val fix = withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MS) { currentLocation(context, manager, provider) }
            if (fix != null) return fix
        }
        return newestKnown
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(context: Context, manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(
                manager, provider, signal, ContextCompat.getMainExecutor(context)
            ) { location -> if (cont.isActive) cont.resume(location) }
        }

    private fun ageMs(location: Location): Long =
        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000

    private fun saveLastCoordinates(context: Context, coords: Pair<Double, Double>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_LAT, coords.first.toString())
            .putString(KEY_LAST_LON, coords.second.toString())
            .apply()
    }

    private fun loadLastCoordinates(context: Context): Pair<Double, Double>? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lat = prefs.getString(KEY_LAST_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = prefs.getString(KEY_LAST_LON, null)?.toDoubleOrNull() ?: return null
        return lat to lon
    }
}
