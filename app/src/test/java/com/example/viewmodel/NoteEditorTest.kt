package com.example.viewmodel

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.NoteRepository
import com.example.data.entities.NoteEntity
import com.example.models.NoteDraft
import com.example.sync.NoteStaleResolver
import com.example.sync.SyncRowMappers
import com.example.util.NoteAi
import com.example.util.NoteAiResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Màn viết: tự lưu, và không mất chữ khi đồng bộ thay dòng đang mở. Giờ của luồng chính do test điều khiển. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteEditorTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: NoteRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notices = mutableListOf<String>()
    private val trashed = mutableListOf<String>()
    private var goneCalls = 0
    private var writes = 0
    private val main get() = shadowOf(Looper.getMainLooper())

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repository = NoteRepository(db, onLocalWrite = { writes++ })
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun editor(note: NoteEntity? = null, ai: NoteAi? = null) = NoteEditor(
        repository, scope, note, onNotice = { notices += it }, onGone = { goneCalls++ }, ai = ai,
        clock = { android.os.SystemClock.uptimeMillis() }
    )

    /** Room trả kết quả từ luồng nền về luồng chính: cho luồng chính chạy, không tua giờ. */
    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            assertTrue("chờ mãi không thấy: $what", System.nanoTime() < end)
            main.idle()
            Thread.sleep(5)
        }
    }

    private fun settle() = repeat(20) { main.idle(); Thread.sleep(5) }
    private fun pass(ms: Long) = main.idleFor(Duration.ofMillis(ms))
    private fun notes() = runBlocking { repository.notes.first() }
    private fun saved(draft: NoteDraft) = runBlocking { repository.save("n1", null, draft); db.noteDao().find("n1")!! }

    /** Lượt kéo về ghi bản server vào dòng không có gì chờ đẩy. */
    private fun pullFromServer(note: NoteEntity) = runBlocking {
        db.noteDao().upsert(note.copy(baseUpdatedAt = note.updatedAt, dirty = false))
    }

    @Test
    fun savesOneSecondAfterTypingStops_andNothingWhileBlank() {
        val editor = editor()
        editor.onBodyChange("  \n ")
        pass(2_000); settle()
        assertTrue(notes().isEmpty())
        assertEquals(NoteSaveStatus.EMPTY, editor.status)

        editor.onBodyChange("Gọi thầy")
        assertEquals(NoteSaveStatus.UNSAVED, editor.status)
        pass(900); settle()
        assertTrue(notes().isEmpty())
        pass(200)
        waitFor("đã lưu") { editor.status == NoteSaveStatus.SAVED }
        assertEquals("Gọi thầy", notes().single().body)
        assertEquals(1, writes)
    }

    @Test
    fun savesEveryTenSecondsWhileTypingNonStop() {
        val editor = editor()
        repeat(21) { editor.onBodyChange("a".repeat(it + 1)); pass(500) }
        waitFor("lưu trong lúc gõ") { notes().isNotEmpty() }
        assertEquals(1, notes().size)
    }

    @Test
    fun serverEdit_showsUp_whenNothingIsBeingTyped() {
        val note = saved(NoteDraft(title = "Tên", body = "cũ"))
        val editor = editor(note)
        pullFromServer(note.copy(body = "mới từ web", updatedAt = note.updatedAt + 50))
        waitFor("nội dung mới") { editor.draft.body == "mới từ web" }
        assertEquals(NoteSaveStatus.SAVED, editor.status)
        assertTrue(notices.isEmpty())
    }

    /** Chữ đang gõ chưa kịp lưu thì lượt kéo về đã thay dòng trong Room. */
    @Test
    fun serverEdit_whileTyping_movesTheTypingToACopy() {
        val note = saved(NoteDraft(title = "Tên", body = "cũ"))
        val editor = editor(note)
        settle()
        editor.onBodyChange("cũ, đang gõ")
        pullFromServer(note.copy(body = "mới từ web", updatedAt = note.updatedAt + 50))
        waitFor("chuyển sang bản trùng") { notices.isNotEmpty() }
        assertEquals("cũ, đang gõ", editor.draft.body)
        assertTrue(editor.draft.title.startsWith("Tên (bản trùng "))
        assertEquals(setOf("mới từ web", "cũ, đang gõ"), notes().map { it.body }.toSet())

        editor.onBodyChange("cũ, đang gõ tiếp")
        pass(1_000)
        waitFor("lưu tiếp vào bản trùng") { notes().any { it.body == "cũ, đang gõ tiếp" } }
        assertEquals(2, notes().size)
    }

    /** Bản đã lưu bị server từ chối và tách thành bản trùng, trong khi chủ đang gõ thêm: vẫn chỉ có hai bản. */
    @Test
    fun copyMadeByTheSync_isTheOneTheEditorContinuesIn() {
        val note = saved(NoteDraft(title = "Tên", body = "bản ở máy"))
        val editor = editor(note)
        settle()
        editor.onBodyChange("bản ở máy, gõ thêm")
        val server = note.copy(body = "bản ở web", updatedAt = note.updatedAt + 50)
        val needsPush = runBlocking {
            NoteStaleResolver(db) { System.currentTimeMillis() }.resolve(note, SyncRowMappers.noteToRow(server))
        }
        assertTrue(needsPush)
        waitFor("chuyển sang bản trùng") { notices.isNotEmpty() }
        waitFor("lưu xong") { editor.status == NoteSaveStatus.SAVED }
        assertEquals("bản ở máy, gõ thêm", editor.draft.body)
        assertTrue(editor.draft.title.startsWith("Tên (bản trùng "))
        assertEquals(setOf("bản ở web", "bản ở máy, gõ thêm"), notes().map { it.body }.toSet())
        assertEquals(2, notes().size)
    }

    @Test
    fun pinnedElsewhereWhileTyping_keepsOneNoteWithBothChanges() {
        val note = saved(NoteDraft(body = "cũ"))
        val editor = editor(note)
        settle()
        editor.onBodyChange("cũ, gõ thêm")
        pullFromServer(note.copy(isPinned = true, updatedAt = note.updatedAt + 50))
        waitFor("đã lưu") { editor.status == NoteSaveStatus.SAVED && editor.draft.isPinned }
        assertEquals(listOf("cũ, gõ thêm" to true), notes().map { it.body to it.isPinned })
    }

    @Test
    fun deletedElsewhere_closesAnUntouchedNote_butKeepsTypedText() {
        val note = saved(NoteDraft(body = "cũ"))
        val untouched = editor(note)
        settle()
        pullFromServer(note.copy(deletedAt = 5, updatedAt = note.updatedAt + 50))
        waitFor("báo đã bị xoá") { goneCalls == 1 }
        untouched.close()

        val other = runBlocking { repository.save("n2", null, NoteDraft(body = "khác")); db.noteDao().find("n2")!! }
        val typing = editor(other)
        settle()
        typing.onBodyChange("khác, gõ thêm")
        pullFromServer(other.copy(deletedAt = 5, updatedAt = other.updatedAt + 50))
        waitFor("giữ chữ đang gõ") { notes().any { it.body == "khác, gõ thêm" } }
        assertEquals(1, goneCalls)
    }

    @Test
    fun closing_savesAtOnce_withoutWaitingForTheTimer() {
        val editor = editor()
        editor.onTitleChange("Một\ndòng")
        editor.close()
        waitFor("lưu lúc đóng") { notes().isNotEmpty() }
        assertEquals("Một dòng", notes().single().title)
    }

    @Test
    fun aiRewritesTheBody_savesIt_andTheOldTextComesBack() {
        val asked = mutableListOf<String>()
        val editor = editor(saved(NoteDraft(title = "Họp", body = "mai hop 9h a Nam"))) { title, body ->
            asked += "$title|$body"
            NoteAiResult.Written("Họp với anh Nam lúc 9h ngày mai.")
        }
        assertFalse(editor.canSwapBack)
        editor.rewriteWithAi()
        waitFor("lưu bản AI viết") { notes().single().body == "Họp với anh Nam lúc 9h ngày mai." }
        assertEquals(listOf("Họp|mai hop 9h a Nam"), asked)
        assertEquals("Họp", notes().single().title)

        editor.swapBack()
        waitFor("lấy lại bản cũ") { notes().single().body == "mai hop 9h a Nam" }
        editor.swapBack()
        assertEquals("Họp với anh Nam lúc 9h ngày mai.", editor.draft.body)
    }

    @Test
    fun aiFailure_keepsTheText_andSaysWhy() {
        val editor = editor(saved(NoteDraft(body = "chữ của mình"))) { _, _ -> NoteAiResult.Failed("Gemini đang quá tải") }
        editor.rewriteWithAi()
        waitFor("báo lỗi") { notices == listOf("Gemini đang quá tải") }
        assertEquals("chữ của mình", editor.draft.body)
        assertFalse(editor.aiWorking || editor.canSwapBack)
    }

    /** Chữ đổi trong lúc AI đang viết (đồng bộ thay dòng) thì bản AI đã cũ, không được đè. */
    @Test
    fun aiAnswerForOldText_isNotUsed() {
        val reply = CompletableDeferred<NoteAiResult>()
        val note = saved(NoteDraft(body = "cũ"))
        val editor = editor(note) { _, _ -> reply.await() }
        editor.rewriteWithAi()
        assertTrue(editor.aiWorking)
        pullFromServer(note.copy(body = "web vừa sửa", updatedAt = note.updatedAt + 5_000))
        waitFor("bản web hiện ra") { editor.draft.body == "web vừa sửa" }
        reply.complete(NoteAiResult.Written("AI viết từ bản cũ"))
        waitFor("AI xong") { !editor.aiWorking }
        settle()
        assertEquals("web vừa sửa", notes().single().body)
        assertEquals(1, notices.size)
    }

    @Test
    fun leavingWhileAiIsWriting_keepsTheText() {
        val reply = CompletableDeferred<NoteAiResult>()
        val editor = editor(saved(NoteDraft(body = "chữ của mình"))) { _, _ -> reply.await() }
        editor.rewriteWithAi()
        editor.close { trashed += it.id }
        reply.complete(NoteAiResult.Written("AI viết"))
        settle()
        assertEquals("chữ của mình", notes().single().body)
        assertTrue(notices.isEmpty() && trashed.isEmpty())
    }

    @Test
    fun clearingAllTextAndLeaving_trashesTheLastSavedVersion() {
        val editor = editor(saved(NoteDraft(title = "Tên", body = "chữ")))
        editor.onTitleChange(""); editor.onBodyChange("")
        pass(2_000); settle()
        assertEquals("bản rỗng không được lưu", "chữ", notes().single().body)
        editor.close { trashed += it.id }
        waitFor("vào thùng rác") { trashed == listOf("n1") }
        assertTrue(notes().isEmpty())
        assertEquals("chữ", runBlocking { repository.trash.first() }.single().body)
    }

    @Test
    fun deleting_keepsTheLatestTyping_soUndoBringsItBack() {
        val editor = editor(saved(NoteDraft(body = "cũ")))
        editor.onBodyChange("cũ, vừa gõ")
        editor.delete { trashed += it.id }
        waitFor("vào thùng rác") { trashed.isNotEmpty() }
        assertTrue(runBlocking { repository.restore("n1") })
        assertEquals("cũ, vừa gõ", notes().single().body)
    }

    @Test
    fun deletingANoteThatWasNeverSaved_leavesNothing() {
        editor().delete { trashed += it.id }
        settle()
        assertTrue(trashed.isEmpty() && notes().isEmpty())
    }

    @Test
    fun tooLongText_isRefusedInsteadOfCuttingTheEnd() {
        val full = "a".repeat(19_999) + "😀" // đúng 20.000 ký tự
        val editor = editor()
        editor.onBodyChange(full)
        assertEquals(full, editor.draft.body)
        editor.onBodyChange("x$full")
        assertEquals(full, editor.draft.body)
        assertEquals(1, notices.size)
        assertFalse(editor.draft.isBlank)
    }

    @Test
    fun failedWrite_isShown_andRetried() {
        val editor = editor()
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER broken BEFORE INSERT ON notes BEGIN SELECT RAISE(ABORT, 'x'); END")
        editor.onBodyChange("quan trọng")
        pass(1_000)
        waitFor("báo lỗi") { editor.status == NoteSaveStatus.FAILED }
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER broken")
        pass(NoteEditor.RETRY_MS)
        waitFor("tự lưu lại") { editor.status == NoteSaveStatus.SAVED }
        assertEquals("quan trọng", notes().single().body)
    }
}
