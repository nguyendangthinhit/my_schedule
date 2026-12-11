package com.example.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.LocationManager
import android.provider.Settings
import androidx.core.content.ContextCompat

object WeatherHelper {
    private const val PREFS_NAME = "app_weather_prefs"
    private const val KEY_WEATHER_ENABLED = "weather_enabled"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Trạng thái bật/tắt hiển thị thời tiết (mặc định là true).
     */
    fun isWeatherEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_WEATHER_ENABLED, true)
    }

    fun setWeatherEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_WEATHER_ENABLED, enabled).apply()
        com.example.widget.WidgetUpdateHelper.updateAllWidgets(context)
    }

    /**
     * Kiểm tra quyền vị trí (Fine hoặc Coarse) đã được cấp hay chưa.
     */
    fun hasLocationPermission(context: Context): Boolean {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return fineGranted || coarseGranted
    }

    /**
     * Kiểm tra xem thiết bị đã bật định vị (GPS / Network Location) trong phần Cài đặt hệ thống hay chưa.
     */
    fun isLocationServiceEnabled(context: Context): Boolean {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        val isGpsEnabled = try {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        } catch (_: Exception) {
            false
        }
        val isNetworkEnabled = try {
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            false
        }
        return isGpsEnabled || isNetworkEnabled
    }

    /**
     * Mở màn hình cài đặt bật định vị trên thiết bị.
     */
    fun openLocationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val appSettingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(appSettingsIntent)
        }
    }
}
