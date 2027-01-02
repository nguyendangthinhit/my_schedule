package com.example.util

import com.example.network.GeminiApiService
import com.example.network.GeminiCandidate
import com.example.network.GeminiContent
import com.example.network.GeminiPart
import com.example.network.GeminiRequest
import com.example.network.GeminiResponse
import com.example.network.GroqApiService
import com.example.network.GroqChatRequest
import com.example.network.GroqChatResponse
import com.example.network.GroqChoice
import com.example.network.GroqMessage
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response
import java.net.UnknownHostException

/** Nút AI của ghi chú: gọi đúng bên đang chọn, không bao giờ đưa ra bản thiếu chữ hay bản rỗng. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteAiWriterTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val called = mutableListOf<String>()
    private val overloaded get() = HttpException(Response.error<Any>(503, "{}".toResponseBody("application/json".toMediaType())))

    @Before
    fun setUp() {
        AiConfigHelper.setInMemoryKeys("AIza_${System.nanoTime()}")
        AiConfigHelper.setInMemoryGroqKeys("gsk_${System.nanoTime()}")
    }

    @After
    fun tearDown() {
        AiConfigHelper.setInMemoryKeys("")
        AiConfigHelper.setInMemoryGroqKeys("")
    }

    private fun rewrite(
        selected: AiProvider, body: String = "mai hop 9h",
        gemini: () -> Pair<String, String> = { error("không được gọi Gemini") },
        groq: () -> Pair<String, String> = { error("không được gọi Groq") }
    ): NoteAiResult = runBlocking {
        AiConfigHelper.setSelectedProvider(app, selected)
        val geminiService = object : GeminiApiService {
            override suspend fun generateContent(model: String, apiKey: String, request: GeminiRequest): GeminiResponse {
                called += "gemini:" + request.contents.single().parts.single().text
                val (text, finish) = gemini()
                return GeminiResponse(listOf(GeminiCandidate(GeminiContent("model", listOf(GeminiPart("nghĩ", thought = true), GeminiPart(text))), finish)))
            }
        }
        val groqService = object : GroqApiService {
            override suspend fun chatCompletion(authorization: String, request: GroqChatRequest): GroqChatResponse {
                called += "groq:" + request.messages.last().content
                val (text, finish) = groq()
                return GroqChatResponse(choices = listOf(GroqChoice(message = GroqMessage("assistant", text), finishReason = finish)))
            }
        }
        NoteAiWriter(app, { geminiService }, { groqService }).rewrite("Họp", body)
    }

    private fun reason(result: NoteAiResult) = (result as NoteAiResult.Failed).reason

    @Test
    fun asksTheSelectedAi_withOnlyThisNote() {
        assertEquals(NoteAiResult.Written("Họp lúc 9h."), rewrite(AiProvider.GROQ, groq = { "Họp lúc 9h." to "stop" }))
        assertEquals(NoteAiResult.Written("Họp lúc 9h."), rewrite(AiProvider.GEMINI, gemini = { "Họp lúc 9h." to "STOP" }))
        val note = "Tiêu đề: Họp\n\nNội dung:\nmai hop 9h"
        assertEquals(listOf("groq:$note", "gemini:$note"), called)
    }

    @Test
    fun triesTheOtherAi_whenTheSelectedOneFails() {
        val result = rewrite(AiProvider.GEMINI, gemini = { throw overloaded }, groq = { "Họp lúc 9h." to "stop" })
        assertEquals(NoteAiResult.Written("Họp lúc 9h."), result)
    }

    @Test
    fun bothFail_reportsTheSelectedOne() {
        assertTrue("Gemini đang quá tải" in reason(rewrite(AiProvider.GEMINI, gemini = { throw overloaded }, groq = { " " to "stop" })))
    }

    @Test
    fun cutOffAnswer_isNeverUsed() {
        assertTrue("chưa hết" in reason(rewrite(AiProvider.GROQ, groq = { "Họp lúc" to "length" })))
        assertTrue("chưa hết" in reason(rewrite(AiProvider.GEMINI, gemini = { "Họp lúc" to "MAX_TOKENS" })))
    }

    @Test
    fun noNetwork_saysWhy_andDoesNotTryTheOther() {
        assertTrue("Internet" in reason(rewrite(AiProvider.GROQ, groq = { throw UnknownHostException() })))
        assertEquals(1, called.size)
    }

    @Test
    fun formattingMarksAreRemoved_unlessTheOwnerWroteThem() {
        val reply = "```\n## Ý chính\n- **Họp** lúc 9h\n```"
        assertEquals(NoteAiResult.Written("Ý chính\n- Họp lúc 9h"), rewrite(AiProvider.GROQ, groq = { reply to "stop" }))
        assertEquals(NoteAiResult.Written("- **Họp** lúc 9h"), rewrite(AiProvider.GROQ, body = "**họp** 9h", groq = { "- **Họp** lúc 9h" to "stop" }))
    }
}
