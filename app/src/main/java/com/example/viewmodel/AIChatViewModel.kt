package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AiChatHistoryRepository
import com.example.data.entities.AiConversationEntity
import com.example.models.DEFAULT_REMINDER_OFFSET_MINS
import com.example.models.DayWeather
import com.example.models.Event
import com.example.models.MeetingSlot
import com.example.models.SlotProposal
import com.example.models.Stay
import com.example.models.ai.AISuggestedScheduleItem
import com.example.network.GeminiApiService
import com.example.network.GeminiContent
import com.example.network.GeminiGenerationConfig
import com.example.network.GeminiPart
import com.example.network.GeminiRequest
import com.example.network.GroqApiService
import com.example.network.GroqChatRequest
import com.example.network.GroqMessage
import com.example.util.AiConfigHelper
import com.example.util.AiDateParser
import com.example.util.AiErrorClassifier
import com.example.util.AiModelInfo
import com.example.util.AiProvider
import com.example.util.AIScheduleContextHelper
import com.example.util.AiWeatherContext
import com.example.util.WeatherLocationResolver
import com.example.util.SlotFinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.HttpException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.regex.Pattern

/**
 * Ordered list of models to try for one chat request: the selected model, then the other model of
 * the same provider, then the other provider's models. A provider without API keys is skipped.
 */
internal fun buildAiAttemptChain(
    selectedProvider: AiProvider,
    selectedModel: String,
    hasGeminiKeys: Boolean,
    hasGroqKeys: Boolean
): List<AiModelInfo> {
    fun usable(p: AiProvider) = if (p == AiProvider.GROQ) hasGroqKeys else hasGeminiKeys
    val other = if (selectedProvider == AiProvider.GROQ) AiProvider.GEMINI else AiProvider.GROQ
    val same = AiConfigHelper.AVAILABLE_MODELS.filter { it.provider == selectedProvider }
        .sortedByDescending { it.id == selectedModel }
    val others = AiConfigHelper.AVAILABLE_MODELS.filter { it.provider == other }
    return same.filter { usable(selectedProvider) } + others.filter { usable(other) }
}

enum class MessageRole {
    USER, MODEL
}

private const val ROLE_USER = "user"
private const val ROLE_MODEL = "model"

private fun greetingMessage() = ChatMessage(
    role = MessageRole.MODEL,
    text = "Xin chào! 👋 Tôi là trợ lý AI Lịch Trình. Tôi hỗ trợ nhiều mô hình AI siêu tốc (Groq GPT-OSS 120B, Gemini 2.5 Flash...) giúp bạn lập kế hoạch, phân bổ thời gian biểu và trực tiếp điền vào lịch! Bạn cần tôi hỗ trợ gì hôm nay?"
)

enum class DeletionStatus { PENDING, DONE, CANCELLED }

/** An event the AI proposes to delete; shown to the user for confirmation first. */
data class DeletionCandidate(val eventId: String, val title: String, val whenText: String)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isLoading: Boolean = false,
    val isError: Boolean = false,
    val suggestedItems: List<AISuggestedScheduleItem> = emptyList(),
    val pendingDeletion: List<DeletionCandidate> = emptyList(),
    val deletionStatus: DeletionStatus = DeletionStatus.PENDING,
    val slotProposal: SlotProposal? = null
) {
    /** Chữ gửi lại cho AI: kèm các giờ app đã gợi ý, vì thẻ chọn giờ không nằm trong [text]. */
    val textForModel: String
        get() = if (slotProposal == null) text else "$text\n\n${slotProposal.describeForModel()}"
}

class AIChatViewModel(
    private val geminiService: GeminiApiService = GeminiApiService.create(),
    private val groqService: GroqApiService = GroqApiService.create(),
    /** Lưu lịch sử chat trong Room; null (test) thì chỉ giữ trong RAM. */
    private val history: AiChatHistoryRepository? = null
) : ViewModel() {

    private val _messages = MutableStateFlow(listOf(greetingMessage()))
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    /** Cuộc chat đang mở. Chỉ được ghi vào DB khi có tin nhắn đầu tiên. */
    private val _conversationId = MutableStateFlow(UUID.randomUUID().toString())
    val conversationId: StateFlow<String> = _conversationId.asStateFlow()

    val conversations: StateFlow<List<AiConversationEntity>> =
        (history?.conversations ?: flowOf(emptyList()))
            .catch { e -> Log.e("AIChat", "Load conversations failed", e); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Mở một cuộc chat đã lưu. Không đổi khi AI đang trả lời (câu trả lời phải về đúng cuộc chat). */
    fun openConversation(id: String) {
        if (_isLoading.value || id == _conversationId.value) return
        viewModelScope.launch { loadConversation(id) }
    }

    private suspend fun loadConversation(id: String) {
        val idBefore = _conversationId.value
        val messagesBefore = _messages.value
        val saved = try { history?.messages(id).orEmpty() } catch (e: Exception) {
            Log.e("AIChat", "Load messages failed", e); return
        }
        // Trong lúc đọc DB người dùng đã gửi tin / đổi cuộc chat: giữ nguyên, không ghi đè
        if (_isLoading.value || _conversationId.value != idBefore || _messages.value !== messagesBefore) return
        _conversationId.value = id
        _messages.value = listOf(greetingMessage()) + saved.map {
            ChatMessage(
                id = it.id,
                role = if (it.role == ROLE_USER) MessageRole.USER else MessageRole.MODEL,
                text = it.text,
                timestamp = it.createdAt
            )
        }
        _errorMessage.value = null
    }

    fun deleteConversation(id: String) {
        if (_isLoading.value && id == _conversationId.value) return
        viewModelScope.launch {
            try { history?.deleteConversation(id) } catch (e: Exception) { Log.e("AIChat", "Delete conversation failed", e) }
            if (id == _conversationId.value) newConversation()
        }
    }

    private fun persist(conversationId: String, message: ChatMessage, titleSource: String) {
        val repo = history ?: return
        viewModelScope.launch {
            try {
                repo.appendMessage(
                    conversationId = conversationId,
                    messageId = message.id,
                    role = if (message.role == MessageRole.USER) ROLE_USER else ROLE_MODEL,
                    text = message.text,
                    createdAt = message.timestamp,
                    titleSource = titleSource
                )
            } catch (e: Exception) {
                Log.e("AIChat", "Save chat message failed", e)
            }
        }
    }

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    init {
        // Mở app: mở lại cuộc chat gần nhất (nếu người dùng chưa kịp gõ gì)
        if (history != null) {
            viewModelScope.launch {
                val latest = try { history.latestConversation() } catch (e: Exception) { null }
                if (latest != null) loadConversation(latest.id)
            }
        }
    }

    private val _activeProvider = MutableStateFlow(AiProvider.GROQ)
    val activeProvider: StateFlow<AiProvider> = _activeProvider.asStateFlow()

    private val _activeModel = MutableStateFlow(GroqApiService.MODEL_GPT_OSS_120B)
    val activeModel: StateFlow<String> = _activeModel.asStateFlow()

    private val _customApiKey = MutableStateFlow(AiConfigHelper.getEffectiveApiKey())
    val customApiKey: StateFlow<String> = _customApiKey.asStateFlow()

    /** Set by the UI: deletes events by id from the real schedule database. */
    var eventDeleter: ((Collection<String>) -> Unit)? = null

    /** User confirmed the AI's proposed deletion card: really delete those events. */
    fun confirmDeletion(messageId: String) {
        val msg = _messages.value.find { it.id == messageId } ?: return
        if (msg.deletionStatus != DeletionStatus.PENDING || msg.pendingDeletion.isEmpty()) return
        eventDeleter?.invoke(msg.pendingDeletion.map { it.eventId })
        setDeletionStatus(messageId, DeletionStatus.DONE)
    }

    fun cancelDeletion(messageId: String) {
        setDeletionStatus(messageId, DeletionStatus.CANCELLED)
    }

    private fun setDeletionStatus(messageId: String, status: DeletionStatus) {
        _messages.value = _messages.value.map {
            if (it.id == messageId) it.copy(deletionStatus = status) else it
        }
    }

    fun initConfig(context: android.content.Context) {
        val provider = AiConfigHelper.getSelectedProvider(context)
        val model = AiConfigHelper.getSelectedModel(context)
        _activeProvider.value = provider
        _activeModel.value = model
    }

    fun setProvider(provider: AiProvider, context: android.content.Context? = null) {
        _activeProvider.value = provider
        if (context != null) {
            AiConfigHelper.setSelectedProvider(context, provider)
            val currentModel = AiConfigHelper.getSelectedModel(context)
            _activeModel.value = currentModel
        } else {
            _activeModel.value = if (provider == AiProvider.GROQ) GroqApiService.MODEL_GPT_OSS_120B else GeminiApiService.MODEL_GEMINI_3_5_FLASH_LITE
        }
    }

    fun setModel(modelId: String, context: android.content.Context? = null) {
        _activeModel.value = modelId
        if (context != null) {
            AiConfigHelper.setSelectedModel(context, modelId)
        }
    }

    fun setCustomApiKey(key: String) {
        val trimmed = key.trim()
        _customApiKey.value = trimmed
        AiConfigHelper.setInMemoryKey(trimmed)
    }

    fun getEffectiveApiKey(): String {
        return if (_activeProvider.value == AiProvider.GROQ) {
            AiConfigHelper.getEffectiveGroqKey()
        } else {
            val current = _customApiKey.value.trim()
            if (current.isNotBlank()) current else AiConfigHelper.getEffectiveApiKey()
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    /** Bắt đầu cuộc chat mới; cuộc cũ vẫn còn trong danh sách. */
    fun newConversation() {
        if (_isLoading.value) return
        _conversationId.value = UUID.randomUUID().toString()
        _messages.value = listOf(greetingMessage())
        _errorMessage.value = null
    }

    fun toggleItemSelection(messageId: String, itemId: String) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == messageId) {
                val updatedItems = msg.suggestedItems.map { item ->
                    if (item.id == itemId && !item.isAdded) {
                        item.copy(isSelected = !item.isSelected)
                    } else {
                        item
                    }
                }
                msg.copy(suggestedItems = updatedItems)
            } else {
                msg
            }
        }
    }

    /** Bật/tắt chuông nhắc cho một mục trên thẻ AI đề xuất. */
    fun toggleItemReminder(messageId: String, itemId: String) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id != messageId) msg
            else msg.copy(suggestedItems = msg.suggestedItems.map { item ->
                if (item.id == itemId && !item.isAdded) item.copy(hasReminder = !item.hasReminder) else item
            })
        }
    }

    fun toggleSelectAll(messageId: String, selectAll: Boolean) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == messageId) {
                val updatedItems = msg.suggestedItems.map { item ->
                    if (!item.isAdded) {
                        item.copy(isSelected = selectAll)
                    } else {
                        item
                    }
                }
                msg.copy(suggestedItems = updatedItems)
            } else {
                msg
            }
        }
    }

    fun markItemsAsAdded(messageId: String, itemIds: Set<String>) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == messageId) {
                val updatedItems = msg.suggestedItems.map { item ->
                    if (itemIds.contains(item.id)) {
                        item.copy(isAdded = true, isSelected = false)
                    } else {
                        item
                    }
                }
                msg.copy(suggestedItems = updatedItems)
            } else {
                msg
            }
        }
    }

    fun selectSlot(messageId: String, slot: MeetingSlot) = updateSlots(messageId) {
        if (it.isOpen) it.copy(selected = slot, notice = null) else it
    }

    fun setSlotReminder(messageId: String, enabled: Boolean) = updateSlots(messageId) {
        if (it.isOpen) it.copy(hasReminder = enabled) else it
    }

    /**
     * Chốt giờ đang chọn. Kiểm tra lại với lịch hiện tại vì thẻ có thể đã hiện từ lâu;
     * trả về null (và ghi câu báo lên thẻ) nếu giờ đó không còn dùng được.
     */
    fun takeSlot(messageId: String, currentEvents: List<Event>, now: LocalDateTime = LocalDateTime.now()): AISuggestedScheduleItem? {
        val proposal = _messages.value.find { it.id == messageId }?.slotProposal ?: return null
        if (!proposal.isOpen) return null
        val slot = proposal.selected
        val clash = SlotFinder.clashWith(slot, currentEvents)
        val problem = when {
            slot.start <= now -> "Giờ này đã qua, bạn chọn giờ khác nhé."
            clash != null -> "Giờ này vừa có lịch \"${clash.title}\", bạn chọn giờ khác nhé."
            else -> null
        }
        updateSlots(messageId) { if (problem == null) it.copy(added = slot, notice = null) else it.copy(notice = problem) }
        return if (problem == null) proposal.toScheduleItem(slot) else null
    }

    private fun updateSlots(messageId: String, change: (SlotProposal) -> SlotProposal) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == messageId && msg.slotProposal != null) msg.copy(slotProposal = change(msg.slotProposal)) else msg
        }
    }

    fun sendMessage(
        userPrompt: String,
        scheduleSummary: String? = null,
        allEvents: List<Event> = emptyList(),
        context: android.content.Context? = null,
        stays: List<Stay> = emptyList(),
        weather: List<DayWeather>? = null
    ) {
        val promptText = userPrompt.trim()
        if (promptText.isEmpty() || _isLoading.value) return

        val provider = _activeProvider.value
        val modelToUse = _activeModel.value

        val rawKey = getEffectiveApiKey()
        Log.d("AIChat", "Provider: $provider, Model: $modelToUse, has key: ${rawKey.isNotBlank()}")

        if (rawKey.isBlank()) {
            if (provider == AiProvider.GROQ) {
                _errorMessage.value = "Chưa có Groq API Key. Vui lòng bấm vào biểu tượng 🔑 để nhập Groq API Key (bắt đầu bằng gsk_...) hoặc chuyển sang Gemini."
            } else {
                _errorMessage.value = "Chưa có Gemini API Key. Vui lòng bấm vào biểu tượng 🔑 để nhập Gemini API Key hoặc chuyển sang Groq."
            }
            return
        }

        val userMessage = ChatMessage(
            role = MessageRole.USER,
            text = promptText
        )

        val loadingMessage = ChatMessage(
            role = MessageRole.MODEL,
            text = "",
            isLoading = true
        )

        _messages.value = _messages.value + userMessage + loadingMessage
        _isLoading.value = true
        _errorMessage.value = null
        val conversationId = _conversationId.value
        persist(conversationId, userMessage, titleSource = promptText)

        viewModelScope.launch {
            try {
                // Hội thoại gửi kèm: các tin gần nhất trong giới hạn ký tự, lượt đầu là của người dùng
                val validMessages = ChatContextWindow.select(_messages.value)

                val today = LocalDate.now()
                val todayStr = today.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                val tomorrowStr = today.plusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))

                val dbScheduleContext = AIScheduleContextHelper.buildScheduleContext(allEvents, promptText)
                val (actionableText, refMap) = AIScheduleContextHelper.buildActionableList(allEvents)

                val providerLabel = if (provider == AiProvider.GROQ) "Groq ($modelToUse)" else "Gemini ($modelToUse)"
                val systemPrompt = buildString {
                    append("Bạn là Trợ lý AI Lịch Trình thông minh của ứng dụng My Schedule (đang vận hành trên $providerLabel).\n")
                    append("Hôm nay là: $todayStr (${today.dayOfWeek.name}). Ngày mai là: $tomorrowStr.\n")
                    append("Hãy trả lời bằng tiếng Việt lịch sự, thân thiện, rõ ràng, đưa ra lời khuyên tối ưu năng suất và phân bổ thời gian hợp lý.\n\n")

                    append("QUY TẮC CỐT LÕI VỀ TRUY VẤN VÀ CƠ SỞ DỮ LIỆU LỊCH TRÌNH:\n")
                    append("1. BẠN ĐÃ ĐƯỢC TÍCH HỢP TRỰC TIẾP VỚI CƠ SỞ DỮ LIỆU SQLite/Room CỦA NGƯỜI DÙNG.\n")
                    append("2. Toàn bộ các sự kiện, lịch trình (quá khứ, tuần trước, tuần này, tương lai) và bảng số liệu thống kê tổng hợp đã được trích xuất trực tiếp từ cơ sở dữ liệu và cung cấp đầy đủ trong phần [CƠ SỞ DỮ LIỆU LỊCH TRÌNH VÀ SỰ KIỆN CỦA NGƯỜI DÙNG] bên dưới.\n")
                    append("3. TUYỆT ĐỐI KHÔNG BAO GIỜ nói 'Tôi không có quyền truy cập cơ sở dữ liệu', 'Tôi là trợ lý AI không xem được dữ liệu cá nhân', hay yêu cầu người dùng dán/copy danh sách sự kiện vào đây.\n")
                    append("4. Khi người dùng hỏi bất kỳ câu hỏi nào về lịch trình (ví dụ: 'trong tuần và tuần trước mình có tổng cộng bao nhiêu buổi học', 'tuần này có bao nhiêu việc chưa xong', 'hôm qua mình làm gì', 'ngày mai có lịch gì'...):\n")
                    append("   - Hãy trực tiếp tra cứu từ [CƠ SỞ DỮ LIỆU LỊCH TRÌNH VÀ SỰ KIỆN CỦA NGƯỜI DÙNG] bên dưới.\n")
                    append("   - Nêu số lượng chính xác, liệt kê chi tiết từng buổi học / sự kiện (kèm ngày, thứ, khung giờ và trạng thái hoàn thành).\n")
                    append("   - Trả lời đầy đủ, tự tin, thân thiện và chính xác tuyệt đối theo dữ liệu thực tế.\n\n")

                    append("ĐẶC BIỆT QUAN TRỌNG VỀ TÍNH NĂNG TỰ ĐỘNG LÊN LỊCH TRÌNH VÀ BÓC TÁCH CÔNG VIỆC:\n")
                    append("Khi người dùng đưa vào một danh sách các môn học, buổi học, công việc, đồ án hoặc kế hoạch dài hạn (kể cả 20, 30, 50 sự kiện kéo dài cả tháng):\n\n")
                    append("NGUYÊN TẮC BẮT BUỘC:\n")
                    append("1. BẠN BẮT BUỘC PHẢI LÊN LỊCH ĐẦY ĐỦ 100% TẤT CẢ CÁC SỰ KIỆN TỪ ĐẦU ĐẾN CUỐI. TUYỆT ĐỐI KHÔNG ĐƯỢC TỰ Ý DỪNG Ở TUẦN ĐẦU TIÊN! TUYỆT ĐỐI KHÔNG ĐƯỢC BỎ BỚT BẤT KỲ MÔN NÀO!\n")
                    append("2. TUYỆT ĐỐI KHÔNG BAO GIỜ viết những câu bào chữa như '(Lưu ý: Do giới hạn hiển thị, mình chỉ nhập tuần đầu tiên...)' hay yêu cầu người dùng yêu cầu tiếp tuần sau. Hệ thống có khả năng nạp không giới hạn số lượng sự kiện trong một lần, hãy trả về toàn bộ tất cả các tuần (từ ngày đầu đến ngày cuối cùng người dùng cung cấp) trong CÙNG MỘT KHỐI JSON DUY NHẤT.\n")
                    append("3. TUYỆT ĐỐI KHÔNG IN MÃ JSON THÔ HAY CÁC DÒNG CẤU TRÚC JSON (như {\"title\": ...}) RA NỘI DUNG TRÒ CHUYỆN. Người dùng không muốn nhìn thấy văn bản JSON thô. Ứng dụng đã có sẵn giao diện thẻ sự kiện tích chọn riêng rất đẹp.\n")
                    append("   Vì vậy, trong phần văn bản trả lời, bạn CHỈ CẦN đưa ra lời chào và nhận xét/động viên ngắn gọn (1-2 câu). Sau đó, đặt TOÀN BỘ mảng dữ liệu sự kiện vào trong đúng MỘT khối duy nhất dạng:\n")
                    append("```schedule_json\n")
                    append("[\n")
                    append("  {\n")
                    append("    \"title\": \"Tên môn học hoặc công việc ngắn gọn\",\n")
                    append("    \"date\": \"2026-11-02\",\n")
                    append("    \"startTime\": \"09:15\",\n")
                    append("    \"endTime\": \"11:15\",\n")
                    append("    \"category\": \"STUDY\",\n")
                    append("    \"reminderNote\": \"Phòng học, địa điểm hoặc ghi chú nếu có\",\n")
                    append("    \"important\": false\n")
                    append("  }\n")
                    append("]\n")
                    append("```\n")
                    append("- Hai trường KHÔNG bắt buộc, chỉ thêm khi biết rõ từ lời người dùng, không rõ thì bỏ hẳn trường đó, không hỏi lại:\n")
                    append("  \"place\": tỉnh/thành hoặc nhà (quê...) nơi việc diễn ra, suy từ lời người dùng và địa điểm (Cầu Rồng là \"Đà Nẵng\"). KHÔNG lấy từ [NƠI Ở CỦA NGƯỜI DÙNG], KHÔNG đoán.\n")
                    append("  \"meeting\": \"in_person\" nếu phải tới tận nơi; \"online\" chỉ khi người dùng nói online, gọi điện hay họp từ xa. Danh sách nhiều buổi học hoặc công việc thì bỏ trường này.\n")
                    append("- Trường \"important\": đặt true CHỈ khi người dùng nói rõ sự kiện đó quan trọng/cần nhắc nổi bật (ví dụ thi, họp quan trọng); mặc định false.\n")
                    append("- Trường \"remind\" (không bắt buộc): đặt true CHỈ khi người dùng nhờ nhắc hoặc báo chuông cho việc đó. Không thì bỏ trường này và đừng nói là sẽ nhắc; người dùng tự bật chuông trên thẻ.\n")
                    append("\nQUY TẮC XÓA / SỬA / THAY THẾ / DỜI LỊCH (RẤT QUAN TRỌNG):\n")
                    append("- Bạn không trực tiếp sửa cơ sở dữ liệu, nhưng bạn ĐỀ XUẤT các sự kiện cần xóa; ứng dụng sẽ hiện thẻ xác nhận và chỉ xóa khi người dùng bấm xác nhận.\n")
                    append("- Khi người dùng muốn xóa/sửa/thay/dời lịch: hãy HIỂU NGỮ CẢNH toàn bộ cuộc trò chuyện (không dựa vào một từ khóa), rồi xác định CHÍNH XÁC những sự kiện người dùng đang nói tới trong [DANH SÁCH SỰ KIỆN CÓ THỂ THAO TÁC].\n")
                    append("- Đề xuất xóa bằng đúng MỘT khối chứa mảng MÃ sự kiện (E1, E2...) trong danh sách đó:\n")
                    append("```delete_json\n[\"E3\", \"E7\"]\n```\n")
                    append("  Trong văn bản, nói ngắn gọn bạn định xóa những lịch nào và vì sao. TUYỆT ĐỐI KHÔNG nói 'đã xóa' (vì chưa xóa cho tới khi người dùng xác nhận).\n")
                    append("- Chỉ chọn những sự kiện thật sự khớp ý người dùng, KHÔNG xóa dư. Chỉ xóa 'tất cả/hết' khi người dùng nói rõ phạm vi đó.\n")
                    append("- Nếu mơ hồ (có nhiều lịch có thể khớp, hoặc không tìm thấy lịch nào phù hợp): KHÔNG xuất khối delete_json, hãy hỏi lại người dùng để làm rõ.\n")
                    append("- Sửa/thay thế/dời lịch = xóa lịch cũ (delete_json) + thêm lịch mới (schedule_json) trong CÙNG một câu trả lời; nếu chưa nêu giờ mới thì thay schedule_json bằng find_slots_json. Chỉ đưa vào schedule_json những lịch MỚI cần thêm, không lặp lại các lịch đã có.\n")
                    append("- Chỉ dùng mã E# của danh sách trong lượt này; các mã nhắc trong tin nhắn trước đã cũ, không được dùng lại. Không bịa mã.\n")
                    append("4. Ngày không ghi năm ('02/11', 'Thứ 2 (02/11)'...): khi thêm lịch, chọn năm để ngày đó nằm gần hôm nay hoặc sắp tới, không lấy ngày đã qua lâu. Ví dụ hôm nay $todayStr thì '03/01' là '${AiDateParser.withoutYear(3, 1, today)}' và '${today.format(DateTimeFormatter.ofPattern("dd/MM"))}' là '$todayStr'. Có ghi thứ thì chọn năm khớp với thứ đó. Luôn viết ngày dạng 'yyyy-MM-dd'.\n")
                    append("5. Trường 'category' chỉ nhận 1 trong 4 giá trị: 'STUDY' (Học tập/Đồ án), 'WORK' (Công việc), 'PLAY' (Giải trí/Thể thao), 'MEETING' (Họp hành).\n\n")

                    append(SlotRequestParser.PROMPT)
                    append("\n")
                    // Nơi ở chỉ gửi khi cuộc chat cần tới (user chốt 2026-12-30)
                    // 4 tin: đủ cho "xếp buổi họp" → "buổi chiều" → "1 tiếng" → "giờ khác đi"
                    val recentQuestions = validMessages.filter { it.role == MessageRole.USER }.takeLast(4).map { it.text }.ifEmpty { listOf(promptText) }
                    append(AIScheduleContextHelper.buildStayContext(stays.takeIf { AIScheduleContextHelper.needsStays(recentQuestions, it) }, today))
                    append("\n")
                    if (AiWeatherContext.isNeeded(recentQuestions)) {
                        append(AiWeatherContext.build(weather, atDevice = context?.let(WeatherLocationResolver::isForecastLocated) == true))
                    } else {
                        append(AiWeatherContext.NOT_SENT)
                    }
                    append("\n")
                    append(dbScheduleContext)
                    append("\n")
                    append(actionableText)
                    append("\n")
                    if (!scheduleSummary.isNullOrBlank()) {
                        append("\nThông tin tóm tắt bổ sung: $scheduleSummary\n")
                    }
                }

                var rawReplyText: String = ""
                var failoverNote: String? = null

                // Request bodies are provider-specific but model-independent: build them once.
                val groqMessages = mutableListOf<GroqMessage>()
                groqMessages.add(GroqMessage(role = "system", content = systemPrompt))
                validMessages.forEach { msg ->
                    groqMessages.add(
                        GroqMessage(
                            role = if (msg.role == MessageRole.USER) "user" else "assistant",
                            content = msg.textForModel
                        )
                    )
                }
                if (validMessages.isEmpty()) {
                    groqMessages.add(GroqMessage(role = "user", content = promptText))
                }

                val geminiContents = if (validMessages.isNotEmpty()) {
                    validMessages.map { msg ->
                        GeminiContent(
                            role = if (msg.role == MessageRole.USER) "user" else "model",
                            parts = listOf(GeminiPart(text = msg.textForModel))
                        )
                    }
                } else {
                    listOf(GeminiContent(role = "user", parts = listOf(GeminiPart(text = promptText))))
                }
                val geminiRequest = GeminiRequest(
                    contents = geminiContents,
                    systemInstruction = GeminiContent(parts = listOf(GeminiPart(text = systemPrompt))),
                    generationConfig = GeminiGenerationConfig(
                        temperature = 0.7f,
                        topP = 0.95f,
                        topK = 40,
                        maxOutputTokens = 8192
                    )
                )

                // Order: selected model -> other model of the same provider -> other provider's models.
                // Each model tries all of its provider's keys (key rotation) before we move on.
                val attempts = buildAiAttemptChain(
                    selectedProvider = provider,
                    selectedModel = modelToUse,
                    hasGeminiKeys = AiConfigHelper.getAllConfiguredKeys(context).isNotEmpty(),
                    hasGroqKeys = AiConfigHelper.getAllConfiguredGroqKeys(context).isNotEmpty()
                )

                var firstError: Exception? = null
                var succeeded = false
                for (attempt in attempts) {
                    try {
                        rawReplyText = withContext(Dispatchers.IO) {
                            if (attempt.provider == AiProvider.GROQ) {
                                val groqRequest = GroqChatRequest(
                                    model = attempt.id,
                                    messages = groqMessages,
                                    temperature = 0.7f,
                                    maxTokens = 8192
                                )
                                val response = AiConfigHelper.executeGroqWithKeyRotation(context) { keyToUse ->
                                    groqService.chatCompletion(
                                        authorization = "Bearer $keyToUse",
                                        request = groqRequest
                                    )
                                }
                                response.choices?.firstOrNull()?.message?.content
                                    ?: "Không nhận được phản hồi từ Groq. Vui lòng thử lại."
                            } else {
                                val response = AiConfigHelper.executeWithKeyRotation(context) { keyToUse ->
                                    geminiService.generateContent(
                                        model = attempt.id,
                                        apiKey = keyToUse,
                                        request = geminiRequest
                                    )
                                }
                                // A reply can be split across several parts (and may include "thought" parts):
                                // join every visible text part instead of keeping only the first one.
                                val candidate = response.candidates?.firstOrNull()
                                Log.d("AIChat", "Gemini finishReason=${candidate?.finishReason}, parts=${candidate?.content?.parts?.size}")
                                candidate?.content?.parts
                                    ?.filter { it.thought != true }
                                    ?.mapNotNull { it.text }
                                    ?.joinToString("")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Không nhận được phản hồi từ AI. Vui lòng thử lại."
                            }
                        }
                        if (attempt.provider != provider || attempt.id != modelToUse) {
                            val reason = (firstError as? HttpException)?.let { AiErrorClassifier.describe(it, provider, withServerMessage = false) }
                                ?: "Model bạn chọn gặp lỗi."
                            failoverNote = "\n\n*(⚡ Chú thích: hệ thống đã tự động chuyển sang ${attempt.displayName}. $reason)*"
                        }
                        succeeded = true
                        break
                    } catch (e: java.io.IOException) {
                        // No connectivity: every other model would fail the same way.
                        throw e
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("AIChat", "${attempt.provider}/${attempt.id} failed: ${e.message}. Trying next model...")
                        // Keep the ORIGINAL error so the user sees the real cause if everything fails.
                        if (firstError == null) firstError = e
                    }
                }
                if (!succeeded) throw firstError ?: IllegalStateException("Không có model AI nào khả dụng.")

                // Parse structured schedule items if present
                val deletion = AiProposalChecker.extractDeletions(rawReplyText, refMap, allEvents)
                val toDelete = deletion.candidates.map { it.eventId }.toSet()
                val deletedEvents = allEvents.filter { it.id in toDelete }
                val slots = SlotRequestParser.extract(deletion.text, today)
                // Dời lịch: giờ cũ không còn tính là bận, nhưng cũng không gợi ý lại chính giờ đó
                val slotRequest = slots.request?.let { r ->
                    r.copy(exclude = r.exclude + deletedEvents.map { it.startTime })
                }
                val (cleanText, parsedItems) = parseAiResponse(
                    slots.text, promptText, allowFallback = !deletion.hadBlock && !slots.hadBlock
                )
                // Mục "thêm" đi kèm "xóa" (sửa/dời): lịch sắp xóa không tính là trùng/đụng giờ
                val suggestedItems = AiProposalChecker.annotate(
                    // AI gửi cả hai khối cho cùng một buổi: chỉ giữ thẻ chọn giờ
                    AiProposalChecker.carryReminders(
                        parsedItems.filter { slotRequest == null || !it.title.equals(slotRequest.title, ignoreCase = true) }, deletedEvents
                    ),
                    allEvents, toDelete, stays
                )
                val slotSearch = slotRequest?.let {
                    SlotFinder.find(it, allEvents.filter { ev -> ev.id !in toDelete }, stays, LocalDateTime.now())
                }
                val slotProposal = slotSearch?.best?.let { best ->
                    // Chuông: người dùng nhờ nhắc, đã bật trên thẻ trước của cùng buổi này, hoặc đã đặt ở lịch đang dời
                    val previous = _messages.value.mapNotNull { it.slotProposal }
                        .lastOrNull { it.isOpen && it.request.title.equals(slotRequest.title, ignoreCase = true) }
                    val proposal = SlotProposal(
                        slotRequest, slotSearch.options, best,
                        hasReminder = slotRequest.remind || previous?.hasReminder == true,
                        reminderOffsetMins = previous?.reminderOffsetMins ?: DEFAULT_REMINDER_OFFSET_MINS,
                        isImportant = previous?.isImportant == true
                    )
                    val moved = AiProposalChecker.carryReminders(listOf(proposal.toScheduleItem(best)), deletedEvents).single()
                    proposal.copy(
                        hasReminder = moved.hasReminder, reminderOffsetMins = moved.reminderOffsetMins, isImportant = moved.isImportant
                    )
                }
                val slotNote = slots.note ?: slotSearch?.emptyReason
                val intro = when {
                    slots.text.isNotBlank() || !slots.hadBlock -> cleanText
                    slotProposal != null -> "Mình đã đối chiếu lịch và nơi ở của bạn. Bạn chọn một giờ bên dưới nhé."
                    else -> ""
                }
                val finalText = listOfNotNull(intro.ifBlank { null }, slotNote).joinToString("\n\n") +
                    (deletion.note?.let { "\n\n$it" } ?: "") +
                    (failoverNote ?: "")

                val reply = ChatMessage(
                    role = MessageRole.MODEL,
                    text = finalText,
                    suggestedItems = suggestedItems,
                    pendingDeletion = deletion.candidates,
                    slotProposal = slotProposal
                )
                _messages.value = _messages.value.filter { !it.isLoading }.map { old ->
                    val sameMeeting = slotProposal != null &&
                        old.slotProposal?.request?.title.equals(slotProposal.request.title, ignoreCase = true)
                    if (sameMeeting) old.copy(slotProposal = old.slotProposal?.copy(replaced = true)) else old
                } + reply
                // Chỉ lưu câu trả lời thật của AI (chỉ phần chữ); câu dự phòng khi AI lỗi không lưu
                if (reply.text.isNotBlank()) {
                    // Thẻ không được lưu, nên ghi các giờ đã gợi ý vào chữ để mở lại vẫn đọc được
                    val savedText = if (slotProposal == null) reply.text
                    else reply.text + "\n\nCác giờ đã gợi ý:\n" + slotProposal.options.joinToString("\n") { "• ${it.label}" }
                    persist(conversationId, reply.copy(text = savedText), titleSource = promptText)
                }
            } catch (e: Exception) {
                Log.e("AIChat", "Error calling AI API", e)
                var errorDesc = "Lỗi kết nối AI: ${e.localizedMessage ?: "Vui lòng thử lại"}"

                if (e is HttpException) {
                    errorDesc = AiErrorClassifier.describe(e, provider)
                } else if (e.message?.contains("Unable to resolve host", ignoreCase = true) == true) {
                    errorDesc = "Không có kết nối mạng. Vui lòng kiểm tra lại Internet."
                }

                // If query is about database metrics or study sessions, provide accurate direct local answer immediately
                val directLocalAnswer = AIScheduleContextHelper.answerDirectLocally(promptText, allEvents)
                if (directLocalAnswer != null) {
                    _messages.value = _messages.value.filter { !it.isLoading } + ChatMessage(
                        role = MessageRole.MODEL,
                        text = "$directLocalAnswer\n\n*(Thông tin được trích xuất trực tiếp từ cơ sở dữ liệu nội bộ)*"
                    )
                    return@launch
                }

                // If the user pasted an explicit schedule ("Thứ 2 (02/11) - Môn — 09:15–11:15"), read it
                // locally so it still works while the AI is down.
                val pastedItems = AiProposalChecker.annotate(parsePastedSchedule(promptText), allEvents, stays = stays)
                if (pastedItems.isNotEmpty()) {
                    _messages.value = _messages.value.filter { !it.isLoading } + ChatMessage(
                        role = MessageRole.MODEL,
                        text = "AI đang không phản hồi được, nên mình đã đọc trực tiếp danh sách bạn gửi: tìm thấy ${pastedItems.size} buổi. Bạn kiểm tra, tích chọn và nhấn 'AI thêm vào lịch trình' để lưu nhé!\n\n*(Lưu ý: $errorDesc)*",
                        suggestedItems = pastedItems
                    )
                    _errorMessage.value = errorDesc
                    return@launch
                }

                // If error occurs on a schedule planning prompt, provide smart local suggestions so user can still test adding
                // Lịch mẫu do app tự tạo (không phải AI đề xuất): gắn nhãn và KHÔNG tick sẵn
                val fallbackItems = AiProposalChecker.annotate(
                    generateFallbackSchedule(promptText).map {
                        it.copy(isSelected = false, warnings = it.warnings + "Lịch mẫu do app tạo sẵn khi AI lỗi, không phải AI đề xuất")
                    },
                    allEvents
                )
                val isPlanningPrompt = promptText.contains("phân bổ", ignoreCase = true) ||
                        promptText.contains("lịch", ignoreCase = true) ||
                        promptText.contains("kế hoạch", ignoreCase = true) ||
                        promptText.contains("thời gian", ignoreCase = true)

                if (isPlanningPrompt && fallbackItems.isNotEmpty()) {
                    val helpfulText = "AI đang không phản hồi được, nên bên dưới chỉ là khung lịch MẪU do app tạo sẵn (không phải AI đề xuất, chưa tích chọn). Nếu muốn dùng, bạn tự tích những mục phù hợp rồi nhấn 'AI thêm vào lịch trình'."
                    _messages.value = _messages.value.filter { !it.isLoading } + ChatMessage(
                        role = MessageRole.MODEL,
                        text = "$helpfulText\n\n*(Lưu ý: $errorDesc)*",
                        suggestedItems = fallbackItems
                    )
                } else {
                    _messages.value = _messages.value.filter { !it.isLoading } + ChatMessage(
                        role = MessageRole.MODEL,
                        text = "⚠️ $errorDesc",
                        isError = true
                    )
                }
                _errorMessage.value = errorDesc
            } finally {
                _isLoading.value = false
            }
        }
    }

    internal fun parseAiResponse(
        rawText: String,
        userPrompt: String,
        allowFallback: Boolean = true
    ): Pair<String, List<AISuggestedScheduleItem>> {
        val suggestedList = mutableListOf<AISuggestedScheduleItem>()
        var cleanedText = rawText

        // 1. Try to match ```schedule_json [...] ``` or ```json [...] ``` or raw [...]
        val jsonPattern = Pattern.compile("```(?:schedule_json|json)?\\s*(\\[[\\s\\S]*?\\])\\s*```", Pattern.CASE_INSENSITIVE)
        val matcher = jsonPattern.matcher(rawText)

        var jsonArrayStr: String? = null
        if (matcher.find()) {
            jsonArrayStr = matcher.group(1)
            cleanedText = matcher.replaceAll("").trim()
        } else {
            // Check for raw JSON array if markdown backticks were omitted (or the reply was truncated
            // before the closing "]" / closing fence)
            val startIdx = rawText.indexOf('[')
            val lastBracket = rawText.lastIndexOf(']')
            val endIdx = if (lastBracket > startIdx) lastBracket else rawText.lastIndexOf('}')
            if (startIdx != -1 && endIdx != -1 && endIdx > startIdx) {
                val candidate = rawText.substring(startIdx, endIdx + 1).let {
                    if (it.trimEnd().endsWith("]")) it else "$it]"
                }
                if (candidate.contains("\"title\"") && (candidate.contains("\"startTime\"") || candidate.contains("\"date\""))) {
                    jsonArrayStr = candidate
                    cleanedText = (rawText.substring(0, startIdx) + rawText.substring(minOf(endIdx + 1, rawText.length))).trim()
                }
            }
        }

        if (jsonArrayStr != null) {
            val jsonArr = try {
                JSONArray(jsonArrayStr)
            } catch (e: Exception) {
                // Attempt auto-repair for truncated JSON: find the last completed object `}`
                val lastBrace = jsonArrayStr.lastIndexOf('}')
                if (lastBrace != -1) {
                    try {
                        val repaired = jsonArrayStr.substring(0, lastBrace + 1) + "]"
                        JSONArray(repaired)
                    } catch (_: Exception) {
                        null
                    }
                } else null
            }

            if (jsonArr != null) {
                val defaultDate = if (userPrompt.contains("mai", ignoreCase = true) || userPrompt.contains("ngày mai", ignoreCase = true)) {
                    LocalDate.now().plusDays(1)
                } else {
                    LocalDate.now()
                }

                for (i in 0 until jsonArr.length()) {
                    val obj = jsonArr.optJSONObject(i) ?: continue
                    val warnings = mutableListOf<String>()
                    val rawTitle = obj.optString("title", "").trim()
                    val title = rawTitle.ifBlank {
                        warnings.add("AI không ghi tên, tạm đặt \"Công việc ${i + 1}\"")
                        "Công việc ${i + 1}"
                    }

                    val dateStr = obj.optString("date", "").trim()
                    val parsedDate = AiDateParser.parse(dateStr, LocalDate.now()) ?: defaultDate.also {
                        warnings.add(
                            if (dateStr.isBlank()) "AI không ghi ngày, tạm dùng ${it.format(DateTimeFormatter.ofPattern("dd/MM"))}"
                            else "Không đọc được ngày \"$dateStr\", tạm dùng ${it.format(DateTimeFormatter.ofPattern("dd/MM"))}"
                        )
                    }

                    val startFallback = LocalTime.of((8 + i * 2) % 24, 0)
                    val parsedStartTime = parseTimeOrNull(obj.optString("startTime", "")) ?: startFallback.also {
                        warnings.add("Không đọc được giờ bắt đầu, tạm dùng ${it.format(DateTimeFormatter.ofPattern("HH:mm"))}")
                    }
                    val parsedEndTime = parseTimeOrNull(obj.optString("endTime", "")) ?: parsedStartTime.plusMinutes(60).also {
                        warnings.add("Không đọc được giờ kết thúc, tạm dùng ${it.format(DateTimeFormatter.ofPattern("HH:mm"))}")
                    }
                    if (!parsedEndTime.isAfter(parsedStartTime)) {
                        warnings.add("Giờ kết thúc không sau giờ bắt đầu, sẽ lưu thành 1 giờ")
                    }

                    val category = obj.optString("category", "STUDY")
                    val reminderNote = obj.optString("reminderNote", "Gợi ý bởi My Schedule AI")
                    val important = obj.optBoolean("important", false)
                    val rawPlace = if (obj.isNull("place")) "" else obj.optString("place", "").replace(Regex("\\s+"), " ").trim()
                    val place = rawPlace.takeUnless { it.lowercase() in NOT_A_PLACE }.orEmpty()
                    val isOnline = when (obj.optString("meeting", "").trim().lowercase()) {
                        "online" -> true
                        "in_person", "offline" -> false
                        else -> if (rawPlace.equals("online", ignoreCase = true)) true else null
                    }

                    suggestedList.add(
                        AISuggestedScheduleItem(
                            title = title,
                            date = parsedDate,
                            startTime = parsedStartTime,
                            endTime = parsedEndTime,
                            categoryType = category,
                            reminderNote = reminderNote,
                            isImportant = important,
                            hasReminder = important || obj.optBoolean("remind", false),
                            isSelected = true,
                            isAdded = false,
                            place = place,
                            isOnline = isOnline,
                            warnings = warnings
                        )
                    )
                }
            }
        }

        // 2. Fallback: If no JSON code block but user requested schedule and text has time patterns
        if (suggestedList.isEmpty() && allowFallback) {
            val isPlanningPrompt = userPrompt.contains("phân bổ", ignoreCase = true) ||
                    userPrompt.contains("lịch", ignoreCase = true) ||
                    userPrompt.contains("kế hoạch", ignoreCase = true) ||
                    userPrompt.contains("thời gian biểu", ignoreCase = true) ||
                    userPrompt.contains("thể dục", ignoreCase = true) ||
                    userPrompt.contains("thêm", ignoreCase = true) ||
                    userPrompt.contains("việc", ignoreCase = true) ||
                    userPrompt.contains("task", ignoreCase = true) ||
                    userPrompt.contains("danh sách", ignoreCase = true) ||
                    userPrompt.contains("list", ignoreCase = true)

            if (isPlanningPrompt) {
                // Chỉ trích từ chính câu trả lời của AI; không tự bịa lịch mẫu khi AI đã trả lời
                // (lịch mẫu chỉ dùng khi AI lỗi, xem nhánh catch của sendMessage).
                suggestedList.addAll(extractTimesFromText(rawText, userPrompt))
            }
        }

        // Clean up any remaining JSON tags, backticks or boilerplate disclaimers from the text
        cleanedText = cleanedText
            .replace("schedule_json", "", ignoreCase = true)
            .replace("```", "")
            .replace(Regex("(?i)\\(?\\s*Lưu ý:?\\s*Do giới hạn hiển thị[\\s\\S]*?\\)?"), "")
            .replace(Regex("(?i)Dưới đây là danh sách các sự kiện đã được cập nhật[\\s\\S]*?:?"), "")
            .replace(Regex("\\[\\s*\\{[\\s\\S]*?\\}\\s*\\]"), "")
            .trim()

        val finalText = if (suggestedList.isNotEmpty()) {
            if (cleanedText.isBlank() || cleanedText.length < 15) {
                "Tôi đã lên lịch trình chi tiết cho tất cả ${suggestedList.size} sự kiện/buổi học của bạn bên dưới. Bạn có thể kiểm tra từng sự kiện, tích chọn và nhấn nút 'AI thêm vào lịch trình' để lưu ngay vào ứng dụng nhé!"
            } else {
                cleanedText
            }
        } else {
            cleanedText.ifBlank { "Dưới đây là thông tin lịch trình cho bạn:" }
        }

        return Pair(finalText, suggestedList)
    }

    /** AI đôi khi ghi chữ này thay vì bỏ trống `place`. */
    private val NOT_A_PLACE = setOf("online", "không rõ", "chưa rõ", "unknown", "unclear", "none", "null", "n/a")

    /** Đọc "HH:mm"; null nếu không đọc được (để caller biết mà cảnh báo thay vì im lặng dùng mặc định). */
    private fun parseTimeOrNull(timeStr: String): LocalTime? {
        return try {
            val parts = timeStr.trim().split(":")
            if (parts.size >= 2) {
                val hour = parts[0].filter { it.isDigit() }.toInt()
                val minute = parts[1].filter { it.isDigit() }.toInt()
                LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            } else null
        } catch (e: Exception) {
            null
        }
    }

    private fun parseTime(timeStr: String, defaultTime: LocalTime): LocalTime =
        parseTimeOrNull(timeStr) ?: defaultTime

    private fun extractTimesFromText(text: String, userPrompt: String): List<AISuggestedScheduleItem> {
        val list = mutableListOf<AISuggestedScheduleItem>()
        val defaultDate = if (userPrompt.contains("mai", ignoreCase = true)) LocalDate.now().plusDays(1) else LocalDate.now()

        // Match patterns like: "08:00 - 09:30: Học lập trình" or "- 14:00 - 16:00 Tập thể dục" or "1. Học Toán 8h-10h"
        val linePattern = Pattern.compile("(\\d{1,2}(?::\\d{2}|h\\d{0,2}))\\s*(?:-|–|đến|to)\\s*(\\d{1,2}(?::\\d{2}|h\\d{0,2}))[:\\s-]*(.+)", Pattern.CASE_INSENSITIVE)
        val lines = text.split("\n")

        for (line in lines) {
            // AI đang hỏi lại ("buổi sáng (8h-12h) hay chiều?"): không phải lịch đề xuất
            if (line.contains("?")) continue
            val matcher = linePattern.matcher(line.trim())
            if (matcher.find()) {
                if (matcher.group(3).orEmpty().first() in "()") continue
                val startStr = matcher.group(1)?.replace("h", ":") ?: "08:00"
                val endStr = matcher.group(2)?.replace("h", ":") ?: "09:00"
                var titleStr = matcher.group(3)?.trim() ?: "Hoạt động"
                titleStr = titleStr.removePrefix("•").removePrefix("-").removePrefix("*").trim()

                if (titleStr.isNotBlank()) {
                    val category = when {
                        titleStr.contains("học", ignoreCase = true) || titleStr.contains("đọc", ignoreCase = true) -> "STUDY"
                        titleStr.contains("tập", ignoreCase = true) || titleStr.contains("gym", ignoreCase = true) || titleStr.contains("chạy", ignoreCase = true) || titleStr.contains("chơi", ignoreCase = true) -> "PLAY"
                        titleStr.contains("họp", ignoreCase = true) -> "MEETING"
                        else -> "WORK"
                    }

                    list.add(
                        AISuggestedScheduleItem(
                            title = titleStr.take(50),
                            date = defaultDate,
                            startTime = parseTime(startStr, LocalTime.of(8, 0)),
                            endTime = parseTime(endStr, LocalTime.of(9, 30)),
                            categoryType = category,
                            reminderNote = "Đề xuất bởi AI",
                            isSelected = true,
                            isAdded = false,
                            warnings = listOf("AI không ghi ngày, tạm dùng ${defaultDate.format(DateTimeFormatter.ofPattern("dd/MM"))}")
                        )
                    )
                }
            }
        }
        return list.take(100)
    }

    /**
     * Parses a schedule the user typed/pasted themselves, e.g.
     *   Thứ 2 (02/11)
     *   - Hệ Phân Tán (J2EE, .NET), P. 506, 78A Phan Văn Trị — 09:15–11:15.
     * Day headers set the date; item lines give "title[, location] — start–end".
     */
    internal fun parsePastedSchedule(text: String, today: LocalDate = LocalDate.now()): List<AISuggestedScheduleItem> {
        val headerRegex = Regex("""^\s*(?:thứ\s*\d|chủ\s*nhật|cn)\b.*?\((\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\)""", RegexOption.IGNORE_CASE)
        val itemRegex = Regex("""^\s*[-•*]\s*(.+?)\s+[—–-]\s+(\d{1,2}[:h]\d{2})\s*[—–-]\s*(\d{1,2}[:h]\d{2})""")

        val items = mutableListOf<AISuggestedScheduleItem>()
        var currentDate: LocalDate? = null

        for (line in text.lines()) {
            headerRegex.find(line)?.let { m ->
                val day = m.groupValues[1].toInt()
                val month = m.groupValues[2].toInt()
                val year = m.groupValues[3]
                currentDate = if (year.isEmpty()) AiDateParser.withoutYear(day, month, today, AiDateParser.weekdayIn(line))
                else AiDateParser.parse("$day/$month/$year", today)
                return@let
            } ?: run {
                val date = currentDate ?: return@run
                val m = itemRegex.find(line) ?: return@run
                val (rawTitle, startStr, endStr) = m.destructured

                // Split "title, location" at the first comma that is not inside parentheses.
                var depth = 0
                var splitAt = -1
                for ((i, c) in rawTitle.withIndex()) {
                    when (c) {
                        '(' -> depth++
                        ')' -> if (depth > 0) depth--
                        ',' -> if (depth == 0 && splitAt < 0) splitAt = i
                    }
                }
                val title = (if (splitAt >= 0) rawTitle.substring(0, splitAt) else rawTitle).trim()
                val location = if (splitAt >= 0) rawTitle.substring(splitAt + 1).trim() else ""

                val start = parseTime(startStr.replace('h', ':'), LocalTime.of(8, 0))
                val end = parseTime(endStr.replace('h', ':'), start.plusMinutes(60))
                val category = when {
                    title.contains("họp", ignoreCase = true) -> "MEETING"
                    title.contains("gym", ignoreCase = true) || title.contains("thể dục", ignoreCase = true) -> "PLAY"
                    else -> "STUDY"
                }

                items.add(
                    AISuggestedScheduleItem(
                        title = title,
                        date = date,
                        startTime = start,
                        endTime = end,
                        categoryType = category,
                        reminderNote = location.ifBlank { "Nhập từ danh sách bạn gửi" },
                        isSelected = true,
                        isAdded = false
                    )
                )
            }
        }
        return items
    }

    private fun generateFallbackSchedule(userPrompt: String): List<AISuggestedScheduleItem> {
        val targetDate = if (userPrompt.contains("mai", ignoreCase = true)) LocalDate.now().plusDays(1) else LocalDate.now()
        val q = userPrompt.lowercase()

        return when {
            q.contains("thể dục") || q.contains("gym") || q.contains("chạy") -> {
                listOf(
                    AISuggestedScheduleItem(
                        title = "Khởi động & Chạy bộ nhẹ nhàng",
                        date = targetDate,
                        startTime = LocalTime.of(6, 0),
                        endTime = LocalTime.of(6, 45),
                        categoryType = "PLAY",
                        reminderNote = "Mang theo nước uống và khởi động kỹ"
                    ),
                    AISuggestedScheduleItem(
                        title = "Tập thể hình / Gym buổi chiều",
                        date = targetDate,
                        startTime = LocalTime.of(17, 30),
                        endTime = LocalTime.of(18, 30),
                        categoryType = "PLAY",
                        reminderNote = "Duy trì 3-4 buổi mỗi tuần"
                    )
                )
            }
            q.contains("học") || q.contains("study") -> {
                listOf(
                    AISuggestedScheduleItem(
                        title = "Học lý thuyết & Ôn bài trọng tâm",
                        date = targetDate,
                        startTime = LocalTime.of(8, 0),
                        endTime = LocalTime.of(9, 30),
                        categoryType = "STUDY",
                        reminderNote = "Tập trung sâu, không dùng điện thoại"
                    ),
                    AISuggestedScheduleItem(
                        title = "Làm bài tập & Dự án thực hành",
                        date = targetDate,
                        startTime = LocalTime.of(14, 0),
                        endTime = LocalTime.of(16, 0),
                        categoryType = "STUDY",
                        reminderNote = "Áp dụng phương pháp Pomodoro 25p"
                    ),
                    AISuggestedScheduleItem(
                        title = "Đọc sách & Mở rộng kiến thức",
                        date = targetDate,
                        startTime = LocalTime.of(20, 0),
                        endTime = LocalTime.of(21, 0),
                        categoryType = "STUDY",
                        reminderNote = "Đọc 20-30 trang sách hữu ích"
                    )
                )
            }
            else -> {
                listOf(
                    AISuggestedScheduleItem(
                        title = "Xử lý 3 công việc quan trọng nhất (Deep Work)",
                        date = targetDate,
                        startTime = LocalTime.of(8, 30),
                        endTime = LocalTime.of(11, 30),
                        categoryType = "WORK",
                        reminderNote = "Khung giờ tập trung cao độ nhất trong ngày"
                    ),
                    AISuggestedScheduleItem(
                        title = "Họp nhóm & Trao đổi tiến độ",
                        date = targetDate,
                        startTime = LocalTime.of(13, 30),
                        endTime = LocalTime.of(14, 30),
                        categoryType = "MEETING",
                        reminderNote = "Ghi chép tóm tắt các hành động tiếp theo"
                    ),
                    AISuggestedScheduleItem(
                        title = "Học tập phát triển kỹ năng mới",
                        date = targetDate,
                        startTime = LocalTime.of(15, 0),
                        endTime = LocalTime.of(16, 30),
                        categoryType = "STUDY",
                        reminderNote = "Hoàn thành 1 bài học hoặc bài thực hành"
                    ),
                    AISuggestedScheduleItem(
                        title = "Tập thể dục & Thư giãn tái tạo năng lượng",
                        date = targetDate,
                        startTime = LocalTime.of(17, 30),
                        endTime = LocalTime.of(18, 30),
                        categoryType = "PLAY",
                        reminderNote = "Đi dạo, chạy bộ hoặc tập gym"
                    )
                )
            }
        }
    }
}

class AIChatViewModelFactory(private val history: AiChatHistoryRepository? = null) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AIChatViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return AIChatViewModel(history = history) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
