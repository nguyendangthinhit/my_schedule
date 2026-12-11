package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiChatHistoryRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AiChatHistoryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = AiChatHistoryRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun firstMessageCreatesConversation_titledFromQuestion_messagesInOrder() = runBlocking {
        repo.appendMessage("c1", "m1", "user", "Tuần này mình có\n bao nhiêu buổi học?", 100, "Tuần này mình có\n bao nhiêu buổi học?")
        repo.appendMessage("c1", "m2", "model", "Bạn có 5 buổi.", 200, "khác")

        val conversation = repo.latestConversation()!!
        assertEquals("Tuần này mình có bao nhiêu buổi học?", conversation.title)
        assertEquals(200L, conversation.updatedAt)
        assertEquals(listOf("m1", "m2"), repo.messages("c1").map { it.id })
    }

    @Test
    fun conversationsSortedByLastActivity_andDeleteRemovesMessages() = runBlocking {
        repo.appendMessage("old", "m1", "user", "cũ", 100, "cũ")
        repo.appendMessage("new", "m2", "user", "mới", 200, "mới")
        repo.appendMessage("old", "m3", "model", "trả lời", 300, "cũ")
        assertEquals(listOf("old", "new"), repo.conversations.first().map { it.id })

        repo.deleteConversation("old")
        assertEquals(listOf("new"), repo.conversations.first().map { it.id })
        assertTrue(repo.messages("old").isEmpty())
    }

    @Test
    fun longTitleIsShortened() {
        val title = AiChatHistoryRepository.titleFrom("a".repeat(100))
        assertEquals(61, title.length)
        assertTrue(title.endsWith("…"))
    }
}
