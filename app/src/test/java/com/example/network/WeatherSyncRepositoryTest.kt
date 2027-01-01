package com.example.network

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.EventRepository
import com.example.models.DayWeather
import com.example.util.WeatherHelper
import com.example.util.WeatherLocationResolver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Không bao giờ tự dựng dự báo: lỗi thì giữ bản cũ, thiếu số thì để trống. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeatherSyncRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var events: EventRepository
    private lateinit var weather: WeatherSyncRepository
    private var clock = 1_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        server = MockWebServer().also { it.start() }
        events = EventRepository(db.scheduleDao())
        weather = WeatherSyncRepository(events, WeatherApiService.create(server.url("/").toString()), now = { clock })
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun answer(body: String, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    private fun sync() = runBlocking { weather.sync7DaysWeather(16.05, 108.2) }
    private fun saved(): List<DayWeather> = runBlocking { events.weather.first() }

    private fun inBackground() = runBlocking {
        WeatherRefresh.inBackgroundIfStale(ApplicationProvider.getApplicationContext(), events, weather)
    }

    @Test
    fun background_fetchesOnlyWhenOldAndEnabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        clock = System.currentTimeMillis() - WeatherRefresh.MAX_AGE_MS - 60_000
        answer(twoDays)
        inBackground() // chưa có dự báo nào
        assertEquals(1, server.requestCount)
        assertTrue("theo vị trí đã lưu, chưa có thì Đà Nẵng", server.takeRequest().path!!.contains("latitude=16.0544"))

        WeatherHelper.setWeatherEnabled(context, false)
        inBackground()
        assertEquals("đang tắt thời tiết thì không gọi", 1, server.requestCount)
        WeatherHelper.setWeatherEnabled(context, true)

        clock = System.currentTimeMillis()
        answer(twoDays)
        inBackground() // bản cũ hơn một giờ
        assertEquals(2, server.requestCount)
        inBackground() // vừa lấy xong
        assertEquals(2, server.requestCount)
    }

    @Test
    fun forecastPlace_changesOnlyWhenTheForecastDoes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        fun atDevice() = runBlocking { WeatherRefresh.atDeviceLocation(app, events, weather) }
        answer(twoDays)
        assertEquals("chưa biết vị trí: sớm thử lại", WeatherRefresh.RETRY_LOCATION_MS, atDevice())
        assertFalse(WeatherLocationResolver.isForecastLocated(app))

        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val manager = shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
        manager.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        manager.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 21.03; longitude = 105.85
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
        answer("", 500)
        assertEquals(0L, atDevice())
        assertFalse("dự báo đang lưu vẫn là của Đà Nẵng", WeatherLocationResolver.isForecastLocated(app))
        answer(twoDays)
        assertEquals(WeatherRefresh.MAX_AGE_MS, atDevice())
        assertTrue(WeatherLocationResolver.isForecastLocated(app))
    }

    private val twoDays = """{
        "daily": {"time": ["2026-12-30", "2026-12-31"], "weathercode": [3, null], "temperature_2m_max": [26.6, 25.0],
                  "temperature_2m_min": [21.2, null], "precipitation_probability_max": [20, null]},
        "hourly": {"time": ["2026-12-30T09:00", "2026-12-30T10:00"], "temperature_2m": [23.4, null], "weathercode": [61, 3],
                   "precipitation_probability": [35, 20], "precipitation": [0.4, null], "cloud_cover": [88, 90]}}"""

    @Test
    fun savesOnlyTheDaysAndNumbersReceived() {
        answer(twoDays)
        assertTrue(sync())
        val query = server.takeRequest().requestUrl!!
        assertTrue(query.queryParameter("hourly")!!.split(",").containsAll(listOf("precipitation_probability", "precipitation", "cloud_cover")))
        assertTrue(query.queryParameter("daily")!!.contains("precipitation_probability_max"))

        val (first, second) = saved()
        assertEquals("27°/21°C", first.temperatureText)
        assertEquals(20, first.rainChance(LocalDate.of(2026, 12, 29).atStartOfDay()))
        val morning = first.parts(LocalDate.of(2026, 12, 29).atStartOfDay()).single()
        assertEquals(35, morning.rainChance)
        assertEquals(61, morning.code)
        assertEquals(23, morning.tempMax)
        assertNull("thiếu nhiệt độ thấp nhất thì không tự điền", second.temperatureText)
        assertEquals("Không rõ", second.description)
    }

    @Test
    fun failures_keepTheSavedForecastAndItsTime() {
        answer(twoDays)
        sync()
        val before = saved()
        clock = 9_000L
        answer("", code = 500)
        assertFalse(sync())
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertFalse(sync())
        answer("""{"daily": {"time": []}}""")
        assertFalse(sync())
        answer("not json")
        assertFalse(sync())
        assertEquals(before, saved())
        assertEquals(1_000L, before.first().updatedAt)
    }

    @Test
    fun firstRunOffline_savesNothing() {
        answer("", code = 503)
        assertFalse(sync())
        assertTrue(saved().isEmpty())
    }

    @Test
    fun newForecast_replacesTheOldOne() {
        answer(twoDays)
        sync()
        answer("""{"daily": {"time": ["2026-12-31"], "weathercode": [0], "temperature_2m_max": [30], "temperature_2m_min": [22]}}""")
        assertTrue(sync())
        assertEquals(listOf(LocalDate.of(2026, 12, 31)), saved().map { it.date })
    }
}
