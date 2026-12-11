package com.example.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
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

/** Migration 7 -> 8 chỉ thêm bảng chat AI: dữ liệu lịch cũ còn nguyên, bảng mới dùng được. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration7To8Test {
    private val dbName = "migration-7-8-test.db"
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

    private fun createV7DatabaseWithEvent() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val schema = JSONObject(File("schemas/com.example.data.AppDatabase/7.json").readText())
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
        db.close()
    }

    @Test
    fun keepsScheduleData_andAddsChatTables() = runBlocking {
        createV7DatabaseWithEvent()
        val db = AppDatabase.buildDatabase(context, dbName)
        try {
            assertEquals("Bảo vệ đồ án", db.scheduleDao().getEventById("e1")?.title)
            val repo = AiChatHistoryRepository(db)
            repo.appendMessage("c1", "m1", "user", "xin chào", 1, "xin chào")
            assertEquals(1, repo.messages("c1").size)
        } finally {
            db.close()
        }
    }
}
