package com.example.util

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeatherLocationResolverTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private fun freshLocation(lat: Double, lon: Double) = Location(LocationManager.NETWORK_PROVIDER).apply {
        latitude = lat
        longitude = lon
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    @Test
    fun noPermissionAndNoHistory_fallsBackToDaNang() = runBlocking {
        assertEquals(WeatherLocationResolver.DEFAULT_COORDINATES, WeatherLocationResolver.resolve(app))
    }

    @Test
    fun deviceLocation_isUsedAndRememberedAfterPermissionRevoked() = runBlocking {
        val danang = 16.07 to 108.22
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadowOf(locationManager).setLastKnownLocation(
            LocationManager.NETWORK_PROVIDER, freshLocation(danang.first, danang.second)
        )

        assertEquals(danang, WeatherLocationResolver.resolve(app))

        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertEquals(danang, WeatherLocationResolver.resolve(app))
    }
}
