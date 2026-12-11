package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration5To6Test {

    private fun createInMemoryDb(): SupportSQLiteDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) {}
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }

    private fun dbWithTwoOldEvents(): SupportSQLiteDatabase {
        val db = createInMemoryDb()
        db.execSQL("CREATE TABLE events (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, start_date TEXT NOT NULL, is_important INTEGER NOT NULL)")
        db.execSQL("INSERT INTO events VALUES ('e1', 'Thi cuối kỳ', '2026-12-01', 1)")
        db.execSQL("INSERT INTO events VALUES ('e2', 'Họp nhóm', '2026-12-02', 0)")
        return db
    }

    @Test
    fun migration5To6_keepsOldDataAndAddsColumnsWithDefaults() {
        val db = dbWithTwoOldEvents()
        AppDatabase.MIGRATION_5_6.migrate(db)

        db.query("SELECT title, start_date, is_important, location, reminder_note, source, external_id FROM events WHERE id = 'e1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Thi cuối kỳ", c.getString(0))
            assertEquals("2026-12-01", c.getString(1))
            assertEquals(1, c.getInt(2))
            assertTrue(c.isNull(3))
            assertTrue(c.isNull(4))
            assertEquals("app", c.getString(5))
            assertTrue(c.isNull(6))
        }
        db.query("SELECT COUNT(*) FROM events").use { c ->
            c.moveToFirst()
            assertEquals(2, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun migration5To6_uniqueSourceExternalId_blocksDuplicateButAllowsManyNullExternalIds() {
        val db = dbWithTwoOldEvents()
        AppDatabase.MIGRATION_5_6.migrate(db)

        // Nhiều sự kiện nhập tay (external_id NULL) không bị coi là trùng
        db.execSQL("INSERT INTO events (id, title, start_date, is_important) VALUES ('e3', 'A', '2026-12-03', 0)")

        db.execSQL("INSERT INTO events (id, title, start_date, is_important, source, external_id) VALUES ('g1', 'Mail', '2026-12-04', 0, 'gmail', 'msg-1')")
        try {
            db.execSQL("INSERT INTO events (id, title, start_date, is_important, source, external_id) VALUES ('g2', 'Mail lại', '2026-12-04', 0, 'gmail', 'msg-1')")
            fail("Phải báo trùng (source, external_id)")
        } catch (e: SQLiteConstraintException) {
            // đúng kỳ vọng
        }
        db.close()
    }
}
