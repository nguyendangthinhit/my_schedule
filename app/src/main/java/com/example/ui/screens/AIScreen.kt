package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.MyApplication
import com.example.models.DayWeather
import com.example.models.EventCategory
import com.example.models.MeetingSlot
import com.example.models.Stay
import com.example.ui.components.AiConversationListSheet
import com.example.ui.components.SlotChoiceCard
import com.example.ui.theme.OnFixedLight
import com.example.ui.theme.OnFixedLightVariant
import com.example.ui.theme.greenBadgeTextColor
import com.example.models.ai.AISuggestedScheduleItem
import com.example.util.WeatherHelper
import com.example.viewmodel.AIChatViewModel
import com.example.viewmodel.AIChatViewModelFactory
import com.example.viewmodel.ChatMessage
import com.example.viewmodel.DeletionStatus
import com.example.viewmodel.MessageRole
import com.example.viewmodel.ScheduleViewModel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AIScreen(
    scheduleViewModel: ScheduleViewModel? = null,
    aiViewModel: AIChatViewModel = viewModel(
        factory = AIChatViewModelFactory((LocalContext.current.applicationContext as? MyApplication)?.aiChatHistory)
    )
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()

    val messages by aiViewModel.messages.collectAsStateWithLifecycle()
    val isLoading by aiViewModel.isLoading.collectAsStateWithLifecycle()
    val errorMessage by aiViewModel.errorMessage.collectAsStateWithLifecycle()
    val customApiKey by aiViewModel.customApiKey.collectAsStateWithLifecycle()
    val activeProvider by aiViewModel.activeProvider.collectAsStateWithLifecycle()
    val activeModel by aiViewModel.activeModel.collectAsStateWithLifecycle()
    val conversations by aiViewModel.conversations.collectAsStateWithLifecycle()
    val conversationId by aiViewModel.conversationId.collectAsStateWithLifecycle()
    var showConversationList by remember { mutableStateOf(false) }

    if (showConversationList) {
        AiConversationListSheet(
            conversations = conversations,
            currentId = conversationId,
            enabled = !isLoading,
            onNew = { aiViewModel.newConversation(); showConversationList = false },
            onOpen = { aiViewModel.openConversation(it); showConversationList = false },
            onDelete = { aiViewModel.deleteConversation(it) },
            onDismiss = { showConversationList = false }
        )
    }

    LaunchedEffect(Unit) {
        aiViewModel.initConfig(context)
    }
    LaunchedEffect(scheduleViewModel) {
        aiViewModel.eventDeleter = { ids -> scheduleViewModel?.deleteEvents(ids, context) }
    }

    val availableCategories by (scheduleViewModel?.categories?.collectAsStateWithLifecycle() ?: remember {
        mutableStateOf(EventCategory.DEFAULT_CATEGORIES)
    })

    var inputText by remember { mutableStateOf("") }
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var tempApiKeyInput by remember { mutableStateOf(customApiKey) }
    var showStudyPlanner by remember { mutableStateOf(false) }

    if (showStudyPlanner) {
        AIStudyPlannerScreen(
            onBack = { showStudyPlanner = false },
            scheduleViewModel = scheduleViewModel
        )
        return
    }

    // Collect all schedule events from database
    val allEvents = scheduleViewModel?.events?.collectAsStateWithLifecycle()?.value ?: emptyList()

    // Nơi ở: để AI biết và app không gợi ý họp trực tiếp ở nơi người dùng không có mặt
    val stays by remember(context) {
        (context.applicationContext as? MyApplication)?.stayRepository?.stays ?: flowOf(emptyList<Stay>())
    }.collectAsStateWithLifecycle(emptyList())

    // Dự báo đang hiện trên lịch, để AI trả lời câu hỏi thời tiết; null khi người dùng tắt thời tiết
    val savedWeather by remember(context) {
        (context.applicationContext as? MyApplication)?.repository?.weather ?: flowOf(emptyList<DayWeather>())
    }.collectAsStateWithLifecycle(emptyList())
    val weather = savedWeather.takeIf { WeatherHelper.isWeatherEnabled(context) }

    val todayEvents = remember(allEvents) {
        allEvents.filter {
            try {
                it.startTime.toLocalDate() == LocalDate.now()
            } catch (e: Exception) {
                false
            }
        }
    }

    val scheduleSummary = remember(todayEvents) {
        if (todayEvents.isEmpty()) {
            "Hôm nay (${LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}) người dùng chưa có sự kiện nào trong lịch."
        } else {
            val list = todayEvents.joinToString("; ") {
                "${it.title} (${it.startTime.format(DateTimeFormatter.ofPattern("HH:mm"))} - ${it.endTime.format(DateTimeFormatter.ofPattern("HH:mm"))}, danh mục: ${it.category.title}, trạng thái: ${if (it.isCompleted) "Đã xong" else "Chưa xong"})"
            }
            "Lịch hôm nay (${LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}): $list"
        }
    }

    // Auto-scroll to bottom when new messages arrive
    LaunchedEffect(messages.size, isLoading) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val effectiveKey = aiViewModel.getEffectiveApiKey()
    val hasApiKey = effectiveKey.isNotBlank()

    val quickPrompts = listOf(
        "📚 Trong tuần và tuần trước mình có bao nhiêu buổi học?",
        "🤝 Tìm giờ cho một buổi họp trong tuần này",
        "📊 Thống kê công việc & tỉ lệ hoàn thành tuần này",
        "⚡ Lập thời gian biểu hôm nay & điền vào lịch",
        "⏱️ Gợi ý cách phân bổ thời gian học tập & làm việc",
        "🎯 Lên lịch 3 việc quan trọng nhất hôm nay",
        "💡 Lập lịch trình ngày mai"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Top Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.tertiary.takeIf { it != MaterialTheme.colorScheme.primary } ?: Color(0xFF8B5CF6)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.SmartToy,
                                contentDescription = "AI Assistant",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Trợ lý AI Lịch Trình",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            // Active AI Model Pill Chip
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (activeProvider == com.example.util.AiProvider.GROQ) Color(0xFFECFDF5) else Color(0xFFEFF6FF),
                                border = androidx.compose.foundation.BorderStroke(
                                    0.8.dp,
                                    if (activeProvider == com.example.util.AiProvider.GROQ) Color(0xFF10B981) else Color(0xFF3B82F6)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showApiKeyDialog = true }
                                    .testTag("chip_active_ai_model")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    val modelDisplay = remember(activeProvider, activeModel) {
                                        when (activeModel) {
                                            com.example.network.GroqApiService.MODEL_GPT_OSS_120B -> "Groq • GPT-OSS 120B"
                                            com.example.network.GroqApiService.MODEL_GPT_OSS_20B -> "Groq • GPT-OSS 20B"
                                            com.example.network.GeminiApiService.MODEL_GEMINI_3_5_FLASH_LITE -> "Gemini • 3.5 Flash Lite"
                                            com.example.network.GeminiApiService.MODEL_GEMINI_3_1_FLASH_LITE -> "Gemini • 3.1 Flash Lite"
                                            else -> if (activeProvider == com.example.util.AiProvider.GROQ) "Groq LPU" else "Gemini Flash Lite"
                                        }
                                    }
                                    Text(
                                        text = "${activeProvider.iconBadge} $modelDisplay",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activeProvider == com.example.util.AiProvider.GROQ) Color(0xFF047857) else Color(0xFF1D4ED8)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = "Chọn mô hình",
                                        tint = if (activeProvider == com.example.util.AiProvider.GROQ) Color(0xFF047857) else Color(0xFF1D4ED8),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // AI Planner button
                        IconButton(
                            onClick = { showStudyPlanner = true },
                            modifier = Modifier.testTag("btn_open_study_planner")
                        ) {
                            Icon(
                                Icons.Default.School,
                                contentDescription = "AI Planner",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        // API Key status/config button
                        IconButton(
                            onClick = {
                                tempApiKeyInput = com.example.util.AiConfigHelper.getRawSavedKeys(context)
                                showApiKeyDialog = true
                            },
                            modifier = Modifier.testTag("btn_ai_api_key")
                        ) {
                            Icon(
                                Icons.Default.Key,
                                contentDescription = "Cấu hình API Key",
                                tint = if (hasApiKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }

                        // Danh sách cuộc chat đã lưu (mở lại / xoá / cuộc chat mới)
                        IconButton(
                            onClick = { showConversationList = true },
                            modifier = Modifier.testTag("btn_ai_conversations")
                        ) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = "Các cuộc chat",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
            // Missing API Key warning banner
            if (!hasApiKey) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Chưa có API Key. Bạn có thể nhập mã để thử nghiệm chat ngay.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        TextButton(
                            onClick = {
                                tempApiKeyInput = com.example.util.AiConfigHelper.getRawSavedKeys(context)
                                showApiKeyDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Nhập mã", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Message list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    ChatMessageItem(
                        message = message,
                        onCopyText = { text ->
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText(if (message.role == MessageRole.USER) "User Message" else "AI Message", text)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(
                                context,
                                if (message.role == MessageRole.USER) "Đã sao chép tin nhắn" else "Đã sao chép phản hồi",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onRetry = {
                            if (message.isError) {
                                val lastUserMsg = messages.findLast { it.role == MessageRole.USER }
                                if (lastUserMsg != null) {
                                    aiViewModel.sendMessage(lastUserMsg.text, scheduleSummary, allEvents, context, stays, weather)
                                }
                            }
                        },
                        onToggleItemSelection = { itemId ->
                            aiViewModel.toggleItemSelection(message.id, itemId)
                        },
                        onToggleItemReminder = { itemId ->
                            aiViewModel.toggleItemReminder(message.id, itemId)
                        },
                        onToggleSelectAll = { selectAll ->
                            aiViewModel.toggleSelectAll(message.id, selectAll)
                        },
                        onConfirmDeletion = { aiViewModel.confirmDeletion(message.id) },
                        onCancelDeletion = { aiViewModel.cancelDeletion(message.id) },
                        onSelectSlot = { aiViewModel.selectSlot(message.id, it) },
                        onSlotReminderChange = { aiViewModel.setSlotReminder(message.id, it) },
                        onAddSlot = {
                            if (scheduleViewModel != null) {
                                aiViewModel.takeSlot(message.id, allEvents)?.let { item ->
                                    scheduleViewModel.addEvents(listOf(item.toEvent(availableCategories)), context)
                                }
                            }
                        },
                        onAddSelectedToSchedule = { selectedItems ->
                            if (scheduleViewModel != null && selectedItems.isNotEmpty()) {
                                val eventsToAdd = selectedItems.map { it.toEvent(availableCategories) }
                                scheduleViewModel.addEvents(eventsToAdd, context)
                                aiViewModel.markItemsAsAdded(message.id, selectedItems.map { it.id }.toSet())
                                Toast.makeText(
                                    context,
                                    "🎉 Đã thêm ${selectedItems.size} sự kiện vào lịch trình thành công!",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )
                }
            }

            // Suggested prompt chips
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickPrompts) { prompt ->
                    SuggestionChip(
                        onClick = {
                            if (prompt.contains("học tập & làm việc", ignoreCase = true) || prompt.contains("phân bổ thời gian", ignoreCase = true)) {
                                showStudyPlanner = true
                            } else if (!isLoading) {
                                aiViewModel.sendMessage(prompt, scheduleSummary, allEvents, context, stays, weather)
                            }
                        },
                        label = {
                            Text(
                                text = prompt,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        },
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = if (prompt.contains("học tập & làm việc", ignoreCase = true)) {
                                Color(0xFFEFF6FF)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            },
                            labelColor = if (prompt.contains("học tập & làm việc", ignoreCase = true)) {
                                Color(0xFF1D4ED8)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        ),
                        border = SuggestionChipDefaults.suggestionChipBorder(
                            enabled = true,
                            borderColor = if (prompt.contains("học tập & làm việc", ignoreCase = true)) {
                                Color(0xFF3B82F6)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            }
                        ),
                        shape = RoundedCornerShape(16.dp)
                    )
                }
            }

            // Bottom Input bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
                tonalElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = "Nhập yêu cầu gợi ý hoặc phân bổ lịch trình...",
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_ai_chat"),
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.5.sp
                            ),
                            maxLines = 4,
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (inputText.isNotBlank() && !isLoading) {
                                        val text = inputText
                                        inputText = ""
                                        focusManager.clearFocus()
                                        aiViewModel.sendMessage(text, scheduleSummary, allEvents, context, stays, weather)
                                    }
                                }
                            )
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val canSend = inputText.isNotBlank() && !isLoading
                    IconButton(
                        onClick = {
                            if (canSend) {
                                val text = inputText
                                inputText = ""
                                focusManager.clearFocus()
                                aiViewModel.sendMessage(text, scheduleSummary, allEvents, context, stays, weather)
                            }
                        },
                        enabled = canSend,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            )
                            .testTag("btn_send_ai_chat")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Gửi",
                                tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

    // Dialog configuration API Key (Hỗ trợ nhập nhiều Key & Tự động xoay Key)
    // Dialog Cấu hình AI: Hỗ trợ Groq Cloud (Chống cao tải) & Google Gemini, chọn mô hình & tự động xoay Key
    if (showApiKeyDialog) {
        var dialogProvider by remember { mutableStateOf(activeProvider) }
        var dialogModel by remember { mutableStateOf(activeModel) }

        var dialogKeyInput by remember(dialogProvider) {
            mutableStateOf(
                if (dialogProvider == com.example.util.AiProvider.GROQ) {
                    com.example.util.AiConfigHelper.getRawSavedGroqKeys(context)
                } else {
                    com.example.util.AiConfigHelper.getRawSavedKeys(context)
                }
            )
        }

        val keyInfos = remember(dialogProvider, showApiKeyDialog) {
            com.example.util.AiConfigHelper.getApiKeyInfoList(context, dialogProvider)
        }

        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            icon = {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (dialogProvider == com.example.util.AiProvider.GROQ) Color(0xFF10B981).copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = dialogProvider.iconBadge,
                        fontSize = 22.sp
                    )
                }
            },
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Chọn mô hình & Cấu hình AI",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Hỗ trợ Groq LPU (Chống cao tải) & Google Gemini",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Provider Tabs
                    item {
                        Text(
                            text = "1. Nền tảng AI (Provider):",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            com.example.util.AiProvider.values().forEach { prov ->
                                val isSelected = dialogProvider == prov
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            dialogProvider = prov
                                            dialogModel = if (prov == com.example.util.AiProvider.GROQ) {
                                                com.example.network.GroqApiService.MODEL_GPT_OSS_120B
                                            } else {
                                                com.example.network.GeminiApiService.MODEL_GEMINI_3_5_FLASH_LITE
                                            }
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        if (prov == com.example.util.AiProvider.GROQ) Color(0xFFECFDF5) else Color(0xFFEFF6FF)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (isSelected) 1.5.dp else 0.5.dp,
                                        if (isSelected) {
                                            if (prov == com.example.util.AiProvider.GROQ) Color(0xFF10B981) else Color(0xFF3B82F6)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        }
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "${prov.iconBadge} ${if (prov == com.example.util.AiProvider.GROQ) "Groq Cloud" else "Google Gemini"}",
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) {
                                                if (prov == com.example.util.AiProvider.GROQ) Color(0xFF047857) else Color(0xFF1D4ED8)
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (prov == com.example.util.AiProvider.GROQ) "Siêu tốc, chống nghẽn" else "Đa năng, thông minh",
                                            fontSize = 9.5.sp,
                                            color = if (isSelected) OnFixedLightVariant else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Model Selection
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "2. Chọn mô hình (${if (dialogProvider == com.example.util.AiProvider.GROQ) "Groq" else "Gemini"}):",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        val modelsForProvider = com.example.util.AiConfigHelper.AVAILABLE_MODELS.filter { it.provider == dialogProvider }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            modelsForProvider.forEach { modelInfo ->
                                val isSelected = dialogModel == modelInfo.id
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { dialogModel = modelInfo.id },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                    },
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (isSelected) 1.2.dp else 0.5.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { dialogModel = modelInfo.id },
                                            modifier = Modifier.size(20.dp),
                                            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = modelInfo.displayName,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (modelInfo.isRecommended) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = Color(0xFF10B981).copy(alpha = 0.15f)
                                                    ) {
                                                        Text(
                                                            text = "Khuyên dùng",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = greenBadgeTextColor(),
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = modelInfo.description,
                                                fontSize = 10.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. API Key status & input
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "3. Khóa API (${if (dialogProvider == com.example.util.AiProvider.GROQ) "Groq Key" else "Gemini Key"}):",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))

                        // Key Status pill
                        if (keyInfos.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                keyInfos.forEachIndexed { idx, info ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (info.hasProblem) Color(0xFFFEF2F2) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Key #${idx + 1}: ${info.maskedKey}",
                                                fontSize = 11.sp,
                                                color = if (info.hasProblem) OnFixedLight else MaterialTheme.colorScheme.onSurface,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = info.statusLabel,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (info.hasProblem) Color(0xFFDC2626) else Color(0xFF059669)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        OutlinedTextField(
                            value = dialogKeyInput,
                            onValueChange = { dialogKeyInput = it },
                            label = {
                                Text(if (dialogProvider == com.example.util.AiProvider.GROQ) "Nhập Groq API Key (gsk_...)" else "Nhập Gemini API Key (AIzaSy...)")
                            },
                            placeholder = {
                                Text(if (dialogProvider == com.example.util.AiProvider.GROQ) "gsk_abcd1234...\n(Hỗ trợ nhiều key cách nhau bằng dòng mới)" else "AIzaSy...\n(Hỗ trợ nhiều key)")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 85.dp)
                                .testTag("input_api_key_dialog"),
                            singleLine = false,
                            maxLines = 4,
                            shape = RoundedCornerShape(10.dp)
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Chi tiết Model & Cơ chế tự động khi có sự cố:",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                // Gemini Card
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFEFF6FF),
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (dialogProvider == com.example.util.AiProvider.GEMINI) 1.2.dp else 0.5.dp,
                                        if (dialogProvider == com.example.util.AiProvider.GEMINI) Color(0xFF3B82F6) else Color(0xFFBFDBFE)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "🌐 Google Gemini",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF1D4ED8)
                                            )
                                            if (dialogProvider == com.example.util.AiProvider.GEMINI) {
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = Color(0xFF3B82F6).copy(alpha = 0.15f)
                                                ) {
                                                    Text(
                                                        text = "Đang chọn",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF1D4ED8),
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "• Mặc định: gemini-3.5-flash-lite (Gemini 3.5 Flash Lite)",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF1E3A8A)
                                        )
                                        Text(
                                            text = "• Khi có sự cố (404 chưa mở model): Tự động chuyển tiếp sang gemini-3.1-flash-lite-preview",
                                            fontSize = 10.sp,
                                            color = Color(0xFF1E40AF),
                                            lineHeight = 13.sp
                                        )
                                        Text(
                                            text = "• Khi có sự cố (503 cao tải / 429 quá lượt): Tự động chuyển tiếp tức thì sang Groq GPT-OSS 120B (nếu có Groq Key) hoặc đổi sang Gemini 3.1 Flash Lite",
                                            fontSize = 10.sp,
                                            color = Color(0xFF1E40AF),
                                            lineHeight = 13.sp
                                        )
                                        Text(
                                            text = "👉 Nhận API Key tại: aistudio.google.com",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF1D4ED8)
                                        )
                                    }
                                }

                                // Groq Card
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFF0FDF4),
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (dialogProvider == com.example.util.AiProvider.GROQ) 1.2.dp else 0.5.dp,
                                        if (dialogProvider == com.example.util.AiProvider.GROQ) Color(0xFF10B981) else Color(0xFF86EFAC)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "⚡ Groq LPU (Grod)",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF047857)
                                            )
                                            if (dialogProvider == com.example.util.AiProvider.GROQ) {
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = Color(0xFF10B981).copy(alpha = 0.15f)
                                                ) {
                                                    Text(
                                                        text = "Đang chọn",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF047857),
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "• Mặc định: Groq GPT-OSS 120B (openai/gpt-oss-120b)",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF065F46)
                                        )
                                        Text(
                                            text = "• Khi có sự cố (Rate limit / Quá lượt): Tự động xoay vòng danh sách Key dự phòng (Key Rotation) hoặc đổi sang GPT-OSS 20B",
                                            fontSize = 10.sp,
                                            color = Color(0xFF166534),
                                            lineHeight = 13.sp
                                        )
                                        Text(
                                            text = "• Ưu điểm: Tốc độ LPU 300-800 tok/s, miễn phí, không bao giờ bị nghẽn 'Server Overloaded'",
                                            fontSize = 10.sp,
                                            color = Color(0xFF166534),
                                            lineHeight = 13.sp
                                        )
                                        Text(
                                            text = "👉 Nhận Groq Key miễn phí tại: console.groq.com",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF15803D)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = dialogKeyInput.trim()
                        val keySaved = input.isBlank() || com.example.util.AiConfigHelper.smartSaveKeysInput(context, input)
                        aiViewModel.setProvider(dialogProvider, context)
                        aiViewModel.setModel(dialogModel, context)
                        showApiKeyDialog = false

                        val providerName = if (dialogProvider == com.example.util.AiProvider.GROQ) "Groq Cloud" else "Google Gemini"
                        val modelName = com.example.util.AiConfigHelper.AVAILABLE_MODELS.find { it.id == dialogModel }?.displayName ?: dialogModel
                        Toast.makeText(
                            context,
                            if (keySaved) "Đã kích hoạt $providerName ($modelName)!" else "Máy này không mã hoá được key nên app không lưu. Key chỉ dùng được tới khi đóng app.",
                            Toast.LENGTH_LONG
                        ).show()
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Áp dụng mô hình")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApiKeyDialog = false }) {
                    Text("Đóng")
                }
            }
        )
    }
}

@Composable
fun ChatMessageItem(
    message: ChatMessage,
    onCopyText: (String) -> Unit,
    onRetry: () -> Unit,
    onToggleItemSelection: (String) -> Unit,
    onToggleItemReminder: (String) -> Unit,
    onToggleSelectAll: (Boolean) -> Unit,
    onAddSelectedToSchedule: (List<AISuggestedScheduleItem>) -> Unit,
    onConfirmDeletion: () -> Unit = {},
    onCancelDeletion: () -> Unit = {},
    onSelectSlot: (MeetingSlot) -> Unit = {},
    onSlotReminderChange: (Boolean) -> Unit = {},
    onAddSlot: () -> Unit = {}
) {
    val isUser = message.role == MessageRole.USER

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                Color(0xFF8B5CF6)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = if (message.suggestedItems.isNotEmpty() || message.slotProposal != null) 340.dp else 310.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (isUser) 16.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 16.dp
                ),
                color = when {
                    isUser -> MaterialTheme.colorScheme.primary
                    message.isError -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
                border = if (!isUser && !message.isError) {
                    androidx.compose.foundation.BorderStroke(
                        0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                } else null,
                modifier = Modifier.testTag("chat_bubble_${if (isUser) "user" else "ai"}")
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (message.isLoading) {
                        TypingIndicatorDots()
                    } else {
                        Text(
                            text = message.text,
                            fontSize = 14.sp,
                            color = when {
                                isUser -> Color.White
                                message.isError -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            lineHeight = 20.sp
                        )
                    }
                }
            }

            // Confirmation card for deletions proposed by the AI
            if (!isUser && !message.isLoading && message.pendingDeletion.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                AIDeletionConfirmCard(
                    message = message,
                    onConfirm = onConfirmDeletion,
                    onCancel = onCancelDeletion
                )
            }

            if (!isUser && message.slotProposal != null) {
                Spacer(modifier = Modifier.height(10.dp))
                SlotChoiceCard(
                    proposal = message.slotProposal,
                    onSelect = onSelectSlot,
                    onReminderChange = onSlotReminderChange,
                    onAdd = onAddSlot
                )
            }

            // Actionable Suggestions Card if AI provided structured schedule items
            if (!isUser && !message.isLoading && message.suggestedItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                AISuggestedScheduleCard(
                    suggestedItems = message.suggestedItems,
                    onToggleItem = onToggleItemSelection,
                    onToggleReminder = onToggleItemReminder,
                    onToggleSelectAll = onToggleSelectAll,
                    onAddSelected = onAddSelectedToSchedule
                )
            }

            // Copy button for user message
            if (isUser && !message.isLoading) {
                Row(
                    modifier = Modifier.padding(top = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onCopyText(message.text) },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Sao chép",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Action buttons for AI message (Copy, Retry)
            if (!isUser && !message.isLoading) {
                Row(
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (message.isError) {
                        TextButton(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Thử lại", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        IconButton(
                            onClick = { onCopyText(message.text) },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = "Sao chép",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isUser) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Person,
                    contentDescription = "User",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun AIDeletionConfirmCard(
    message: ChatMessage,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val items = message.pendingDeletion
    val status = message.deletionStatus
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
        border = androidx.compose.foundation.BorderStroke(
            0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth().testTag("ai_delete_confirm_card")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = when (status) {
                    DeletionStatus.PENDING -> "Xác nhận xóa ${items.size} lịch sau?"
                    DeletionStatus.DONE -> "Đã xóa ${items.size} lịch"
                    DeletionStatus.CANCELLED -> "Đã hủy, không xóa lịch nào"
                },
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            items.take(8).forEach { c ->
                Text(
                    text = "• ${c.title}  (${c.whenText})",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (items.size > 8) {
                Text(
                    text = "… và ${items.size - 8} lịch khác",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (status == DeletionStatus.PENDING) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) { Text("Xóa ${items.size} lịch", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) { Text("Hủy", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
fun AISuggestedScheduleCard(
    suggestedItems: List<AISuggestedScheduleItem>,
    onToggleItem: (String) -> Unit,
    onToggleReminder: (String) -> Unit,
    onToggleSelectAll: (Boolean) -> Unit,
    onAddSelected: (List<AISuggestedScheduleItem>) -> Unit
) {
    val unaddedItems = suggestedItems.filter { !it.isAdded }
    val selectedUnaddedItems = unaddedItems.filter { it.isSelected }
    val allSelected = unaddedItems.isNotEmpty() && selectedUnaddedItems.size == unaddedItems.size
    val allAdded = suggestedItems.all { it.isAdded }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_ai_suggested_schedule")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Lịch trình đề xuất từ AI",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${suggestedItems.size} mục • Tích để thêm, bấm chuông nếu cần nhắc",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!allAdded && unaddedItems.isNotEmpty()) {
                    TextButton(
                        onClick = { onToggleSelectAll(!allSelected) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = if (allSelected) "Bỏ chọn" else "Chọn hết",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
            )

            // Items List
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestedItems.forEach { item ->
                    SuggestedScheduleItemRow(
                        item = item,
                        onToggle = { onToggleItem(item.id) },
                        onToggleReminder = { onToggleReminder(item.id) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action Button
            if (allAdded) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Tất cả đã được thêm vào lịch trình",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF047857)
                        )
                    }
                }
            } else {
                Button(
                    onClick = { onAddSelected(selectedUnaddedItems) },
                    enabled = selectedUnaddedItems.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .testTag("btn_add_ai_schedule_to_calendar"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Icon(
                        Icons.Default.AddCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (selectedUnaddedItems.isNotEmpty()) {
                            "AI thêm vào lịch trình (${selectedUnaddedItems.size} mục)"
                        } else {
                            "Chọn ít nhất 1 mục để thêm"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun SuggestedScheduleItemRow(
    item: AISuggestedScheduleItem,
    onToggle: () -> Unit,
    onToggleReminder: () -> Unit
) {
    val categoryBadge = when (item.categoryType.uppercase()) {
        "STUDY" -> Triple("Học tập", Color(0xFF10B981), Color(0xFFECFDF5))
        "PLAY", "ENTERTAINMENT", "EXERCISE", "FITNESS" -> Triple("Giải trí/Thể thao", Color(0xFF06B6D4), Color(0xFFECFEFF))
        "MEETING" -> Triple("Cuộc họp", Color(0xFFF59E0B), Color(0xFFFEF3C7))
        else -> Triple("Công việc", Color(0xFF3B82F6), Color(0xFFEFF6FF))
    }

    val isToday = item.date == LocalDate.now()
    val dateLabel = if (isToday) {
        "Hôm nay"
    } else if (item.date == LocalDate.now().plusDays(1)) {
        "Ngày mai"
    } else {
        item.date.format(DateTimeFormatter.ofPattern("dd/MM"))
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (item.isAdded) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        } else if (item.isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
        },
        border = androidx.compose.foundation.BorderStroke(
            0.5.dp,
            if (item.isAdded) Color.Transparent
            else if (item.isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !item.isAdded) { onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.isAdded) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = "Đã thêm",
                    tint = Color(0xFF10B981),
                    modifier = Modifier
                        .size(24.dp)
                        .padding(2.dp)
                )
            } else {
                Checkbox(
                    checked = item.isSelected,
                    onCheckedChange = { onToggle() },
                    modifier = Modifier.size(28.dp),
                    colors = CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isAdded) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (item.isAdded) TextDecoration.None else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = categoryBadge.third
                    ) {
                        Text(
                            text = categoryBadge.first,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = categoryBadge.second,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Time
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${item.startTime.format(DateTimeFormatter.ofPattern("HH:mm"))} - ${item.endTime.format(DateTimeFormatter.ofPattern("HH:mm"))}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Date chip
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Text(
                            text = dateLabel,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }

                    if (item.reminderNote.isNotBlank()) {
                        Text(
                            text = "• ${item.reminderNote}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Cảnh báo kiểm tra (trùng, đụng giờ, AI thiếu/sai dữ liệu, lịch mẫu của app)
                if (!item.isAdded && item.warnings.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.warnings.joinToString("\n") { "⚠ $it" },
                        fontSize = 10.sp,
                        color = Color(0xFFB45309),
                        modifier = Modifier.testTag("ai_item_warning")
                    )
                }
            }

            IconToggleButton(
                checked = item.hasReminder,
                onCheckedChange = { onToggleReminder() },
                enabled = !item.isAdded,
                modifier = Modifier.size(40.dp).testTag("ai_item_reminder")
            ) {
                Icon(
                    if (item.hasReminder) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                    contentDescription = if (item.hasReminder) "Nhắc trước ${com.example.models.reminderOffsetText(item.reminderOffsetMins)}" else "Không nhắc",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun TypingIndicatorDots() {
    val infiniteTransition = rememberInfiniteTransition(label = "dots")
    val dot1 by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )
    val dot2 by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, delayMillis = 200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )
    val dot3 by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, delayMillis = 400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp)
    ) {
        Text(
            text = "Gemini đang phân tích & lên lịch",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = dot1))
        )
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = dot2))
        )
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = dot3))
        )
    }
}
