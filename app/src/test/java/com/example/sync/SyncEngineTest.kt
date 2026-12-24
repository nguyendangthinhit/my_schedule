package com.example.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.entities.BoardEntity
import com.example.data.SampleDataSeeder
import com.example.data.entities.EventCompletionEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.ReminderEntity
import com.example.data.entities.SyncRejectionEntity
import kotlinx.coroutines.runBlocking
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

/** Engine đồng bộ với agent lịch giả, theo các luật và ca nghiệm thu của doc 14 (mục 3, 4, 10). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncEngineTest {
    private lateinit var db: AppDatabase
    private lateinit var fake: FakeCalendarAgentServer
    private lateinit var credentials: InMemorySyncCredentialsStore
    private lateinit var state: InMemorySyncStateStore
    private lateinit var engine: SyncEngine
    private var dataChangedCalls = 0
    private val dao get() = db.syncDao()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        fake = FakeCalendarAgentServer().also { it.server.start() }
        credentials = InMemorySyncCredentialsStore(SyncCredentials(fake.baseUrl(), "test-token"))
        state = InMemorySyncStateStore()
        engine = SyncEngine(
            db = db, credentials = credentials, state = state,
            apiFactory = { SyncApi.create(it, requireHttps = false) },
            onDataChanged = { dataChangedCalls++ }
        )
    }

    @After
    fun tearDown() {
        db.close()
        fake.shutdown()
    }

    private fun board(id: String = "b1", dirty: Boolean = false, updatedAt: Long = 0) =
        BoardEntity(id = id, name = "Công việc", colorHex = "#3B82F6", updatedAt = updatedAt, dirty = dirty)

    private fun event(id: String, updatedAt: Long, dirty: Boolean = true) = EventEntity(
        id = id, title = "Sự kiện $id", boardId = "b1", startDate = "2026-12-20", startTime = "09:00",
        updatedAt = updatedAt, dirty = dirty
    )

    private fun serverEvent(id: String, updatedAt: Long, title: String = "Từ agent") = mapOf(
        "id" to id, "title" to title, "date" to "2026-12-21", "start_time" to "14:00", "end_time" to "15:00",
        "board_id" to "b1", "is_completed" to false, "is_all_day" to false, "is_important" to true,
        "source" to "gmail", "external_id" to "msg-$id", "created_at" to 10L,
        "updated_at" to updatedAt, "deleted_at" to null, "server_updated_at" to "2026-12-11T08:00:00Z"
    )

    @Test
    fun noCredentials_skipsWithoutCallingServer() = runBlocking {
        credentials.value = null
        assertTrue(engine.sync() is SyncOutcome.Skipped)
        assertEquals(0, fake.server.requestCount)
    }

    @Test
    fun push_appliedClearsDirty_rejectedIsNotResentUntilEdited() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("e1", 100))
        dao.upsertEvent(event("e2", 100))
        fake.onPush = { _, row ->
            if (row["id"] == "e2") mapOf("id" to "e2", "status" to "rejected", "error" to "end_before_start")
            else mapOf("id" to row["id"], "status" to "applied")
        }

        val first = engine.sync() as SyncOutcome.Success
        assertEquals(1, first.stats.pushed)
        assertEquals(1, first.stats.rejected)
        assertFalse(dao.event("e1")!!.dirty)
        assertTrue(dao.event("e2")!!.dirty)
        assertEquals(1, dao.rejectionCount())
        assertEquals("Bearer test-token", fake.authHeaders.first())
        // Dòng gửi lên đúng tên cột doc 13 (date, không phải start_date)
        assertEquals("2026-12-20", fake.pushedRows.first { it.second["id"] == "e1" }.second["date"])

        fake.pushedRows.clear()
        engine.sync()
        assertTrue("dòng bị từ chối không gửi lại", fake.pushedRows.isEmpty())

        dao.upsertEvent(dao.event("e2")!!.copy(endTime = "10:00", updatedAt = 200)) // người dùng sửa lại
        fake.onPush = { _, row -> mapOf("id" to row["id"], "status" to "applied") }
        engine.sync()
        assertEquals(listOf("e2"), fake.pushedRows.map { it.second["id"] })
        assertFalse(dao.event("e2")!!.dirty)
        assertEquals(0, dao.rejectionCount())
    }

    /** Sự kiện cũ 23:30-00:30 lưu trong một ngày: server sẽ từ chối nếu gửi nguyên. */
    @Test
    fun push_eventEndingPastMidnight_isCutToEndOfDay() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("late", 100).copy(startTime = "23:30", endTime = "00:30"))
        dao.upsertEvent(event("open", 100).copy(startTime = "23:30", endTime = null))
        engine.sync()
        val sent = fake.pushedRows.associate { it.second["id"] to it.second["end_time"] }
        assertEquals("23:59", sent["late"])
        assertEquals(null, sent["open"])
    }

    /** Dòng con bị từ chối vì thiếu cha phải lên được sau khi cha được nhận, dù chính nó không đổi. */
    @Test
    fun push_childRejectedForMissingParent_isResentNextSync() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("e1", 100))
        dao.upsertReminder(ReminderEntity(id = "r1", eventId = "e1", remindBeforeMinutes = 15, updatedAt = 100))
        fake.onPush = { table, row ->
            val error = if (table == "events") "end_before_start" else "parent_missing"
            mapOf("id" to row["id"], "status" to "rejected", "error" to error)
        }
        engine.sync()
        assertEquals(2, dao.rejectionCount())

        dao.upsertEvent(dao.event("e1")!!.copy(endTime = "10:00", updatedAt = 200)) // chỉ sửa sự kiện
        fake.pushedRows.clear()
        fake.onPush = { _, row -> mapOf("id" to row["id"], "status" to "applied") }
        engine.sync()
        assertEquals(listOf("e1", "r1"), fake.pushedRows.map { it.second["id"] })
        assertFalse(dao.reminder("r1")!!.dirty)
        assertEquals(0, dao.rejectionCount())
    }

    @Test
    fun push_applied_butEditedWhileSending_staysDirty() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("e1", 100))
        fake.onPush = { _, row ->
            runBlocking { dao.upsertEvent(dao.event("e1")!!.copy(title = "Sửa giữa chừng", updatedAt = 150)) }
            mapOf("id" to row["id"], "status" to "applied")
        }
        engine.sync()
        assertTrue(dao.event("e1")!!.dirty)
    }

    @Test
    fun push_stale_writesServerVersion() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("e1", 100))
        fake.onPush = { _, _ ->
            mapOf("id" to "e1", "status" to "stale", "server_row" to serverEvent("e1", 300, title = "Bản server"))
        }
        engine.sync()
        val e1 = dao.event("e1")!!
        assertEquals("Bản server", e1.title)
        assertEquals(300L, e1.updatedAt)
        assertFalse(e1.dirty)
    }

    @Test
    fun pull_newAgentEvent_insertedWithReminderOn_pagesFollowed_cursorSaved() = runBlocking {
        fake.pullPages["boards" to null] = FakeCalendarAgentServer.PullPage(
            listOf(BoardSample.row), next = "b-cur"
        )
        fake.pullPages["events" to null] = FakeCalendarAgentServer.PullPage(
            listOf(serverEvent("e1", 100)), next = "p1", hasMore = true
        )
        fake.pullPages["events" to "p1"] = FakeCalendarAgentServer.PullPage(
            listOf(serverEvent("e2", 101)), next = "p2", hasMore = false
        )

        val outcome = engine.sync() as SyncOutcome.Success
        assertEquals(3, outcome.stats.pulledApplied)
        val e1 = dao.event("e1")!!
        assertEquals("2026-12-21", e1.startDate)
        assertEquals("gmail", e1.source)
        assertEquals("msg-e1", e1.externalId)
        assertTrue("sự kiện agent tạo phải có chuông", e1.hasReminder)
        assertFalse(e1.dirty)
        assertNotNull(dao.event("e2"))
        assertEquals("p2", state.cursors["events"])
        assertEquals("b-cur", state.cursors["boards"])
        assertEquals(1, dataChangedCalls)

        // Đồng bộ lần hai với cùng dữ liệu: Room không đổi (doc 14 mục 10 ca 6)
        fake.pullPages["events" to "p2"] = FakeCalendarAgentServer.PullPage(listOf(serverEvent("e2", 101)), "p2")
        val second = engine.sync() as SyncOutcome.Success
        assertEquals(0, second.stats.pulledApplied)
        assertEquals(1, dataChangedCalls)
    }

    @Test
    fun pull_conflictAndLocalOnlyColumns() = runBlocking {
        dao.upsertBoard(board())
        // Máy sửa sau server: giữ bản máy, lần sau đẩy lên
        dao.upsertEvent(event("dirtyNewer", 500, dirty = true))
        // Bản máy đã sạch: server mới hơn thì ghi đè nhưng giữ cột chỉ có ở app
        dao.upsertEvent(event("clean", 100, dirty = false).copy(repeatRule = "WEEKLY", hasReminder = false))
        fake.onPush = { _, _ -> mapOf("id" to "x", "status" to "applied") } // không khớp dòng nào: giữ dirty
        fake.pullPages["events" to null] = FakeCalendarAgentServer.PullPage(
            listOf(serverEvent("dirtyNewer", 400), serverEvent("clean", 200, title = "Đổi giờ")), next = "c"
        )

        val outcome = engine.sync() as SyncOutcome.Success
        assertEquals(1, outcome.stats.conflictsKeptLocal)
        assertEquals("Sự kiện dirtyNewer", dao.event("dirtyNewer")!!.title)
        val clean = dao.event("clean")!!
        assertEquals("Đổi giờ", clean.title)
        assertEquals("WEEKLY", clean.repeatRule)
        assertFalse(clean.hasReminder)
    }

    @Test
    fun pull_reminderKeepsLocalTriggerState_andEnablesEventReminder() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("e1", 100, dirty = false).copy(hasReminder = false))
        dao.upsertReminder(ReminderEntity(id = "r1", eventId = "e1", remindBeforeMinutes = 30,
            isTriggered = true, notificationId = 7, updatedAt = 100, dirty = false))
        fake.pullPages["reminders" to null] = FakeCalendarAgentServer.PullPage(listOf(
            mapOf("id" to "r1", "event_id" to "e1", "remind_before_minutes" to 30, "updated_at" to 200, "deleted_at" to null),
            mapOf("id" to "orphan", "event_id" to "missing", "remind_before_minutes" to 5, "updated_at" to 1, "deleted_at" to null)
        ), next = "r")

        val outcome = engine.sync() as SyncOutcome.Success
        assertEquals(1, outcome.stats.skippedRows)
        val r1 = dao.reminder("r1")!!
        assertTrue(r1.isTriggered)
        assertEquals(7, r1.notificationId)
        assertTrue(dao.event("e1")!!.hasReminder)
    }

    @Test
    fun http401_stopsAndSkipsUntilNewToken() = runBlocking {
        fake.forcedHttpCode = 401
        assertEquals(SyncOutcome.AuthFailed, engine.sync())
        assertTrue(state.authFailed)
        val before = fake.server.requestCount
        assertTrue(engine.sync() is SyncOutcome.Skipped)
        assertEquals(before, fake.server.requestCount)
    }

    @Test
    fun http500_isRetryable_andCursorUnchanged() = runBlocking {
        state.cursors["events"] = "old"
        fake.forcedHttpCode = 500
        val outcome = engine.sync() as SyncOutcome.Failed
        assertTrue(outcome.retryable)
        assertEquals("old", state.cursors["events"])
    }

    @Test
    fun push_stale_butEditedWhileSending_keepsUserEdit() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("e1", 100))
        fake.onPush = { _, _ ->
            runBlocking { dao.upsertEvent(dao.event("e1")!!.copy(title = "Sửa mới nhất", updatedAt = 400)) }
            mapOf("id" to "e1", "status" to "stale", "server_row" to serverEvent("e1", 300, title = "Bản server"))
        }
        engine.sync()
        val e1 = dao.event("e1")!!
        assertEquals("Sửa mới nhất", e1.title)
        assertTrue("chỉnh sửa mới phải còn chờ đẩy", e1.dirty)
    }

    @Test
    fun pull_childBeforeParent_doesNotAdvanceCursor() = runBlocking {
        fake.pullPages["reminders" to null] = FakeCalendarAgentServer.PullPage(listOf(
            mapOf("id" to "r9", "event_id" to "notYet", "remind_before_minutes" to 5, "updated_at" to 1, "deleted_at" to null)
        ), next = "after-r9")
        engine.sync()
        assertEquals(null, state.cursors["reminders"])
    }

    @Test
    fun malformedServerResponse_isRecordedAsFailure_notThrown() = runBlocking {
        dao.upsertBoard(board(dirty = true))
        fake.onPush = { _, _ -> mapOf("unexpected" to true) } // thiếu id/status
        val outcome = engine.sync()
        assertTrue(outcome is SyncOutcome.Failed)
        assertNotNull(state.lastMessage)
    }

    /** Dấu hoàn thành bỏ tick từ trước Room v4 còn `is_completed = 0` mà chưa xoá mềm: server phải hiểu là đã bỏ. */
    @Test
    fun push_untickedCompletion_isSentAsDeleted() = runBlocking {
        dao.upsertBoard(board())
        dao.upsertEvent(event("e1", 100, dirty = false))
        dao.upsertCompletion(EventCompletionEntity(id = "c1", eventId = "e1", occurrenceDate = "2026-12-20",
            isCompleted = false, completedAt = 50, updatedAt = 100))
        engine.sync()
        assertEquals(100.0, fake.pushedRows.single { it.first == "event_completions" }.second["deleted_at"])
    }

    /** Database phía server làm mới thì phải quét lại QR; lúc đó mọi dòng của người dùng phải lên lại, lịch mẫu thì không. */
    @Test
    fun connect_resendsEverythingExceptUntouchedSampleEvents() = runBlocking {
        val sample = SampleDataSeeder.getSampleEvents().first().copy(id = "sample", dirty = false)
        dao.upsertBoard(board(updatedAt = 10))
        dao.upsertBoard(board(id = sample.boardId))
        dao.upsertEvent(sample)
        dao.upsertReminder(ReminderEntity(id = "r-sample", eventId = "sample", remindBeforeMinutes = 5, updatedAt = 1))
        dao.upsertEvent(event("e1", 100, dirty = false))
        dao.upsertReminder(ReminderEntity(id = "r1", eventId = "e1", remindBeforeMinutes = 5, updatedAt = 1, dirty = false))
        dao.upsertEvent(event("refused", 100))
        dao.upsertRejection(SyncRejectionEntity("events", "refused", 100, "invalid_value", 1))

        engine.connect(SyncCredentials(fake.baseUrl(), "new-token"))
        engine.sync()

        assertEquals(setOf("b1", sample.boardId, "e1", "refused", "r1"), fake.pushedRows.map { it.second["id"] }.toSet())
        assertEquals(0, dao.rejectionCount())
    }

    @Test
    fun connect_afterAuthFailure_resumesSync() = runBlocking {
        fake.forcedHttpCode = 401
        engine.sync()
        fake.forcedHttpCode = null
        engine.connect(SyncCredentials(fake.baseUrl(), "new-token"))
        assertTrue(engine.sync() is SyncOutcome.Success)
        assertEquals("Bearer new-token", fake.authHeaders.last())
    }

    private object BoardSample {
        val row = mapOf(
            "id" to "b1", "name" to "Công việc", "color_hex" to "#3B82F6", "is_visible" to true,
            "sort_order" to 0, "updated_at" to 50, "deleted_at" to null
        )
    }
}
