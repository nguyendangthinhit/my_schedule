package com.example.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatContextWindowTest {
    private fun user(text: String) = ChatMessage(role = MessageRole.USER, text = text)
    private fun model(text: String, isError: Boolean = false) = ChatMessage(role = MessageRole.MODEL, text = text, isError = isError)

    @Test
    fun keepsMoreThanTenMessages_whenTheyFitTheBudget() {
        val messages = (1..30).flatMap { listOf(user("hỏi $it"), model("đáp $it")) } + user("câu cuối")
        val picked = ChatContextWindow.select(messages, maxChars = 10_000)
        assertEquals(messages.size, picked.size)
    }

    @Test
    fun dropsOldestMessagesOverBudget_andStartsWithUserTurn() {
        val messages = listOf(user("a".repeat(50)), model("b".repeat(50)), user("c".repeat(50)), model("d".repeat(50)), user("e"))
        val picked = ChatContextWindow.select(messages, maxChars = 120)
        // Vừa 120 ký tự: e, d, c (101); thêm b vượt giới hạn
        assertEquals(listOf("c".repeat(50), "d".repeat(50), "e"), picked.map { it.text })
    }

    @Test
    fun alwaysKeepsCurrentQuestion_evenIfLongerThanBudget() {
        val picked = ChatContextWindow.select(listOf(user("cũ"), model("đáp"), user("x".repeat(500))), maxChars = 100)
        assertEquals(listOf("x".repeat(500)), picked.map { it.text })
    }

    @Test
    fun skipsGreetingErrorsAndLoading() {
        val messages = listOf(
            model("Xin chào"),
            user("hỏi"),
            model("⚠️ lỗi", isError = true),
            ChatMessage(role = MessageRole.MODEL, text = "", isLoading = true),
            user("hỏi lại")
        )
        assertEquals(listOf("hỏi", "hỏi lại"), ChatContextWindow.select(messages).map { it.text })
    }
}
