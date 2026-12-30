package com.example.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.entities.WeatherForecastEntity
import com.example.data.entities.WeatherHourEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Migration 9 -> 10: lịch và nơi ở còn nguyên, dự báo cũ (có thể là bịa) bị xoá. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration9To10Test {
    private val dbName = "migration-9-10-test.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    private fun createV9DatabaseWithData() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(9) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val schema = JSONObject(File("schemas/com.example.data.AppDatabase/9.json").readText())
                    val entities = schema.getJSONObject("database").getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = entity.optJSONArray("indices") ?: continue
                        for (j in 0 until indices.length()) {
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                        }
                    }
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        val db = FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
        db.execSQL("INSERT INTO boards (id, name, color_hex, is_visible, sort_order, updated_at, deleted_at, dirty) VALUES ('b1', 'Đồ án', '#123456', 1, 0, 1, NULL, 0)")
        db.execSQL(
            """INSERT INTO events (id, title, board_id, date, start_time, end_time, is_all_day, repeat_rule, is_completed,
               has_reminder, is_important, source, created_at, updated_at, dirty)
               VALUES ('e1', 'Bảo vệ đồ án', 'b1', '2026-12-20', '08:00', '10:00', 0, 'NONE', 0, 1, 0, 'app', 1, 2, 0)"""
        )
        db.execSQL("INSERT INTO ai_conversations (id, title, created_at, updated_at) VALUES ('c1', 'xin chào', 1, 1)")
        db.execSQL("INSERT INTO ai_chat_messages (id, conversation_id, role, text, created_at) VALUES ('m1', 'c1', 'user', 'xin chào', 1)")
        db.execSQL("INSERT INTO stays (id, place_name, start_at, end_at, color_hex, created_at, updated_at, dirty) VALUES ('s1', 'Quê', '2026-12-28T00:00', '2026-12-31T09:00', '#22C55E', 1, 1, 1)")
        db.execSQL("INSERT INTO weather_forecasts (date, tempAvg, tempMin, tempMax, weatherEmoji, conditionDescription, remainingDayForecast, updatedAt) VALUES ('2026-12-30', 32, 27, 35, '☀️', 'Nắng', 'Đêm không mưa', 1)")
        db.close()
    }

    @Test
    fun keepsScheduleAndStays_andDropsOldForecast() = runBlocking {
        createV9DatabaseWithData()
        val db = AppDatabase.buildDatabase(context, dbName)
        try {
            assertEquals("Bảo vệ đồ án", db.scheduleDao().getEventById("e1")?.title)
            assertEquals("xin chào", AiChatHistoryRepository(db).messages("c1").single().text)
            assertEquals("Quê", StayRepository(db).stays.first().single().placeName)
            assertTrue("chặng đã nhập phải tự lên server", db.syncDao().stay("s1")!!.dirty)
            assertTrue(db.scheduleDao().getAllWeatherForecasts().first().isEmpty())
            db.scheduleDao().replaceWeather(
                listOf(WeatherForecastEntity("2026-12-31", 20, 27, 3, 40, 2L)),
                listOf(WeatherHourEntity("2026-12-31T09:00", 23.0, 40, 0.2, 80, 61))
            )
            assertEquals(40, db.scheduleDao().getAllWeatherHours().first().single().rainChance)
        } finally {
            db.close()
        }
    }
}
