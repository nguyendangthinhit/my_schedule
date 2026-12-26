package com.example.data

import com.example.data.dao.ScheduleDao
import com.example.data.entities.*
import kotlinx.coroutines.flow.Flow

/**
 * `updated_at` cho một lần ghi đè lên dòng có `updated_at` là [stored]. Dòng kéo từ server mang giờ server; đồng hồ
 * máy chậm mà chỉ lấy giờ máy thì bản vừa sửa lại "cũ hơn", server trả `stale` và thao tác bị hoàn tác.
 */
internal fun stampAfter(stored: Long?, now: Long): Long = if (stored == null) now else maxOf(now, stored + 1)

class EventRepository internal constructor(
    internal val scheduleDao: ScheduleDao,
    private val timeProvider: TimeProvider = SystemTimeProvider,
    /** Gọi sau mỗi lần ghi của người dùng (đổi dữ liệu đồng bộ): app dùng để hẹn đồng bộ. */
    private val onLocalWrite: () -> Unit = {}
) {
    // ==========================================
    // FLOWS (READ)
    // ==========================================
    val allBoards: Flow<List<BoardEntity>> = scheduleDao.getAllBoards()
    val allEvents: Flow<List<EventEntity>> = scheduleDao.getAllEvents()
    val allHolidays: Flow<List<HolidayEntity>> = scheduleDao.getAllHolidays()
    val allCompletions: Flow<List<EventCompletionEntity>> = scheduleDao.getAllCompletions()
    val allReminders: Flow<List<ReminderEntity>> = scheduleDao.getAllReminders()
    val allWeatherForecasts: Flow<List<WeatherForecastEntity>> = scheduleDao.getAllWeatherForecasts()

    // ==========================================
    // BOARDS (CENTRALIZED WRITES & READS)
    // ==========================================
    suspend fun getAllBoardsList(): List<BoardEntity> = scheduleDao.getAllBoardsList()

    suspend fun getBoardById(boardId: String): BoardEntity? = scheduleDao.getBoardById(boardId)

    suspend fun insertBoard(board: BoardEntity): String {
        val now = timeProvider.currentTimeMillis()
        if (scheduleDao.getBoardCount() < 20) {
            val entity = board.copy(
                updatedAt = now,
                deletedAt = null,
                dirty = true
            )
            scheduleDao.insertBoard(entity)
            onLocalWrite()
            return entity.id
        }
        return board.id
    }

    suspend fun insertBoardDirect(board: BoardEntity) {
        val now = timeProvider.currentTimeMillis()
        scheduleDao.insertBoard(
            board.copy(
                updatedAt = now,
                deletedAt = null,
                dirty = true
            )
        )
        onLocalWrite()
    }

    suspend fun updateBoard(board: BoardEntity) {
        val now = timeProvider.currentTimeMillis()
        scheduleDao.updateBoard(
            board.copy(
                updatedAt = stampAfter(scheduleDao.getBoardByIdIncludeDeleted(board.id)?.updatedAt, now),
                dirty = true
            )
        )
        onLocalWrite()
    }

    /**
     * Soft delete board. If migrateToBoardId is provided, migrates events to the target board.
     * Otherwise, soft-deletes all events belonging to this board (along with their reminders and completions).
     */
    suspend fun deleteBoard(board: BoardEntity, migrateToBoardId: String? = null) {
        val now = timeProvider.currentTimeMillis()
        if (migrateToBoardId != null) {
            scheduleDao.migrateEventsToNewBoard(board.id, migrateToBoardId, now)
        } else {
            // Cascade soft delete: reminders, completions, and events of the board
            scheduleDao.softDeleteRemindersByBoard(board.id, now)
            scheduleDao.softDeleteCompletionsByBoard(board.id, now)
            scheduleDao.softDeleteEventsByBoard(board.id, now)
        }
        scheduleDao.softDeleteBoard(board.id, now)
        onLocalWrite()
    }

    // ==========================================
    // EVENTS (CENTRALIZED WRITES & READS)
    // ==========================================
    suspend fun getAllEventsList(): List<EventEntity> = scheduleDao.getAllEventsList()

    suspend fun getEventById(eventId: String): EventEntity? = scheduleDao.getEventById(eventId)

    suspend fun getAllActiveEventsWithReminders(): List<EventEntity> =
        scheduleDao.getAllActiveEventsWithReminders()

    suspend fun getEventIdsWithoutReminder(): List<String> =
        scheduleDao.getEventIdsWithoutReminder()

    suspend fun insertEvent(event: EventEntity, reminders: List<ReminderEntity>): String {
        val now = timeProvider.currentTimeMillis()
        val eventToInsert = event.copy(
            createdAt = if (event.createdAt <= 0) now else event.createdAt,
            updatedAt = now,
            deletedAt = null,
            dirty = true
        )
        scheduleDao.insertEvent(eventToInsert)

        // Process reminders (revive or insert)
        reminders.forEach { reminder ->
            val existing = scheduleDao.getReminderIncludeDeleted(eventToInsert.id, reminder.remindBeforeMinutes)
            if (existing != null) {
                scheduleDao.insertReminder(
                    existing.copy(
                        isTriggered = false,
                        updatedAt = stampAfter(existing.updatedAt, now),
                        deletedAt = null,
                        dirty = true
                    )
                )
            } else {
                scheduleDao.insertReminder(
                    reminder.copy(
                        eventId = eventToInsert.id,
                        updatedAt = now,
                        deletedAt = null,
                        dirty = true
                    )
                )
            }
        }
        onLocalWrite()
        return eventToInsert.id
    }

    suspend fun updateEvent(event: EventEntity, reminders: List<ReminderEntity>) {
        val now = timeProvider.currentTimeMillis()
        val eventToUpdate = event.copy(
            updatedAt = stampAfter(scheduleDao.getEventByIdIncludeDeleted(event.id)?.updatedAt, now),
            dirty = true
        )
        scheduleDao.updateEvent(eventToUpdate)

        val existingReminders = scheduleDao.getRemindersForEvent(event.id)
        val targetMinutes = reminders.map { it.remindBeforeMinutes }.toSet()

        // Soft-delete reminders that are no longer requested
        existingReminders.filter { it.remindBeforeMinutes !in targetMinutes }.forEach {
            scheduleDao.softDeleteReminder(it.id, now)
        }

        // Insert or revive requested reminders
        reminders.forEach { reminder ->
            val existing = scheduleDao.getReminderIncludeDeleted(event.id, reminder.remindBeforeMinutes)
            if (existing != null) {
                scheduleDao.insertReminder(
                    existing.copy(
                        isTriggered = false,
                        updatedAt = stampAfter(existing.updatedAt, now),
                        deletedAt = null,
                        dirty = true
                    )
                )
            } else {
                scheduleDao.insertReminder(
                    reminder.copy(
                        eventId = event.id,
                        updatedAt = now,
                        deletedAt = null,
                        dirty = true
                    )
                )
            }
        }
        onLocalWrite()
    }

    suspend fun deleteEvent(event: EventEntity) {
        deleteEventById(event.id)
    }

    suspend fun deleteEventById(eventId: String) {
        val now = timeProvider.currentTimeMillis()
        // Soft delete child reminders & completions first
        scheduleDao.softDeleteRemindersForEvent(eventId, now)
        scheduleDao.softDeleteCompletionsForEvent(eventId, now)
        // Soft delete event
        scheduleDao.softDeleteEvent(eventId, now)
        onLocalWrite()
    }

    // ==========================================
    // REMINDERS (CENTRALIZED WRITES & READS)
    // ==========================================
    suspend fun getRemindersForEvent(eventId: String): List<ReminderEntity> =
        scheduleDao.getRemindersForEvent(eventId)

    suspend fun getActiveRemindersWithEvents(): List<ReminderEntity> =
        scheduleDao.getActiveRemindersWithEvents()

    // ==========================================
    // COMPLETIONS (CENTRALIZED WRITES & REVIVE)
    // ==========================================
    /**
     * Toggles completion for a specific event on a specific date.
     * Checking reuses the existing row (even a soft-deleted one); unchecking soft-deletes every row of
     * that date, because the calendar agent and the user may each have created one.
     */
    suspend fun toggleCompletion(eventId: String, date: String) {
        val completion = scheduleDao.getCompletionIncludeDeleted(eventId, date)
        val isTicked = completion != null && completion.deletedAt == null && completion.isCompleted
        setCompletion(eventId, date, !isTicked)
    }

    suspend fun setCompletion(eventId: String, date: String, isCompleted: Boolean) {
        val now = timeProvider.currentTimeMillis()
        if (isCompleted) {
            val existing = scheduleDao.getCompletionIncludeDeleted(eventId, date)
            scheduleDao.insertCompletion(
                (existing ?: EventCompletionEntity(eventId = eventId, occurrenceDate = date)).copy(
                    isCompleted = true,
                    completedAt = now,
                    updatedAt = stampAfter(existing?.updatedAt, now),
                    deletedAt = null,
                    dirty = true
                )
            )
        } else {
            scheduleDao.softDeleteCompletionsOnDate(eventId, date, now)
        }
        onLocalWrite()
    }

    /**
     * Atomically toggles completion on an event and its occurrence date,
     * updating both event.isCompleted and event_completions record.
     * Used by widgets & action receivers so they don't invoke DAO directly.
     */
    suspend fun toggleEventCompletion(eventId: String, date: String) {
        val event = scheduleDao.getEventById(eventId) ?: return
        setEventCompletion(eventId, date, !event.isCompleted)
    }

    /** Đánh dấu hoàn thành/chưa hoàn thành; không đụng tới các cột khác và mốc nhắc của sự kiện. */
    suspend fun setEventCompletion(eventId: String, date: String, completed: Boolean) {
        val event = scheduleDao.getEventById(eventId) ?: return
        scheduleDao.updateEvent(
            event.copy(
                isCompleted = completed,
                updatedAt = stampAfter(event.updatedAt, timeProvider.currentTimeMillis()),
                dirty = true
            )
        )
        setCompletion(eventId, date, completed) // đã gọi onLocalWrite
    }

    fun getCompletionsForEvent(eventId: String): Flow<List<EventCompletionEntity>> =
        scheduleDao.getCompletionsForEvent(eventId)

    // ==========================================
    // HOLIDAYS & WEATHER (Local Cache)
    // ==========================================
    suspend fun insertHolidays(holidays: List<HolidayEntity>) {
        scheduleDao.insertHolidays(holidays)
    }

    fun getWeatherForecastsForRange(startDate: String, endDate: String): Flow<List<WeatherForecastEntity>> =
        scheduleDao.getWeatherForecastsForRange(startDate, endDate)

    suspend fun saveWeatherForecasts(forecasts: List<WeatherForecastEntity>, cutoffDate: String) {
        scheduleDao.deleteOldWeatherForecasts(cutoffDate)
        scheduleDao.insertWeatherForecasts(forecasts)
    }

    suspend fun getWeatherForDate(date: String): WeatherForecastEntity? =
        scheduleDao.getWeatherForDate(date)
}
