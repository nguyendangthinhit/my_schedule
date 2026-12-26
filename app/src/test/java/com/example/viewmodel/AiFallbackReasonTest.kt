package com.example.viewmodel

import androidx.compose.ui.graphics.Color
import androidx.room.Room
import com.example.data.AppDatabase
import com.example.data.DashboardRepository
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
import com.example.ui.screens.StudyPlanResult
import com.example.ui.screens.StudyTaskItem
import com.example.ui.screens.TaskDifficulty
import com.example.ui.screens.generateStudyPlan
import com.example.util.AiConfigHelper
import com.example.util.AiProvider
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate

/** Study Planner và Weekly Review dùng nội dung app soạn sẵn khi AI lỗi thì phải nói rõ và nêu lý do. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiFallbackReasonTest {

    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase

    private val badGeminiKey = httpError(400, """{"error":{"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}""")
    private val badGroqKey = httpError(401, """{"error":{"message":"Invalid API Key","code":"invalid_api_key"}}""")
    private val overloaded = httpError(503, "{}")
    private val planJson = """[{"dayIndex":1,"time":"08:30","title":"Toán","subtitle":"Chương 2"}]"""

    private fun httpError(code: Int, body: String): () -> Exception =
        { HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType()))) }

    @Before
    fun setUp() {
        AiConfigHelper.setInMemoryKeys("AIza_${System.nanoTime()}")
        AiConfigHelper.setInMemoryGroqKeys("gsk_${System.nanoTime()}")
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        AiConfigHelper.setInMemoryKeys("")
        AiConfigHelper.setInMemoryGroqKeys("")
        db.close()
    }

    private fun gemini(reply: () -> String) = object : GeminiApiService {
        override suspend fun generateContent(model: String, apiKey: String, request: GeminiRequest) =
            GeminiResponse(listOf(GeminiCandidate(GeminiContent("model", listOf(GeminiPart(reply()))))))
    }

    private fun groq(reply: () -> String) = object : GroqApiService {
        override suspend fun chatCompletion(authorization: String, request: GroqChatRequest) =
            GroqChatResponse(choices = listOf(GroqChoice(message = GroqMessage("assistant", reply()))))
    }

    // --- Study Planner ---

    private fun plan(provider: AiProvider, gemini: () -> String, groq: () -> String): StudyPlanResult = runBlocking {
        AiConfigHelper.setSelectedProvider(app, provider)
        generateStudyPlan(
            geminiService = gemini(gemini),
            studyGoal = "",
            taskList = listOf(StudyTaskItem(title = "Toán", subtitle = "", deadline = "", hours = 4, difficulty = TaskDifficulty.HARD, accentColor = Color.Blue)),
            selectedTimeSlots = setOf("Sáng", "Tối"),
            existingEvents = emptyList(),
            todayStartOfWeek = LocalDate.of(2026, 12, 21),
            context = app,
            groqService = groq(groq)
        )
    }

    private fun assertAppPlanBecause(result: StudyPlanResult, reason: String) {
        assertTrue("Vẫn phải có lịch app tự xếp", result.schedule.isNotEmpty())
        assertTrue("${result.aiError}", result.aiError.orEmpty().contains(reason))
    }

    @Test
    fun plan_fromAiHasNoError() {
        val result = plan(AiProvider.GROQ, gemini = { throw overloaded() }, groq = { planJson })
        assertNull(result.aiError)
        assertEquals("Chương 2", result.schedule[1]?.single()?.subtitle)
    }

    @Test
    fun plan_namesTheSelectedProviderWithTheWrongKey() {
        assertAppPlanBecause(
            plan(AiProvider.GROQ, gemini = { planJson }, groq = { throw badGroqKey() }), "Groq API Key không hợp lệ"
        )
    }

    @Test
    fun plan_reportsTheFirstErrorWhenBothProvidersFail() {
        val result = plan(AiProvider.GEMINI, gemini = { throw badGeminiKey() }, groq = { throw overloaded() })
        assertAppPlanBecause(result, "Gemini API Key không hợp lệ")
    }

    @Test
    fun plan_fromSecondProviderHasNoError() {
        assertNull(plan(AiProvider.GEMINI, gemini = { throw overloaded() }, groq = { planJson }).aiError)
    }

    @Test
    fun plan_reportsNoNetworkAndTimeout() {
        assertAppPlanBecause(
            plan(AiProvider.GROQ, gemini = { "" }, groq = { throw UnknownHostException() }), "Không kết nối được tới Groq"
        )
        assertAppPlanBecause(
            plan(AiProvider.GROQ, gemini = { "" }, groq = { throw SocketTimeoutException() }), "Groq trả lời quá lâu"
        )
    }

    @Test
    fun plan_reportsUnreadableReply() {
        assertAppPlanBecause(plan(AiProvider.GROQ, gemini = { "" }, groq = { "Xin lỗi, tôi không rõ" }), "không đọc được nội dung")
        for (error in listOf(JsonEncodingException("hỏng"), JsonDataException("thiếu content"))) {
            assertAppPlanBecause(plan(AiProvider.GROQ, gemini = { "" }, groq = { throw error }), "không đọc được nội dung")
        }
    }

    // --- Weekly Review ---

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue(what, done())
    }

    private fun review(reply: () -> String): AIWeeklyReviewViewModel {
        val viewModel = AIWeeklyReviewViewModel(DashboardRepository(app, db.scheduleDao()), gemini(reply))
        waitFor("Phân tích tuần không xong") { viewModel.uiState.value !is AIWeeklyReviewUiState.Loading }
        return viewModel
    }

    private fun errorOf(viewModel: AIWeeklyReviewViewModel) = (viewModel.uiState.value as AIWeeklyReviewUiState.Error).message

    @Test
    fun review_fromAiIsSuccess() {
        val state = review { """{"summary":"Tuần tốt"}""" }.uiState.value
        assertEquals("Tuần tốt", (state as AIWeeklyReviewUiState.Success).data.summary)
    }

    @Test
    fun review_reportsWrongKeyAndSaysContentIsNotFromAi() {
        val message = errorOf(review { throw badGeminiKey() })
        assertTrue(message, message.contains("Gemini API Key không hợp lệ"))
        assertTrue(message, message.contains("không phải của AI"))
    }

    @Test
    fun review_reportsUnreadableReply() {
        for (reply in listOf("không phải json", "{}", """{"review":{"summary":"Tuần tốt"}}""")) {
            val message = errorOf(review { reply })
            assertTrue("$reply -> $message", message.contains("không đọc được nội dung"))
        }
    }

    @Test
    fun review_reportsMissingKey() {
        AiConfigHelper.setInMemoryKeys("")
        assumeTrue("Máy này có GEMINI_API_KEY lúc build", AiConfigHelper.getAllConfiguredKeys().isEmpty())
        val message = errorOf(review { "" })
        assertTrue(message, message.contains("Chưa có Gemini API Key"))
    }

    @Test
    fun review_refreshAfterErrorShowsAiResult() {
        var fail = true
        val viewModel = review { if (fail) throw overloaded() else """{"summary":"Tuần tốt"}""" }
        assertTrue(errorOf(viewModel).contains("Gemini đang quá tải"))
        fail = false
        refresh(viewModel)
        assertTrue(viewModel.uiState.value is AIWeeklyReviewUiState.Success)
    }

    @Test
    fun review_failedRefreshKeepsTheAiReview() {
        var fail = false
        val viewModel = review { if (fail) throw overloaded() else """{"summary":"Tuần tốt"}""" }
        fail = true
        refresh(viewModel)
        val state = viewModel.uiState.value as AIWeeklyReviewUiState.Error
        assertEquals("Tuần tốt", state.fallbackData.summary)
        assertTrue(state.isAiContent)
        assertTrue(state.message, state.message.contains("Gemini đang quá tải"))
    }

    @Test
    fun review_openingTwiceCallsAiOnce() {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val viewModel = AIWeeklyReviewViewModel(
            DashboardRepository(app, db.scheduleDao()),
            gemini { calls.incrementAndGet(); """{"summary":"Tuần tốt"}""" }
        )
        viewModel.loadWeeklyReview()
        waitFor("Phân tích tuần không xong") { viewModel.uiState.value is AIWeeklyReviewUiState.Success }
        waitFor("Còn lượt tải khác") { !viewModel.isRefreshing.value }
        assertEquals(1, calls.get())
    }

    private fun refresh(viewModel: AIWeeklyReviewViewModel) {
        waitFor("Lượt tải đầu chưa xong") { !viewModel.isRefreshing.value }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        viewModel.loadWeeklyReview()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        waitFor("Không làm mới xong") { !viewModel.isRefreshing.value }
    }

    @Test
    fun question_cannedAnswerIsLabelledWithTheReason() {
        val viewModel = review { throw overloaded() }
        viewModel.askAIQuestion("Làm sao bớt trì hoãn?")
        waitFor("AI không trả lời") { !viewModel.isAskingAI.value }
        val answer = viewModel.interactionMessages.value.last()
        assertFalse(answer.isUser)
        assertTrue(answer.text, answer.text.contains("Gemini đang quá tải"))
        assertTrue(answer.text, answer.text.contains("không phải của AI"))
    }
}
