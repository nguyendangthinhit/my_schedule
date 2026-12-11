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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Migration 6 -> 7 chạy thật: tạo file DB đúng schema v6 (từ schemas/6.json), nạp dữ liệu, rồi mở bằng
 * AppDatabase v7. Kiểm dữ liệu còn nguyên, cột đã đổi tên, và reminders/completions không bị xoá dây chuyền
 * khi Room dựng lại bảng events.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration6To7Test {
    private val dbName = "migration-6-7-test.db"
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

    private fun createV6DatabaseWithData() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val schema = JSONObject(File("schemas/com.example.data.AppDatabase/6.json").readText())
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
        db.execSQL("INSERT INTO boards VALUES ('b1', 'Đồ án', '#123456', 0, 3, 111, NULL, 1)")
        db.execSQL(
            """INSERT INTO events (id, title, description, board_id, start_date, start_time, end_time, is_all_day,
               repeat_rule, is_completed, has_reminder, is_important, location, source, created_at, updated_at, dirty)
               VALUES ('e1', 'Bảo vệ đồ án', 'mang laptop', 'b1', '2026-12-20', '08:00', '10:00', 0,
               'NONE', 0, 1, 1, 'Phòng A1', 'app', 100, 222, 1)"""
        )
        db.execSQL("INSERT INTO reminders VALUES ('r1', 'e1', 30, 0, NULL, 333, NULL, 1)")
        db.execSQL("INSERT INTO event_completions VALUES ('c1', 'e1', '2026-12-20', 1, 444, 444, NULL, 1)")
        // Danh mục mặc định app tự tạo ở v6 (dirty, updated_at mới) và một danh mục mặc định người dùng đã đổi tên
        db.execSQL("INSERT INTO boards VALUES ('${DefaultBoards.BOARD_WORK_ID}', 'Công việc', '#3B82F6', 1, 0, 999, NULL, 1)")
        db.execSQL("INSERT INTO boards VALUES ('${DefaultBoards.BOARD_STUDY_ID}', 'Ôn thi', '#10B981', 1, 1, 999, NULL, 1)")
        db.execSQL("INSERT INTO boards VALUES ('${DefaultBoards.BOARD_PLAY_ID}', 'Đi chơi', '#06B6D4', 1, 2, 999, NULL, 1)")
        // Lịch mẫu do seeder nạp ở v6 (dirty) và một sự kiện thật cùng danh mục
        db.execSQL(
            """INSERT INTO events (id, title, board_id, start_date, start_time, end_time, is_all_day, is_completed,
               has_reminder, source, created_at, updated_at, dirty)
               VALUES ('sample1', 'Đi chơi ở Hà Nội', '${DefaultBoards.BOARD_PLAY_ID}', '2026-08-01', '08:00', '23:00', 0, 1, 0, 'app', 1, 999, 1),
                      ('real1', 'Đi chơi Ba Vì', '${DefaultBoards.BOARD_PLAY_ID}', '2026-12-25', '08:00', '18:00', 0, 0, 0, 'app', 1, 999, 1)"""
        )
        db.execSQL("INSERT INTO event_completions VALUES ('sc1', 'sample1', '2026-08-01', 1, 999, 999, NULL, 1)")
        db.close()
    }

    @Test
    fun migration6To7_renamesColumnsAndKeepsAllData() = runBlocking {
        createV6DatabaseWithData()

        val db = AppDatabase.buildDatabase(context, dbName)
        try {
            val dao = db.syncDao()
            val board = dao.board("b1")
            assertNotNull(board)
            assertEquals("#123456", board!!.colorHex)
            assertFalse(board.isVisible)
            assertEquals(3, board.sortOrder)
            assertEquals(111L, board.updatedAt)
            assertTrue(board.dirty)

            val event = dao.event("e1")
            assertNotNull(event)
            assertEquals("2026-12-20", event!!.startDate)
            assertEquals("Phòng A1", event.location)
            assertTrue(event.isImportant)
            assertEquals(222L, event.updatedAt)

            // Dựng lại bảng events không được xoá dây chuyền bảng con
            assertNotNull(dao.reminder("r1"))
            assertNotNull(dao.completion("c1"))

            // Dữ liệu app tự tạo không còn chờ đẩy; dữ liệu người dùng vẫn chờ đẩy
            assertEquals(0L, dao.board(DefaultBoards.BOARD_WORK_ID)!!.updatedAt)
            assertFalse(dao.board(DefaultBoards.BOARD_WORK_ID)!!.dirty)
            assertTrue(dao.board(DefaultBoards.BOARD_STUDY_ID)!!.dirty)
            assertFalse(dao.event("sample1")!!.dirty)
            assertFalse(dao.completion("sc1")!!.dirty)
            assertTrue(dao.event("real1")!!.dirty)

            db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sync_rejections").use { c ->
                c.moveToFirst(); assertEquals(0, c.getInt(0))
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun freshDatabase_defaultBoardsAreNotDirtyAndHaveZeroUpdatedAt() = runBlocking {
        val db = AppDatabase.buildDatabase(context, dbName)
        try {
            val board = db.syncDao().board(DefaultBoards.BOARD_WORK_ID)
            assertNotNull(board)
            assertEquals(0L, board!!.updatedAt)
            assertFalse(board.dirty)
            assertTrue(db.syncDao().pendingBoards().isEmpty())
        } finally {
            db.close()
        }
    }
}
