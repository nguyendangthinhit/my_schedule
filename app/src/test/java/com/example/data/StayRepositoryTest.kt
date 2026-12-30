package com.example.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.entities.StayEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StayRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: StayRepository
    private var clock = 100L
    private var writes = 0

    private val dec28 = LocalDateTime.of(2026, 12, 28, 0, 0)
    private val dec31At9 = LocalDateTime.of(2026, 12, 31, 9, 0)
    private val endOfJan3 = LocalDateTime.of(2027, 1, 4, 0, 0)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        writes = 0
        repo = StayRepository(db, now = { clock }, onLocalWrite = { writes++ })
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun staysThatTouchAtTheSameTime_areBothSaved() = runBlocking {
        assertEquals(StaySaveResult.Saved, repo.save(null, " Quê ", dec28, dec31At9, "#22C55E"))
        assertEquals(StaySaveResult.Saved, repo.save(null, "Đà Nẵng", dec31At9, endOfJan3, "#0EA5E9"))

        val stays = repo.stays.first()
        assertEquals(listOf("Quê", "Đà Nẵng"), stays.map { it.placeName })
        assertEquals(dec31At9, stays[0].end)
        assertEquals(dec31At9, stays[1].start)
    }

    @Test
    fun overlappingStay_isRejected_andNamesTheExistingOne() = runBlocking {
        repo.save(null, "Quê", dec28, dec31At9, "#22C55E")

        val result = repo.save(null, "Đà Nẵng", dec31At9.minusMinutes(1), endOfJan3, "#0EA5E9")

        assertEquals("Quê", (result as StaySaveResult.Overlaps).existing.placeName)
        assertEquals(1, repo.stays.first().size)
    }

    @Test
    fun blankPlaceAndWrongOrder_areRejected() = runBlocking {
        assertEquals(StaySaveResult.BlankPlace, repo.save(null, "  ", dec28, dec31At9, "#22C55E"))
        assertEquals(StaySaveResult.EndNotAfterStart, repo.save(null, "Quê", dec28, dec28, "#22C55E"))
        assertTrue(repo.stays.first().isEmpty())
    }

    @Test
    fun editing_keepsIdAndCreatedAt_andDoesNotClashWithItself() = runBlocking {
        repo.save(null, "Quê", dec28, dec31At9, "#22C55E")
        val before = db.stayDao().getStays().single()
        clock = 200L

        assertEquals(StaySaveResult.Saved, repo.save(before.id, "Quê", dec28, dec31At9.plusHours(2), "#22C55E"))

        val after = db.stayDao().getStays().single()
        assertEquals(before.id, after.id)
        assertEquals(100L, after.createdAt)
        assertEquals(200L, after.updatedAt)
        assertEquals("2026-12-31T11:00", after.endAt)
    }

    @Test
    fun samePlace_alwaysHasOneColor() = runBlocking {
        repo.save(null, "Quê", dec28, dec31At9, "#22C55E")
        repo.save(null, "quê", endOfJan3, endOfJan3.plusDays(2), "#EC4899")

        assertEquals(setOf("#EC4899"), repo.stays.first().map { it.colorHex }.toSet())
    }

    @Test
    fun deletedStay_isHidden_andFreesItsTime() = runBlocking {
        repo.save(null, "Quê", dec28, dec31At9, "#22C55E")
        repo.delete(repo.stays.first().single().id)

        assertTrue(repo.stays.first().isEmpty())
        assertEquals(StaySaveResult.Saved, repo.save(null, "Đà Nẵng", dec28, dec31At9, "#0EA5E9"))
    }

    @Test
    fun unreadableRow_isSkipped() = runBlocking {
        db.stayDao().upsert(listOf(StayEntity(placeName = "Hỏng", startAt = "abc", endAt = "", colorHex = "#22C55E")))
        repo.save(null, "Quê", dec28, dec31At9, "#22C55E")

        assertEquals(listOf("Quê"), repo.stays.first().map { it.placeName })
    }

    @Test
    fun onlyRealWrites_askForASync() = runBlocking {
        repo.save(null, "", dec28, dec31At9, "#22C55E")
        assertEquals(0, writes)
        repo.save(null, "Quê", dec28, dec31At9, "#22C55E")
        repo.save(null, "Huế", dec28, dec31At9, "#0EA5E9") // trùng giờ, không lưu
        assertEquals(1, writes)
        repo.delete(repo.stays.first().single().id)
        assertEquals(2, writes)
    }

    /** Dòng kéo về mang giờ server; đồng hồ máy chậm hơn thì bản vừa sửa vẫn phải mới hơn, không thì bị hoàn tác. */
    @Test
    fun slowPhoneClock_stillMakesTheEditNewer() = runBlocking {
        fun server(id: String, place: String, start: String, end: String) =
            StayEntity(id, place, start, end, "#22C55E", createdAt = 1, updatedAt = 5_000, dirty = false)
        db.stayDao().upsert(listOf(
            server("a", "Quê", "2026-12-28T00:00", "2026-12-31T09:00"), server("b", "Quê", "2027-01-05T00:00", "2027-01-06T00:00")
        ))
        repo.save("a", "Quê", dec28, dec31At9, "#EC4899")
        assertEquals(listOf(5_001L, 5_001L), db.stayDao().getStays().map { it.updatedAt })
        assertTrue(db.stayDao().getStays().all { it.dirty })
        repo.delete("a")
        assertEquals(5_002L, db.syncDao().stay("a")!!.updatedAt)
    }
}
