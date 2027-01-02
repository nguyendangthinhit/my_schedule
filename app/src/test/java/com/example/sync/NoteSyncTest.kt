package com.example.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.NoteRepository
import com.example.data.NoteSaveResult
import com.example.data.entities.EventEntity
import com.example.data.entities.BoardEntity
import com.example.data.entities.NoteEntity
import com.example.models.NoteDraft
import com.example.models.toDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Đồng bộ ghi chú theo notes-design-web-and-app.md mục 3, 5.3 và các ca nghiệm thu ở mục 8. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteSyncTest {
    private lateinit var db: AppDatabase
    private lateinit var fake: FakeCalendarAgentServer
    private lateinit var server: FakeNotesServer
    private lateinit var state: InMemorySyncStateStore
    private lateinit var engine: SyncEngine
    private lateinit var notes: NoteRepository
    private var now = 1_000L
    private var alarmResets = 0
    private val dao get() = db.syncDao()

    @Before
    fun setUp() {
        db = newDatabase()
        fake = FakeCalendarAgentServer().also { it.server.start() }
        server = FakeNotesServer(fake)
        state = InMemorySyncStateStore()
        engine = engineFor(db, state)
        notes = NoteRepository(db, now = { now })
    }

    @After
    fun tearDown() {
        db.close()
        fake.shutdown()
    }

    private fun newDatabase() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
    ).allowMainThreadQueries().build()

    private fun engineFor(db: AppDatabase, state: SyncStateStore) = SyncEngine(
        db = db, credentials = InMemorySyncCredentialsStore(SyncCredentials(fake.baseUrl(), "t")), state = state,
        apiFactory = { SyncApi.create(it, requireHttps = false) }, onDataChanged = { alarmResets++ }, clock = { now }
    )

    /** Người dùng viết trên app: như màn viết, dựa vào dòng đang có trong Room. */
    private suspend fun write(id: String, title: String = "", body: String = "", at: Long): NoteEntity {
        now = at
        val row = dao.note(id)
        val draft = (row?.toDraft() ?: NoteDraft()).copy(title = title, body = body)
        return (notes.save(id, row, draft) as NoteSaveResult.Saved).note
    }

    private suspend fun visible() = notes.notes.first()
    private suspend fun syncOk() = assertTrue(engine.sync() is SyncOutcome.Success)

    @Test
    fun newNote_isPushedWithAllColumns_andPulledCopyChangesNothing() = runBlocking {
        write("n1", "Ý tưởng", "dòng 1\ndòng 2", at = 1_000)
        assertEquals(1, dao.dirtyCount())
        syncOk()
        val sent = fake.pushedRows.single().second
        assertEquals("dòng 1\ndòng 2", sent["body"])
        assertEquals(1_000.0, sent["updated_at"])
        assertFalse("trường null được bỏ trống", "base_updated_at" in sent)
        assertFalse("cột chỉ có ở máy không gửi", "dirty" in sent || "unanswered" in sent || "base_text_hash" in sent)
        val stored = dao.note("n1")!!
        assertEquals(1_000L, stored.baseUpdatedAt)
        assertFalse(stored.dirty)
        assertEquals("", stored.unanswered)
        assertEquals(0, alarmResets)
    }

    /** Ca 3: sửa ở hai nơi lúc mất mạng thì còn đủ hai bản, và bản trùng lên server ngay trong lần đồng bộ đó. */
    @Test
    fun editedInTwoPlaces_keepsBothTexts() = runBlocking {
        write("n1", "Kế hoạch", "gốc", at = 1_000)
        syncOk()
        write("n1", "Kế hoạch", "sửa ở điện thoại", at = 2_000)
        server.edit("n1", 1_500, mapOf("body" to "sửa ở web"))
        syncOk()

        val bodies = visible().associate { it.body to it.title }
        assertEquals(setOf("sửa ở web", "sửa ở điện thoại"), bodies.keys)
        assertTrue(bodies.getValue("sửa ở điện thoại").startsWith("Kế hoạch (bản trùng "))
        assertEquals(setOf("sửa ở web", "sửa ở điện thoại"), server.rows.values.map { it["body"] }.toSet())
        assertEquals(0, dao.dirtyCount())
        syncOk()
        assertEquals(2, visible().size)
    }

    /** Ca 4: gõ liền trong lúc đang gửi, mỗi lần server nhận một bản thì chủ đã gõ thêm. */
    @Test
    fun typingWhileSyncing_neverMakesACopy() = runBlocking {
        write("n1", body = "a", at = 1_000)
        var text = "a"
        server.afterWrite = { if (text.length < 30) runBlocking { text += "a"; write("n1", body = text, at = now + 300) } }
        repeat(40) { syncOk() }
        assertEquals(listOf("a".repeat(30)), visible().map { it.body })
        assertEquals(1, server.rows.size)
        assertEquals("a".repeat(30), server.rows.getValue("n1")["body"])
        assertEquals(0, dao.dirtyCount())
    }

    /** Ca 5. */
    @Test
    fun lostAnswer_thenRetry_makesNoCopy() = runBlocking {
        write("n1", body = "một", at = 1_000)
        fake.loseNextPushResponse = true
        assertTrue(engine.sync() is SyncOutcome.Failed)
        assertTrue(dao.note("n1")!!.dirty)
        syncOk()
        assertEquals(1, visible().size)
        assertEquals(0, dao.dirtyCount())
    }

    /** Mất câu trả lời nhiều lần rồi gõ tiếp: bản trên server vẫn là của chính máy này. */
    @Test
    fun lostAnswers_thenMoreTyping_makesNoCopy() = runBlocking {
        write("n1", body = "một", at = 1_000)
        fake.loseNextPushResponse = true
        assertTrue(engine.sync() is SyncOutcome.Failed)
        write("n1", body = "một hai", at = 2_000)
        fake.loseNextPushResponse = true // server trả `stale` nhưng câu này cũng mất
        assertTrue(engine.sync() is SyncOutcome.Failed)
        write("n1", body = "một hai ba", at = 3_000)
        syncOk()
        assertEquals(listOf("một hai ba"), visible().map { it.body })
        assertEquals("một hai ba", server.rows.values.single()["body"])
        assertEquals(0, dao.dirtyCount())
    }

    /** Mất câu trả lời rồi xoá: lệnh xoá vẫn phải tới server. */
    @Test
    fun lostAnswer_thenDelete_stillDeletes() = runBlocking {
        write("n1", body = "một", at = 1_000)
        fake.loseNextPushResponse = true
        assertTrue(engine.sync() is SyncOutcome.Failed)
        now = 2_000
        notes.moveToTrash("n1")
        syncOk()
        assertEquals(2_000L, (server.rows.getValue("n1")["deleted_at"] as Number).toLong())
        assertTrue(visible().isEmpty())
    }

    /** Ca 7. */
    @Test
    fun deletedHereButEditedElsewhere_keepsTheOtherEdit() = runBlocking {
        write("n1", body = "gốc", at = 1_000)
        syncOk()
        now = 3_000
        notes.moveToTrash("n1")
        server.edit("n1", 2_000, mapOf("body" to "web vừa sửa"))
        syncOk()
        assertEquals(listOf("web vừa sửa"), visible().map { it.body })
        assertNull(server.rows.getValue("n1")["deleted_at"])
    }

    @Test
    fun sameTextInBothPlaces_takesTheServerRow() = runBlocking {
        write("n1", body = "gốc", at = 1_000)
        syncOk()
        write("n1", body = "giống nhau", at = 3_000)
        server.edit("n1", 2_000, mapOf("body" to "giống nhau", "is_pinned" to true))
        syncOk()
        assertTrue(visible().single().isPinned)
        assertEquals(2_000L, visible().single().updatedAt)
    }

    /** Đồng hồ từng chạy nhanh rồi chỉnh lại: hai nơi có thể đóng cùng một mốc cho hai bản khác nhau. */
    @Test
    fun sameStampButDifferentText_keepsBothTexts() = runBlocking {
        write("n1", body = "gốc", at = 9_000)
        syncOk()
        write("n1", body = "sửa ở điện thoại", at = 1_000)
        server.edit("n1", 9_001, mapOf("body" to "sửa ở web"))
        syncOk()
        assertEquals(setOf("sửa ở web", "sửa ở điện thoại"), visible().map { it.body }.toSet())
    }

    private suspend fun pin(id: String, pinned: Boolean, at: Long) {
        now = at
        val row = dao.note(id)!!
        notes.save(id, row, row.toDraft().copy(isPinned = pinned))
    }

    private fun onServer(id: String) = server.rows.getValue(id).let { it["body"] to it["is_pinned"] }

    /** Sau một lần đồng bộ: không còn gì chờ, và máy với server giống hệt nhau. */
    private suspend fun assertSettled() {
        assertEquals(0, dao.dirtyCount())
        val local = (visible() + notes.trash.first()).associate { it.id to listOf(it.title, it.body, it.isPinned, it.updatedAt) }
        val remote = server.rows.filterValues { it["deleted_at"] == null || it["body"] != "" }
            .mapValues { (_, r) -> listOf(r["title"], r["body"], r["is_pinned"], (r["updated_at"] as Number).toLong()) }
        assertEquals(remote, local)
    }

    @Test
    fun pinnedHere_editedElsewhere_keepsOneNoteWithBoth() = runBlocking {
        write("n1", body = "gốc", at = 1_000)
        syncOk()
        pin("n1", true, at = 2_000)
        server.edit("n1", 5_000, mapOf("body" to "sửa ở web"))
        syncOk()
        assertEquals("sửa ở web" to true, visible().single().let { it.body to it.isPinned })
        assertEquals("sửa ở web" to true, onServer("n1"))
        assertSettled()
    }

    @Test
    fun editedHere_pinnedElsewhere_keepsOneNoteWithBoth() = runBlocking {
        write("n1", body = "gốc", at = 1_000)
        syncOk()
        write("n1", body = "sửa ở điện thoại", at = 2_000)
        server.edit("n1", 5_000, mapOf("is_pinned" to true))
        syncOk()
        assertEquals("sửa ở điện thoại" to true, visible().single().let { it.body to it.isPinned })
        assertEquals("sửa ở điện thoại" to true, onServer("n1"))
        assertSettled()
    }

    /** Bỏ ghim ở đây mà nơi khác sửa chữ: theo thao tác vừa làm, không theo ghim cũ trên server. */
    @Test
    fun unpinnedHere_editedElsewhere_staysUnpinned() = runBlocking {
        write("n1", body = "gốc", at = 1_000)
        pin("n1", true, at = 1_100)
        syncOk()
        pin("n1", false, at = 2_000)
        server.edit("n1", 5_000, mapOf("body" to "sửa ở web"))
        syncOk()
        assertEquals("sửa ở web" to false, onServer("n1"))
        assertSettled()
    }

    /** Gõ, xoá, trong khi web vừa sửa: bản của web ở lại, chữ vừa gõ nằm trong Thùng rác và hoàn tác lấy lại được. */
    @Test
    fun typedThenDeletedHere_editedElsewhere_keepsTheTypingInTheTrash() = runBlocking {
        write("n1", "Tên", "gốc", at = 1_000)
        syncOk()
        write("n1", "Tên", "vừa gõ", at = 2_000)
        now = 2_500
        val trashed = notes.moveToTrash("n1")!!
        server.edit("n1", 2_200, mapOf("body" to "sửa ở web"))
        syncOk()
        assertEquals(listOf("sửa ở web"), visible().map { it.body })
        assertEquals(listOf("vừa gõ"), notes.trash.first().map { it.body })
        assertSettled()

        assertTrue(notes.restore("n1", trashed.updatedAt))
        syncOk()
        assertEquals(setOf("sửa ở web", "vừa gõ"), visible().map { it.body }.toSet())
        assertSettled()
    }

    /** Xoá hẳn thì không còn chữ nào để giữ: không sinh bản trùng rỗng. */
    @Test
    fun deletedForeverHere_editedElsewhere_makesNoCopy() = runBlocking {
        write("n1", body = "gốc", at = 1_000)
        syncOk()
        now = 2_000
        notes.moveToTrash("n1")
        notes.deleteForever("n1")
        server.edit("n1", 5_000, mapOf("body" to "sửa ở web"))
        syncOk()
        assertEquals(listOf("sửa ở web"), visible().map { it.body })
        assertTrue(notes.trash.first().isEmpty())
        assertSettled()
    }

    /** Khôi phục ở đây trong khi nơi khác xoá hẳn: chữ không được mất. */
    @Test
    fun restoredHere_deletedForeverElsewhere_keepsTheText() = runBlocking {
        write("n1", body = "gốc", at = 1_000)
        now = 1_100
        notes.moveToTrash("n1")
        syncOk()
        now = 2_000
        notes.restore("n1")
        server.edit("n1", 5_000, mapOf("title" to "", "body" to "", "deleted_at" to 5_000L))
        syncOk()
        assertEquals(listOf("gốc"), visible().map { it.body })
        assertSettled()
    }

    /** Server khôi phục từ bản sao lưu cũ rồi quét lại QR: bản mới hơn trong máy không bị bản cũ đè. */
    @Test
    fun serverRestoredFromAnOlderBackup_keepsTheNewerTextHere() = runBlocking {
        write("n1", body = "bản 1", at = 1_000)
        write("n2", body = "cũ", at = 1_000)
        write("n3", body = "sắp xoá", at = 1_000)
        syncOk()
        val backup = server.rows.toMap()
        write("n1", body = "bản 2", at = 2_000)
        now = 2_100
        notes.moveToTrash("n3")
        syncOk()
        write("n2", body = "đang chờ đẩy", at = 2_200)
        server.rows.clear()
        server.rows.putAll(backup)
        engine.connect(SyncCredentials(fake.baseUrl(), "new"))
        syncOk()
        assertEquals(setOf("bản 2", "đang chờ đẩy"), visible().map { it.body }.toSet())
        assertEquals("bản 2" to false, onServer("n1"))
        assertEquals(listOf("sắp xoá"), notes.trash.first().map { it.body })
        assertSettled()
    }

    /** Ca 6: thùng rác đi cả hai chiều, xoá hẳn thì hết chữ ở server và không hiện ở đâu. */
    @Test
    fun trashGoesBothWays_andDeletingForeverClearsTheText() = runBlocking {
        write("n1", "Tên", "chữ", at = 1_000)
        syncOk()
        server.edit("n1", 2_000, mapOf("deleted_at" to 2_000L))
        syncOk()
        assertTrue(visible().isEmpty())
        assertEquals(1, notes.trash.first().size)

        now = 3_000
        assertTrue(notes.restore("n1"))
        syncOk()
        assertNull(server.rows.getValue("n1")["deleted_at"])
        now = 4_000
        notes.moveToTrash("n1")
        now = 5_000
        assertTrue(notes.deleteForever("n1"))
        syncOk()
        assertEquals(listOf("", "", null), listOf("title", "body", "label").map { server.rows.getValue("n1")[it] })
        assertTrue(visible().isEmpty() && notes.trash.first().isEmpty())
        assertFalse("không còn chữ để khôi phục", notes.restore("n1"))
    }

    /** Ca 10: cài lại app. */
    @Test
    fun freshInstall_getsEveryNoteOnce() = runBlocking {
        write("n1", body = "một", at = 1_000)
        write("n2", body = "hai", at = 2_000)
        syncOk()
        val fresh = newDatabase()
        try {
            val freshEngine = engineFor(fresh, InMemorySyncStateStore())
            freshEngine.connect(SyncCredentials(fake.baseUrl(), "new"))
            repeat(2) { freshEngine.sync() }
            assertEquals(setOf("một", "hai"), fresh.noteDao().observeNotes().first().map { it.body }.toSet())
            assertEquals(2, server.rows.size)
            assertEquals(0, fresh.syncDao().dirtyCount())
        } finally {
            fresh.close()
        }
    }

    /** Ca 10: quét lại QR gửi lại hết; có bản web sửa trong lúc đó thì lấy bản web, không sinh bản trùng. */
    @Test
    fun scanningTheQrAgain_makesNoCopies() = runBlocking {
        write("n1", body = "một", at = 1_000)
        write("n2", body = "hai", at = 1_000)
        syncOk()
        server.edit("n2", 2_000, mapOf("body" to "hai, sửa ở web"))
        engine.connect(SyncCredentials(fake.baseUrl(), "new"))
        assertEquals("quét QR không đổi mốc sửa", 1_000L, dao.note("n1")!!.updatedAt)
        syncOk()
        assertEquals(setOf("một", "hai, sửa ở web"), visible().map { it.body }.toSet())
        assertEquals(0, dao.dirtyCount())
    }

    /** Server làm mới database: ghi chú chỉ còn ở máy này phải lên lại đủ. */
    @Test
    fun scanningTheQrAgain_refillsAnEmptyServer() = runBlocking {
        write("n1", body = "một", at = 1_000)
        syncOk()
        server.rows.clear()
        engine.connect(SyncCredentials(fake.baseUrl(), "new"))
        syncOk()
        assertEquals("một", server.rows.getValue("n1")["body"])
    }

    @Test
    fun pull_neverTouchesARowWaitingToBePushed() = runBlocking {
        write("n1", body = "chưa lên được", at = 1_000)
        fake.onPush = { _, row -> mapOf("id" to row["id"], "status" to "rejected", "error" to "invalid_value") }
        server.put("n1", 9_000, body = "bản server mới hơn")
        syncOk()
        assertEquals("chưa lên được", visible().single().body)
        assertEquals(1, dao.rejectionCount())
    }

    @Test
    fun notesArePushedInSmallBatches() = runBlocking {
        repeat(45) { write("n$it", body = "$it", at = 1_000L + it) }
        syncOk()
        assertEquals(3, fake.pushSizes.size)
        assertTrue(fake.pushSizes.all { it <= 20 })
        assertTrue("50" in fake.pullLimits && "200" in fake.pullLimits)
    }

    /** Server chưa biết bảng `notes` hoặc đang lỗi ở đó: lịch vẫn phải đẩy và kéo xong. */
    @Test
    fun failingNotes_doNotStopTheCalendar() = runBlocking {
        dao.upsertBoard(BoardEntity(id = "b1", name = "Việc", colorHex = "#3B82F6", updatedAt = 1, dirty = true))
        dao.upsertEvent(EventEntity(id = "mine", title = "Họp", boardId = "b1", startDate = "2027-01-05", updatedAt = 5))
        write("n1", body = "một", at = 1_000)
        fake.pushHttpCodes["notes"] = 400
        fake.pullPages["events" to null] = FakeCalendarAgentServer.PullPage(listOf(mapOf(
            "id" to "theirs", "title" to "Từ agent", "date" to "2027-01-06", "board_id" to "b1", "updated_at" to 9L
        )), next = "e")
        assertTrue(engine.sync() is SyncOutcome.Failed)
        assertFalse(dao.event("mine")!!.dirty)
        assertEquals("Từ agent", dao.event("theirs")?.title)
        assertEquals("e", state.cursors["events"])
        assertEquals(1, alarmResets)
        assertTrue("ghi chú còn chờ", dao.note("n1")!!.dirty)
    }

    @Test
    fun brokenServerRow_leavesTheNoteAlone() = runBlocking {
        write("n1", body = "một", at = 1_000)
        fake.onPush = { _, row -> mapOf("id" to row["id"], "status" to "stale", "server_row" to mapOf("id" to row["id"])) }
        fake.notesPage = null
        syncOk()
        assertEquals("một", visible().single().body)
        assertTrue(dao.note("n1")!!.dirty)
    }
}
