package com.example.viewmodel

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.DefaultBoards
import com.example.data.EventRepository
import com.example.data.entities.BoardEntity
import com.example.data.entities.EventEntity
import com.example.data.entities.HolidayEntity
import com.example.data.entities.ReminderEntity
import com.example.data.entities.WeatherForecastEntity
import com.example.models.DEFAULT_REMINDER_OFFSET_MINS
import com.example.models.Event
import com.example.models.EventCategory
import com.example.network.ApiSyncResult
import com.example.network.CalendarSyncRepository
import com.example.network.WeatherSyncRepository
import com.example.util.EventTimeRules
import com.example.util.NotificationHelper
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

class ScheduleViewModel(private val repository: EventRepository) : ViewModel() {

    // Toggle for displaying Lunar calendar in views (Month, Week, Day)
    private val _showLunarCalendar = MutableStateFlow(true)
    val showLunarCalendar: StateFlow<Boolean> = _showLunarCalendar.asStateFlow()

    fun setShowLunarCalendar(show: Boolean) {
        _showLunarCalendar.value = show
    }

    // Toggle for displaying Weather in views (Home, Day, Week, Month)
    private val _showWeather = MutableStateFlow(true)
    val showWeather: StateFlow<Boolean> = _showWeather.asStateFlow()

    fun initWeatherSettings(context: Context) {
        _showWeather.value = com.example.util.WeatherHelper.isWeatherEnabled(context)
    }

    fun setShowWeather(context: Context, show: Boolean) {
        _showWeather.value = show
        com.example.util.WeatherHelper.setWeatherEnabled(context, show)
        if (show) {
            refreshWeather(context)
        }
    }

    // Theme Mode state (LIGHT, DARK, SYSTEM)
    private val _themeMode = MutableStateFlow(com.example.util.ThemeMode.SYSTEM)
    val themeMode: StateFlow<com.example.util.ThemeMode> = _themeMode.asStateFlow()

    fun initThemeSettings(context: Context) {
        _themeMode.value = com.example.util.ThemeHelper.getThemeMode(context)
    }

    fun setThemeMode(context: Context, mode: com.example.util.ThemeMode) {
        _themeMode.value = mode
        com.example.util.ThemeHelper.setThemeMode(context, mode)
        com.example.widget.WidgetUpdateHelper.updateAllWidgets(context)
    }

    // Notification and sound settings state
    private val _notificationsEnabled = MutableStateFlow(true)
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    private val _soundEnabled = MutableStateFlow(true)
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    fun initNotificationSettings(context: Context) {
        _notificationsEnabled.value = NotificationHelper.isNotificationsEnabled(context)
        _soundEnabled.value = NotificationHelper.isSoundEnabled(context)
    }

    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        _notificationsEnabled.value = enabled
        NotificationHelper.setNotificationsEnabled(context, enabled)
        if (enabled) {
            // Reschedule active reminders
            events.value.filter { it.hasReminder && !it.isCompleted }.forEach { event ->
                NotificationHelper.scheduleEventReminder(
                    context = context,
                    eventId = event.id,
                    title = event.title,
                    note = event.reminderNote,
                    startTime = event.startTime,
                    offsetMinutes = event.reminderTimeOffsetMins,
                        isImportant = event.isImportant
                )
            }
        }
    }

    fun setSoundEnabled(context: Context, enabled: Boolean) {
        _soundEnabled.value = enabled
        NotificationHelper.setSoundEnabled(context, enabled)
    }

    // Categories backed by Room boards
    val categories: StateFlow<List<EventCategory>> = repository.allBoards.map { entities ->
        if (entities.isEmpty()) {
            EventCategory.DEFAULT_CATEGORIES
        } else {
            entities.map { it.toUiModel() }
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, EventCategory.DEFAULT_CATEGORIES)

    // Holidays stored in Room DB
    val holidays: StateFlow<List<HolidayEntity>> = repository.allHolidays
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // API Sync state
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncResult = MutableStateFlow<ApiSyncResult?>(null)
    val syncResult: StateFlow<ApiSyncResult?> = _syncResult.asStateFlow()

    // Combined events: User-created events + Holiday events from Room DB
    val events: StateFlow<List<Event>> = combine(
        repository.allEvents,
        repository.allBoards,
        repository.allHolidays,
        repository.allReminders
    ) { eventEntities, boardEntities, holidayEntities, reminderEntities ->
        val offsets = reminderEntities.distinctBy { it.eventId }.associate { it.eventId to it.remindBeforeMinutes }
        val boardMap = (if (boardEntities.isNotEmpty()) boardEntities.map { it.toUiModel() } else EventCategory.DEFAULT_CATEGORIES)
            .associateBy { it.id }

        val userEvents = eventEntities.map { entity ->
            val board = boardMap[entity.boardId] ?: EventCategory.WORK
            entity.toUiModel(board, offsets[entity.id])
        }

        val holidayEvents = holidayEntities.map { holiday ->
            val date = try {
                LocalDate.parse(holiday.date)
            } catch (e: Exception) {
                LocalDate.now()
            }
            val eventId = if (holiday.id > 0) "holiday_${holiday.id}" else "holiday_${holiday.date}_${(holiday.name.hashCode() and 0x7FFFFFFF)}"
            Event(
                id = eventId,
                title = " ${holiday.name}",
                startTime = date.atTime(0, 0),
                endTime = date.atTime(23, 59),
                category = EventCategory.HOLIDAY,
                isCompleted = false,
                reminderNote = "Ngày lễ: ${holiday.name} (${if (holiday.isLunarBased) "Âm lịch" else "Dương lịch"})",
                hasReminder = false
            )
        }

        (userEvents + holidayEvents).sortedWith(
            compareBy<Event> { it.date }
                .thenBy { it.startTime }
                .thenBy { it.id }
        )
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _selectedDate = MutableStateFlow<LocalDate>(LocalDate.now())
    val selectedDate: StateFlow<LocalDate> = _selectedDate.asStateFlow()

    // 7-day Weather Forecast State (rolling from today to today + 6 days)
    val weatherMap: StateFlow<Map<LocalDate, WeatherForecastEntity>> = repository.allWeatherForecasts
        .map { list ->
            val today = LocalDate.now()
            val end7 = today.plusDays(6)
            list.mapNotNull { item ->
                try {
                    val date = LocalDate.parse(item.date)
                    if (!date.isBefore(today) && !date.isAfter(end7)) {
                        date to item
                    } else null
                } catch (e: Exception) {
                    null
                }
            }.toMap()
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    private val weatherSyncRepo = WeatherSyncRepository(repository)

    /** Lấy dự báo theo vị trí máy (lần trước / Đà Nẵng nếu chưa lấy được), xem [WeatherLocationResolver]. */
    fun refreshWeather(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                val (lat, lon) = com.example.util.WeatherLocationResolver.resolve(appContext)
                weatherSyncRepo.sync7DaysWeather(lat = lat, lon = lon)
            } catch (e: Exception) {
                // Keep existing cached weather if offline
            }
        }
    }

    init {
        // 10 danh mục mặc định do AppDatabase tạo (updated_at=0, dirty=0). Không tạo lại ở đây: danh mục đã xoá mềm
        // sẽ bị hồi sinh và đẩy lên đè lệnh xoá, và insert REPLACE xoá dây chuyền sự kiện của nó (doc 14 mục 6).
        // Thời tiết: MainActivity gọi refreshWeather(context) khi mở app, sau khi xin quyền vị trí
    }

    fun setSelectedDate(date: LocalDate) {
        _selectedDate.value = date
    }

    fun syncHolidaysFromApi(context: Context, year: Int = LocalDate.now().year) {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val syncRepo = CalendarSyncRepository(context)
                val result = syncRepo.fetchAndSyncHolidays(year)
                _syncResult.value = result
            } catch (e: Exception) {
                _syncResult.value = ApiSyncResult.Error("Lỗi đồng bộ: ${e.localizedMessage}", emptyList())
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun clearSyncResult() {
        _syncResult.value = null
    }

    fun toggleEventCompletion(event: Event, context: Context? = null) {
        // If it's a holiday event, skip
        if (event.category.id == EventCategory.HOLIDAY.id) return

        val newCompleted = !event.isCompleted
        viewModelScope.launch {
            repository.setEventCompletion(event.id, event.startTime.toLocalDate().toString(), newCompleted)
            if (context != null) {
                com.example.widget.WidgetUpdateHelper.updateAllWidgets(context)
                if (newCompleted) {
                    NotificationHelper.cancelEventReminder(context, event.id)
                } else if (event.hasReminder) {
                    NotificationHelper.scheduleEventReminder(
                        context = context,
                        eventId = event.id,
                        title = event.title,
                        note = event.reminderNote,
                        startTime = event.startTime,
                        offsetMinutes = event.reminderTimeOffsetMins,
                        isImportant = event.isImportant
                    )
                }
            }
        }
    }

    fun addEvent(event: Event, context: Context? = null) {
        viewModelScope.launch {
            val reminders = if (event.hasReminder) {
                listOf(ReminderEntity(eventId = event.id, remindBeforeMinutes = event.reminderTimeOffsetMins))
            } else emptyList()
            val newId = repository.insertEvent(event.toEntity(), reminders)
            if (context != null) {
                com.example.widget.WidgetUpdateHelper.updateAllWidgets(context)
                if (event.hasReminder) {
                    NotificationHelper.scheduleEventReminder(
                        context = context,
                        eventId = newId,
                        title = event.title,
                        note = event.reminderNote,
                        startTime = event.startTime,
                        offsetMinutes = event.reminderTimeOffsetMins,
                        isImportant = event.isImportant
                    )
                }
            }
        }
    }

    fun addEvents(events: List<Event>, context: Context? = null) {
        viewModelScope.launch {
            events.forEach { event ->
                val reminders = if (event.hasReminder) {
                    listOf(ReminderEntity(eventId = event.id, remindBeforeMinutes = event.reminderTimeOffsetMins))
                } else emptyList()
                val newId = repository.insertEvent(event.toEntity(), reminders)
                if (context != null && event.hasReminder) {
                    NotificationHelper.scheduleEventReminder(
                        context = context,
                        eventId = newId,
                        title = event.title,
                        note = event.reminderNote,
                        startTime = event.startTime,
                        offsetMinutes = event.reminderTimeOffsetMins,
                        isImportant = event.isImportant
                    )
                }
            }
            if (context != null) {
                com.example.widget.WidgetUpdateHelper.updateAllWidgets(context)
            }
        }
    }

    fun updateEvent(updatedEvent: Event, context: Context? = null) {
        viewModelScope.launch {
            val reminders = if (updatedEvent.hasReminder) {
                listOf(ReminderEntity(eventId = updatedEvent.id, remindBeforeMinutes = updatedEvent.reminderTimeOffsetMins))
            } else emptyList()
            repository.updateEvent(updatedEvent.mergeIntoStored(), reminders)
            if (context != null) {
                NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(context, repository)
            }
        }
    }

    fun deleteEvent(eventId: String, context: Context? = null) {
        viewModelScope.launch {
            val event = events.value.find { it.id == eventId }
            if (event != null && event.category.id != EventCategory.HOLIDAY.id) {
                repository.deleteEvent(event.toEntity())
                if (context != null) {
                    NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(context, repository)
                }
            }
        }
    }

    fun addCategory(title: String, color: Color, bgColor: Color): EventCategory? {
        val newCategory = EventCategory(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            color = color,
            bgColor = bgColor
        )
        viewModelScope.launch {
            repository.insertBoard(newCategory.toEntity())
        }
        return newCategory
    }

    fun deleteCategory(categoryId: String, context: Context? = null) {
        if (categoryId == DefaultBoards.BOARD_HOLIDAY_ID) return // Protect locked holiday category
        viewModelScope.launch {
            val category = categories.value.find { it.id == categoryId }
            if (category != null && !category.isLocked) {
                repository.deleteBoard(category.toEntity())
                if (context != null) {
                    NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(context, repository)
                }
            }
        }
    }

    fun deleteEvents(eventIds: Collection<String>, context: Context? = null) {
        viewModelScope.launch {
            eventIds.forEach { id ->
                val event = events.value.find { it.id == id }
                if (event != null && event.category.id != EventCategory.HOLIDAY.id) {
                    repository.deleteEvent(event.toEntity())
                }
            }
            if (context != null) {
                NotificationHelper.rescheduleAllAlarmsAndRefreshWidgets(context, repository)
            }
        }
    }

    // Mappers
    private fun BoardEntity.toUiModel(): EventCategory {
        val isLockedCat = id == DefaultBoards.BOARD_HOLIDAY_ID || name.equals("Ngày lễ", ignoreCase = true) ||
                colorHex.equals("#DC2626", ignoreCase = true) || colorHex.equals("#EF4444", ignoreCase = true)
        return EventCategory(
            id = id,
            title = name,
            color = try {
                Color(android.graphics.Color.parseColor(colorHex))
            } catch (e: Exception) {
                Color(0xFF6366F1)
            },
            bgColor = try {
                Color(android.graphics.Color.parseColor(colorHex)).copy(alpha = 0.12f)
            } catch (e: Exception) {
                Color(0xFFEEF2FF)
            },
            isLocked = isLockedCat
        )
    }

    private fun EventCategory.toEntity() = BoardEntity(
        id = if (id.isNotBlank()) id else UUID.randomUUID().toString(),
        name = title,
        colorHex = String.format("#%06X", (0xFFFFFF and color.toArgb())),
        updatedAt = System.currentTimeMillis(),
        dirty = true
    )

    private fun EventEntity.toUiModel(category: EventCategory, reminderOffsetMins: Int?) = Event(
        id = id,
        title = title,
        startTime = try {
            LocalDateTime.parse("${startDate}T${startTime ?: "00:00"}")
        } catch (e: Exception) {
            LocalDate.parse(startDate).atStartOfDay()
        },
        endTime = try {
            LocalDateTime.parse("${startDate}T${EventTimeRules.endWithinDay(startTime, endTime) ?: "23:59"}")
        } catch (e: Exception) {
            LocalDate.parse(startDate).atTime(23, 59)
        },
        category = category,
        isCompleted = isCompleted,
        reminderNote = description ?: "",
        hasReminder = hasReminder,
        reminderTimeOffsetMins = reminderOffsetMins ?: DEFAULT_REMINDER_OFFSET_MINS,
        isImportant = isImportant,
        source = source
    )

    /**
     * Sửa sự kiện đã có: chỉ thay các trường màn hình sửa được, giữ nguyên các cột khác của dòng trong Room
     * (`source`, `external_id`, `location`, `reminder_note`, `created_at`, lặp...). Không thì sự kiện từ Gmail
     * bị đổi thành `source = app`, mất `external_id` (agent ghi lại sẽ tạo trùng) và mất địa điểm khi đẩy lên.
     */
    private suspend fun Event.mergeIntoStored(): EventEntity {
        val edited = toEntity()
        val stored = repository.getEventById(id) ?: return edited
        return mergeEditedEvent(stored, edited)
    }

    private fun LocalDateTime.toHourMinute(): String = format(DateTimeFormatter.ISO_LOCAL_TIME).substring(0, 5)

    private fun Event.toEntity() = EventEntity(
        id = if (id.isNotBlank()) id else UUID.randomUUID().toString(),
        title = title,
        description = reminderNote,
        boardId = category.id,
        startDate = startTime.format(DateTimeFormatter.ISO_LOCAL_DATE),
        startTime = startTime.toHourMinute(),
        endTime = EventTimeRules.endWithinDay(startTime.toHourMinute(), endTime.toHourMinute()),
        isCompleted = isCompleted,
        hasReminder = hasReminder,
        isImportant = isImportant,
        updatedAt = System.currentTimeMillis(),
        dirty = true
    )
}

/** Chép các trường màn hình sửa được từ [edited] vào [stored]; các cột còn lại của [stored] giữ nguyên. */
internal fun mergeEditedEvent(stored: EventEntity, edited: EventEntity): EventEntity = stored.copy(
    title = edited.title,
    description = edited.description,
    boardId = edited.boardId,
    startDate = edited.startDate,
    startTime = edited.startTime,
    endTime = edited.endTime,
    isCompleted = edited.isCompleted,
    hasReminder = edited.hasReminder,
    isImportant = edited.isImportant
)

class ScheduleViewModelFactory(private val repository: EventRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ScheduleViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ScheduleViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
