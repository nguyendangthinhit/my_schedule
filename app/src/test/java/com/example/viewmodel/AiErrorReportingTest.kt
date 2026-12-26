package com.example.viewmodel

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
import com.example.util.AiConfigHelper
import com.example.util.AiProvider
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response

/** Lỗi AI phải được báo đúng nguyên nhân: key sai không bị gọi là quá tải, lỗi khác không bị gọi là key sai. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiErrorReportingTest {

    private val app get() = RuntimeEnvironment.getApplication()

    // Khác nhau ở mỗi test: AiConfigHelper là object dùng chung, còn nhớ key bị giới hạn từ test trước
    private val keyOne = "gsk_one_${System.nanoTime()}"
    private val keyTwo = "gsk_two_${System.nanoTime()}"

    private val badGroqKey = httpError(401, """{"error":{"message":"Invalid API Key","type":"invalid_request_error","code":"invalid_api_key"}}""")
    private val badGeminiKey = httpError(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""")
    private val removedModel = httpError(400, """{"error":{"message":"The model has been decommissioned","code":"model_decommissioned"}}""")
    private val rateLimited = httpError(429, """{"error":{"message":"Rate limit reached","code":"rate_limit_exceeded"}}""")
    private val overloaded = httpError(503, """{"error":{"message":"Service Unavailable"}}""")

    /** Google chép nguyên key vào câu báo lỗi khi key bị khoá. */
    private val suspendedGeminiKey = httpError(403, """{"error":{"code":403,"message":"Permission denied: Consumer 'api_key:AIzaSECRET-123_x' has been suspended.","status":"PERMISSION_DENIED","details":[{"reason":"CONSUMER_SUSPENDED"}]}}""")
    private val restrictedGroqAccount = httpError(400, """{"error":{"message":"Organization has been restricted.","code":"organization_restricted"}}""")

    private fun httpError(code: Int, body: String): () -> Exception =
        { HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType()))) }

    @Before
    fun setKeys() {
        AiConfigHelper.setInMemoryGroqKeys("$keyOne\n$keyTwo")
        AiConfigHelper.setInMemoryKeys("AIza_one")
    }

    @After
    fun clearKeys() {
        AiConfigHelper.setInMemoryGroqKeys("")
        AiConfigHelper.setInMemoryKeys("")
    }

    // --- Chat ---

    private fun ask(provider: AiProvider, groqError: (() -> Exception)?, geminiError: (() -> Exception)?): ChatMessage {
        val groq = object : GroqApiService {
            override suspend fun chatCompletion(authorization: String, request: GroqChatRequest): GroqChatResponse {
                groqError?.let { throw it() }
                return GroqChatResponse(choices = listOf(GroqChoice(message = GroqMessage("assistant", "Chào bạn"))))
            }
        }
        val gemini = object : GeminiApiService {
            override suspend fun generateContent(model: String, apiKey: String, request: GeminiRequest): GeminiResponse {
                geminiError?.let { throw it() }
                return GeminiResponse(listOf(GeminiCandidate(GeminiContent("model", listOf(GeminiPart("Chào bạn"))))))
            }
        }
        val viewModel = AIChatViewModel(gemini, groq)
        viewModel.setProvider(provider, app)
        viewModel.sendMessage("xin chào", context = app)
        val deadline = System.currentTimeMillis() + 10_000
        while (viewModel.isLoading.value && System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertFalse("AI không trả lời kịp", viewModel.isLoading.value)
        return viewModel.messages.value.last()
    }

    @Test
    fun wrongKeyIsReportedEvenWhenAnotherProviderAnswers() {
        val reply = ask(AiProvider.GROQ, groqError = badGroqKey, geminiError = null).text
        assertTrue(reply, reply.contains("Chào bạn"))
        assertTrue(reply, reply.contains("Groq API Key không hợp lệ"))
        assertFalse(reply, reply.contains("giới hạn"))
    }

    @Test
    fun wrongGeminiKeyIsReportedAsKeyError() {
        val reply = ask(AiProvider.GEMINI, groqError = overloaded, geminiError = badGeminiKey)
        assertTrue(reply.isError)
        assertTrue(reply.text, reply.text.contains("Gemini API Key không hợp lệ"))
    }

    @Test
    fun badRequestIsNotReportedAsWrongKey() {
        val reply = ask(AiProvider.GROQ, groqError = removedModel, geminiError = overloaded).text
        assertTrue(reply, reply.contains("The model has been decommissioned"))
        assertFalse(reply, reply.contains("API Key"))
    }

    @Test
    fun overloadNamesTheProviderThatFailed() {
        val reply = ask(AiProvider.GROQ, groqError = overloaded, geminiError = overloaded).text
        assertTrue(reply, reply.contains("Groq đang quá tải"))
        assertFalse(reply, reply.contains("Gemini đang"))
    }

    @Test
    fun suspendedKeyIsReportedWithoutShowingTheKey() {
        val withFailover = ask(AiProvider.GEMINI, groqError = null, geminiError = suspendedGeminiKey).text
        val allFailed = ask(AiProvider.GEMINI, groqError = overloaded, geminiError = suspendedGeminiKey).text
        for (reply in listOf(withFailover, allFailed)) {
            assertTrue(reply, reply.contains("Gemini API Key không hợp lệ"))
            assertFalse(reply, reply.contains("SECRET"))
        }
    }

    @Test
    fun failoverNoteLeavesOutTheServerMessage() {
        val reply = ask(AiProvider.GROQ, groqError = removedModel, geminiError = null).text
        assertTrue(reply, reply.contains("Máy chủ Groq báo lỗi (HTTP 400)"))
        assertFalse(reply, reply.contains("decommissioned"))
    }

    // --- Xoay key ---

    private val usedKeys = mutableListOf<String>()

    private fun callGroq(errors: Map<String, () -> Exception>): Result<String> = runBlocking {
        runCatching {
            AiConfigHelper.executeGroqWithKeyRotation(app) { key ->
                usedKeys += key
                errors[key]?.let { throw it() }
                key
            }
        }
    }

    private fun info(key: String) = AiConfigHelper.getApiKeyInfoList(app, AiProvider.GROQ).first { it.key == key }

    @Test
    fun wrongKeyIsSkippedAndNotLabelledRateLimited() {
        assertEquals(keyTwo, callGroq(mapOf(keyOne to badGroqKey)).getOrThrow())
        assertTrue(info(keyOne).isInvalid)
        assertFalse(info(keyOne).isRateLimited)
    }

    @Test
    fun restrictedAccountTriesTheNextKey() {
        assertEquals(keyTwo, callGroq(mapOf(keyOne to restrictedGroqAccount)).getOrThrow())
        assertTrue(info(keyOne).isInvalid)
    }

    @Test
    fun savingKeysAgainClearsTheInvalidMark() {
        callGroq(mapOf(keyOne to badGroqKey))
        AiConfigHelper.saveRawGroqKeysInput(app, keyOne)
        assertFalse(info(keyOne).isInvalid)
    }

    @Test
    fun badRequestIsNotRetriedWithOtherKeys() {
        val all = AiConfigHelper.getAllConfiguredGroqKeys(app).associateWith { removedModel }
        assertTrue(callGroq(all).isFailure)
        assertEquals(1, usedKeys.size)
        assertFalse(info(keyOne).isRateLimited)
    }

    @Test
    fun overloadedServerDoesNotMarkKeysRateLimited() {
        val all = AiConfigHelper.getAllConfiguredGroqKeys(app).associateWith { overloaded }
        assertTrue(callGroq(all).isFailure)
        assertFalse(info(keyOne).isRateLimited)
    }

    @Test
    fun rateLimitWinsOverWrongKeyWhenAllKeysFail() {
        val all = AiConfigHelper.getAllConfiguredGroqKeys(app).associateWith { badGroqKey } + (keyTwo to rateLimited)
        assertEquals(429, (callGroq(all).exceptionOrNull() as HttpException).code())
        assertTrue(info(keyTwo).isRateLimited)
    }
}
