package com.example.viewmodel

import com.example.models.DayPart
import com.example.models.Event
import com.example.models.EventCategory
import com.example.models.Stay
import com.example.network.GeminiApiService
import com.example.network.GeminiRequest
import com.example.network.GeminiResponse
import com.example.network.GroqApiService
import com.example.network.GroqChatRequest
import com.example.network.GroqChatResponse
import com.example.network.GroqChoice
import com.example.network.GroqMessage
import com.example.util.AIScheduleContextHelper
import com.example.util.AiConfigHelper
import com.example.util.AiProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

/** AI hỏi thiếu gì → gửi điều kiện → app hiện các giờ trống → người dùng chọn một. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SlotSuggestionFlowTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val endOfYear = LocalDate.of(2026, 12, 30)
    private val requests = mutableListOf<GroqChatRequest>()
    private val replies = ArrayDeque<String>()

    private val groq = object : GroqApiService {
        override suspend fun chatCompletion(authorization: String, request: GroqChatRequest): GroqChatResponse {
            requests += request
            return GroqChatResponse(choices = listOf(GroqChoice(message = GroqMessage("assistant", replies.removeFirst()))))
        }
    }
    private val gemini = object : GeminiApiService {
        override suspend fun generateContent(model: String, apiKey: String, request: GeminiRequest): GeminiResponse = error("không dùng")
    }
    private val vm by lazy { AIChatViewModel(gemini, groq).apply { setProvider(AiProvider.GROQ, app) } }

    @Before
    fun setKeys() = AiConfigHelper.setInMemoryGroqKeys("gsk_slot_${System.nanoTime()}")

    @After
    fun clearKeys() = AiConfigHelper.setInMemoryGroqKeys("")

    private fun send(text: String, reply: String, events: List<Event> = emptyList(), stays: List<Stay> = emptyList()): ChatMessage {
        replies += reply
        vm.sendMessage(text, allEvents = events, context = app, stays = stays)
        val deadline = System.currentTimeMillis() + 10_000
        while (vm.isLoading.value && System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertFalse("AI không trả lời kịp", vm.isLoading.value)
        return vm.messages.value.last()
    }

    private fun block(from: LocalDate, to: LocalDate, extra: String = "") =
        "```find_slots_json\n{\"title\":\"Họp với Bạn\",\"mode\":\"online\",\"from\":\"$from\",\"to\":\"$to\",\"durationMinutes\":60$extra}\n```"

    private val nextWeek get() = LocalDate.now().plusDays(7)

    @Test
    fun `question from the AI never becomes a schedule card`() {
        val reply = send(
            "xếp lịch họp với Bạn trong tuần này",
            "Bạn muốn họp online hay offline, buổi sáng (8h-12h), chiều (13h-17h) hay tối?\n- Sáng (8h-12h) ở quê\n- Sáng 8h-12h (ở quê)"
        )
        assertTrue(reply.suggestedItems.isEmpty())
        assertNull(reply.slotProposal)
    }

    @Test
    fun `request becomes one card with free times and only one can be added`() {
        val busy = Event(
            title = "Thi", category = EventCategory.STUDY,
            startTime = nextWeek.atTime(8, 0), endTime = nextWeek.atTime(20, 0)
        )
        val message = send("online, 1 tiếng", block(nextWeek, nextWeek.plusDays(3)), events = listOf(busy))
        val proposal = message.slotProposal!!
        assertEquals(3, proposal.options.size)
        assertTrue(proposal.options.none { it.start < busy.endTime && it.end > busy.startTime })
        assertTrue(message.text.isNotBlank() && !message.text.contains("find_slots_json"))
        assertTrue(message.suggestedItems.isEmpty())

        val chosen = proposal.options.last()
        vm.selectSlot(message.id, chosen)
        val item = vm.takeSlot(message.id, listOf(busy))!!
        assertEquals(chosen.start, LocalDateTime.of(item.date, item.startTime))
        assertEquals("Họp với Bạn", item.title)
        assertEquals("Online", item.reminderNote)
        assertNull("Bấm lần hai không thêm nữa", vm.takeSlot(message.id, listOf(busy)))
    }

    @Test
    fun `a time taken since the card was shown is refused`() {
        val message = send("online", block(nextWeek, nextWeek))
        val slot = message.slotProposal!!.selected
        val newEvent = Event(title = "Khám răng", startTime = slot.start, endTime = slot.end, category = EventCategory.WORK)
        assertNull(vm.takeSlot(message.id, listOf(newEvent)))
        assertTrue(vm.messages.value.last().slotProposal!!.notice!!.contains("Khám răng"))
        assertNull(vm.takeSlot(message.id, emptyList(), now = slot.start.plusMinutes(1)))
        assertNotNull(vm.takeSlot(message.id, emptyList()))
    }

    @Test
    fun `offered times and stays are sent to the AI on the next turn`() {
        val stay = Stay("s", "Đà Nẵng", LocalDate.now().atStartOfDay(), LocalDate.now().plusDays(20).atStartOfDay(), "#0EA5E9")
        val first = send("họp online", block(nextWeek, nextWeek), stays = listOf(stay))
        send("giờ khác đi", "Bạn thích buổi nào?", stays = listOf(stay))
        val sent = requests.last().messages
        assertTrue(sent.first().content.orEmpty().contains("Đà Nẵng | "))
        assertTrue(sent.any { it.role == "assistant" && it.content.orEmpty().contains(first.slotProposal!!.options.first().start.toString()) })
    }

    @Test
    fun `no free time explains why instead of an empty card`() {
        val day = nextWeek
        val busy = Event(title = "Trại", startTime = day.atStartOfDay(), endTime = day.plusDays(1).atStartOfDay(), category = EventCategory.PLAY)
        val message = send("họp online", block(day, day), events = listOf(busy))
        assertNull(message.slotProposal)
        assertTrue(message.text, message.text.contains("đã kín"))
    }

    @Test
    fun `moving a meeting does not count the one being deleted as busy`() {
        val old = Event(title = "Họp cũ", startTime = nextWeek.atTime(9, 0), endTime = nextWeek.atTime(10, 0), category = EventCategory.MEETING)
        val message = send("dời họp cũ sang giờ khác", "Mình tìm giờ mới nhé.\n```delete_json\n[\"E1\"]\n```\n" + block(nextWeek, nextWeek), events = listOf(old))
        assertEquals(1, message.pendingDeletion.size)
        assertTrue(message.slotProposal!!.options.none { it.start < old.endTime && it.end > old.startTime })
    }

    @Test
    fun `parser fills defaults and repairs a wrong year`() {
        val r = SlotRequestParser.extract(
            "Đợi mình nhé\n```find_slots_json\n{\"title\":\"Họp\",\"mode\":\"offline\",\"place\":\"Đà Nẵng\",\"from\":\"2026-12-30\",\"to\":\"2026-01-03\",\"dayParts\":[\"MORNING\",\"x\"],\"startAfter\":\"9:00\",\"durationMinutes\":0}\n```",
            endOfYear
        )
        val request = r.request!!
        assertEquals("Đợi mình nhé", r.text)
        assertEquals(LocalDate.of(2027, 1, 3), request.to)
        assertEquals(60, request.durationMinutes)
        assertEquals(listOf(DayPart.MORNING), request.dayParts)
        assertEquals(9, request.startAfter!!.hour)
        assertFalse(request.isOnline)
        // Không ghi ngày thì tìm từ hôm nay tới Chủ Nhật
        val open = SlotRequestParser.extract("find_slots_json {\"mode\":\"online\"}", endOfYear).request!!
        assertEquals(endOfYear to LocalDate.of(2027, 1, 3), open.from to open.to)
    }

    @Test
    fun `broken request is reported and hidden from the user`() {
        val r = SlotRequestParser.extract("Đây nhé\n```find_slots_json\n{\"title\": ", endOfYear)
        assertTrue(r.hadBlock && r.request == null && r.note != null)
        assertEquals("Đây nhé", r.text)
    }

    @Test
    fun `stay context lists upcoming stays and days left this week`() {
        val stays = listOf(
            Stay("0", "Huế", LocalDateTime.parse("2026-12-01T00:00"), LocalDateTime.parse("2026-12-05T00:00"), "#0EA5E9"),
            Stay("1", "Quê", LocalDateTime.parse("2026-12-28T00:00"), LocalDateTime.parse("2026-12-31T09:00"), "#22C55E")
        )
        val text = AIScheduleContextHelper.buildStayContext(stays, endOfYear)
        assertTrue(text, text.contains("còn 4 ngày"))
        assertTrue(text, text.contains("Quê | 28/12/2026 → 09:00 31/12/2026"))
        assertFalse(text, text.contains("Huế"))
    }

    @Test
    fun `new card for the same meeting locks the older one`() {
        val first = send("họp online", block(nextWeek, nextWeek))
        val second = send("giờ khác đi", block(nextWeek, nextWeek, ",\"exclude\":[\"${first.slotProposal!!.options.first().start}\"]"))
        assertNull(vm.takeSlot(first.id, emptyList()))
        assertNotNull(vm.takeSlot(second.id, emptyList()))
    }

    @Test
    fun `both blocks for one meeting give only the choice card`() {
        val json = "\n```schedule_json\n[{\"title\":\"Họp với Bạn\",\"date\":\"$nextWeek\",\"startTime\":\"09:00\",\"endTime\":\"10:00\"}]\n```"
        val message = send("họp online", block(nextWeek, nextWeek) + json)
        assertNotNull(message.slotProposal)
        assertTrue(message.suggestedItems.isEmpty())
    }

    @Test
    fun `parser accepts loose values and an untagged block`() {
        val r = SlotRequestParser.extract(
            "```json\n{\"title\":\"Họp\",\"mode\":\"online\",\"from\":\"2026-10-01\",\"to\":\"2026-12-31\",\"durationMinutes\":\"1 tiếng 30 phút\",\"startAfter\":\"9h\",\"endBefore\":\"17h30\",\"exclude\":[\"2026-12-31 14:00\"]}\n```",
            endOfYear
        )
        val request = r.request!!
        assertEquals("", r.text)
        assertEquals(endOfYear to LocalDate.of(2026, 12, 31), request.from to request.to)
        assertEquals(90, request.durationMinutes)
        assertEquals(9 to 30, request.startAfter!!.hour to request.endBefore!!.minute)
        assertEquals(LocalDateTime.of(2026, 12, 31, 14, 0), request.exclude.single())
        fun minutes(v: String) = SlotRequestParser.extract("find_slots_json {\"durationMinutes\": $v}", endOfYear).request!!.durationMinutes
        assertEquals(listOf(90, 90, 120, 45, 60), listOf("90", "\"90 phút\"", "\"2 tiếng\"", "\"45\"", "\"tuỳ\"").map(::minutes))
    }
}
