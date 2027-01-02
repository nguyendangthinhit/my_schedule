package com.example.ui

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.NoteRepository
import com.example.data.entities.NoteEntity
import com.example.models.NoteDraft
import com.example.ui.screens.NotesScreen
import com.example.util.NoteAi
import com.example.util.NoteAiResult
import com.example.viewmodel.NotesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotesScreenTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var db: AppDatabase
    private lateinit var repository: NoteRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var writing = false

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repository = NoteRepository(db)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun waitFor(condition: () -> Boolean) = rule.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun open(ai: NoteAi? = null) {
        val viewModel = NotesViewModel(repository, scope, ai)
        rule.setContent { NotesScreen(onWritingChange = { writing = it }, viewModel = viewModel) }
        waitFor { viewModel.list.value != null }
        rule.waitForIdle()
    }

    private fun add(id: String, draft: NoteDraft) = runBlocking { repository.save(id, null, draft); Unit }
    private fun notes(): List<NoteEntity> = runBlocking { repository.notes.first() }
    private fun waitForCards(count: Int) = waitFor { rule.onAllNodesWithTag("note_card").fetchSemanticsNodes().size == count }

    @Test
    fun writeANote_thenDeleteAndUndo() {
        open()
        rule.onNodeWithTag("btn_add_note").performClick()
        waitFor { writing } // ẩn thanh dưới
        rule.onNodeWithTag("note_body").performTextInput("Mở đầu <b>đậm</b>")
        rule.onNodeWithTag("btn_note_back").performClick()
        waitForCards(1)
        rule.onNodeWithText("Mở đầu <b>đậm</b>").assertExists()
        rule.onNodeWithText("chờ đồng bộ").assertExists()
        waitFor { !writing }

        rule.onNodeWithTag("note_card").performClick()
        rule.onNodeWithTag("note_body").assertTextContains("Mở đầu <b>đậm</b>")
        rule.onNodeWithTag("btn_note_delete").performClick()
        waitFor { notes().isEmpty() }
        waitFor { rule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Hoàn tác").performClick()
        waitForCards(1)
    }

    @Test
    fun searchAndLabelsNarrowTheList() {
        add("n1", NoteDraft(title = "Ý tưởng video", label = "Kênh MXH", isPinned = true))
        add("n2", NoteDraft(title = "Sách cần mua", label = "Dự án"))
        open()
        rule.onNodeWithText("GHIM").assertExists()
        rule.onNodeWithText("KHÁC").assertExists()
        rule.onNodeWithTag("btn_search_notes").performClick()
        rule.onNodeWithTag("input_search_notes").performTextReplacement("y tuong")
        waitForCards(1)
        rule.onNodeWithText("Ý tưởng video").assertExists()
        rule.onNodeWithContentDescription("Đóng tìm kiếm").performClick()
        waitForCards(2)
    }

    @Test
    fun newLabelIsSavedOnTheNote() {
        add("n1", NoteDraft(title = "Ý tưởng"))
        open()
        rule.onNodeWithTag("note_card").performClick()
        rule.onNodeWithTag("btn_note_label").performClick()
        rule.onNodeWithTag("input_note_label").performTextInput(" Dự án ")
        rule.onNodeWithTag("btn_save_note_label").performClick()
        waitFor { notes().single().label == "Dự án" }
    }

    @Test
    fun oneTapOnAi_rewritesTheNote() {
        add("n1", NoteDraft(title = "Họp", body = "mai hop 9h"))
        open { _, _ -> NoteAiResult.Written("Họp lúc 9h ngày mai.") }
        rule.onNodeWithTag("note_card").performClick()
        rule.onNodeWithTag("btn_note_swap_back").assertDoesNotExist()
        rule.onNodeWithTag("btn_note_ai").performClick()
        waitFor { notes().single().body == "Họp lúc 9h ngày mai." }
        rule.onNodeWithTag("note_body").assertTextContains("Họp lúc 9h ngày mai.")
        rule.onNodeWithTag("btn_note_swap_back").performClick()
        waitFor { notes().single().body == "mai hop 9h" }
    }

    @Test
    fun deletingForeverAsksFirst() {
        add("n1", NoteDraft(title = "Bỏ đi", body = "chữ"))
        runBlocking { repository.moveToTrash("n1") }
        open()
        rule.onNodeWithTag("btn_notes_menu").performClick()
        rule.onNodeWithText("Thùng rác").performClick()
        waitFor { rule.onAllNodesWithTag("trash_card").fetchSemanticsNodes().size == 1 }
        rule.onNodeWithText("Xoá hẳn").performClick()
        assertEquals("chữ", runBlocking { repository.trash.first() }.single().body)
        rule.onNodeWithTag("btn_confirm_delete_forever").performClick()
        waitFor { runBlocking { repository.trash.first() }.isEmpty() }
        rule.onAllNodesWithTag("trash_card").assertCountEquals(0)
    }
}
