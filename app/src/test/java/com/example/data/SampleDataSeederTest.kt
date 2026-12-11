package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.entities.BoardEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lịch mẫu chỉ nằm cục bộ: không được thành dòng chờ đẩy lên agent lịch (doc 14 mục 6). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SampleDataSeederTest {
    private lateinit var db: AppDatabase
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun sampleEventsAndCompletions_areNotPendingPush() = runBlocking {
        val repository = EventRepository(db.scheduleDao())
        // Như AppDatabase tạo khi mở DB: 10 danh mục mặc định, không dirty
        for (i in 1..10) {
            val (name, color) = DefaultBoards.getDefaultBoardInfo(i)
            db.syncDao().upsertBoard(
                BoardEntity(id = DefaultBoards.getDefaultBoardUuid(i), name = name, colorHex = color, updatedAt = 0, dirty = false)
            )
        }

        SampleDataSeeder.insertSampleEventsLocalOnly(repository)

        assertTrue(repository.getAllEventsList().isNotEmpty())
        assertTrue(db.syncDao().pendingEvents().isEmpty())
        assertTrue(db.syncDao().pendingCompletions().isEmpty())
        assertTrue(db.syncDao().pendingBoards().isEmpty())
    }
}
