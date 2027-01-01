package com.example.models.ai

import com.example.models.DEFAULT_REMINDER_OFFSET_MINS
import com.example.models.Event
import com.example.models.EventCategory
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

data class AISuggestedScheduleItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val date: LocalDate = LocalDate.now(),
    val startTime: LocalTime = LocalTime.of(8, 0),
    val endTime: LocalTime = LocalTime.of(9, 0),
    val categoryType: String = "WORK", // WORK, STUDY, PLAY, MEETING
    val reminderNote: String = "",
    val isImportant: Boolean = false,
    /** Có chuông nhắc. Mặc định không: chỉ bật khi người dùng nhờ nhắc hoặc tự bật trên thẻ. */
    val hasReminder: Boolean = false,
    val reminderOffsetMins: Int = DEFAULT_REMINDER_OFFSET_MINS,
    val isSelected: Boolean = true,
    val isAdded: Boolean = false,
    /** Tỉnh/thành hoặc nhà nơi việc diễn ra, trống nếu không rõ. Chỉ để đối chiếu nơi ở, không lưu vào lịch. */
    val place: String = "",
    /** true: làm từ xa; false: phải tới tận nơi; null: không rõ. */
    val isOnline: Boolean? = null,
    /** Cảnh báo cho người dùng: dữ liệu AI thiếu/sai phải đoán, trùng hoặc đụng lịch có sẵn, lịch mẫu của app. */
    val warnings: List<String> = emptyList()
) {
    /** Lúc bắt đầu và kết thúc sẽ lưu: giờ kết thúc không sau giờ bắt đầu thì tính 1 giờ. */
    val period: Pair<LocalDateTime, LocalDateTime>
        get() {
            val start = LocalDateTime.of(date, startTime)
            return start to if (endTime.isAfter(startTime)) LocalDateTime.of(date, endTime) else start.plusHours(1)
        }

    fun toEvent(availableCategories: List<EventCategory>): Event {
        val matchedCategory = when (categoryType.uppercase()) {
            "STUDY" -> availableCategories.find { it.title.contains("Học", ignoreCase = true) } ?: EventCategory.STUDY
            "PLAY", "ENTERTAINMENT", "EXERCISE", "FITNESS" -> availableCategories.find { 
                it.title.contains("chơi", ignoreCase = true) || it.title.contains("Giải trí", ignoreCase = true) 
            } ?: EventCategory.PLAY
            "MEETING" -> availableCategories.find { it.title.contains("họp", ignoreCase = true) } ?: EventCategory.MEETING
            else -> availableCategories.find { it.title.contains("Công việc", ignoreCase = true) } ?: EventCategory.WORK
        }

        val (startDateTime, endDateTime) = period

        return Event(
            id = UUID.randomUUID().toString(),
            title = title,
            startTime = startDateTime,
            endTime = endDateTime,
            category = matchedCategory,
            isCompleted = false,
            reminderNote = if (reminderNote.isNotBlank()) reminderNote else "Lên lịch tự động bởi My Schedule AI",
            hasReminder = hasReminder,
            reminderTimeOffsetMins = reminderOffsetMins,
            isImportant = isImportant && hasReminder // sự kiện quan trọng chỉ có tác dụng khi có chuông
        )
    }
}
