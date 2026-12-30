package com.example.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Migration 8 -> 9 chỉ thêm bảng nơi ở: lịch và chat AI cũ còn nguyên, bảng mới dùng được. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration8To9Test {
    private val dbName = "migration-8-9-test.db"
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

    private fun createV8DatabaseWithData() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val schema = JSONObject(File("schemas/com.example.data.AppDatabase/8.json").readText())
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
        db.close()
    }

    @Test
    fun keepsScheduleAndChat_andAddsStays() = runBlocking {
        createV8DatabaseWithData()
        val db = AppDatabase.buildDatabase(context, dbName)
        try {
            assertEquals("Bảo vệ đồ án", db.scheduleDao().getEventById("e1")?.title)
            assertEquals("xin chào", AiChatHistoryRepository(db).messages("c1").single().text)
            val repo = StayRepository(db)
            val day = LocalDate.of(2026, 12, 28).atStartOfDay()
            assertEquals(StaySaveResult.Saved, repo.save(null, "Quê", day, day.plusDays(1), "#22C55E"))
            assertEquals("Quê", repo.stays.first().single().placeName)
        } finally {
            db.close()
        }
    }
}
