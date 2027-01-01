package com.example.util

import com.example.models.DayWeather
import com.example.models.WeatherPart
import com.example.models.WeatherSky
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Dự báo gửi kèm cho AI trong chat: đúng bản đang hiện trên lịch, chỉ gửi khi người dùng hỏi tới thời tiết. */
object AiWeatherContext {
    private val WORDS = listOf(
        "thời tiết", "dự báo", "nhiệt độ", "mưa", "nắng", "bão", "dông", "nóng", "lạnh", "áo mưa", "trời", "ngoài trời",
        "trời mưa", "trời nắng", "trời đẹp", "đẹp trời", "có mưa", "đi chơi", "dã ngoại", "picnic",
        "giông", "rét", "gió", "mang ô", "mang dù", "bao nhiêu độ", "trời thế nào", "trời lạnh", "trời nóng", "lạnh không", "nóng không",
        "có nắng", "có bão không"
    )
    /** Gõ không dấu thì trùng với từ thường gặp: "mua" (mua), "bao" (bao nhiêu), "nang" (nặng), "troi" (trôi)... */
    private val AMBIGUOUS_WITHOUT_MARKS = setOf("mua", "nang", "bao", "dong", "nong", "lanh", "troi", "giong", "gio")
    private val DAY = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", Locale.forLanguageTag("vi"))
    private val UPDATED = DateTimeFormatter.ofPattern("HH:mm dd/MM")

    /** Gửi khi không kèm dự báo: câu hỏi lọt qua bộ từ khoá thì AI cũng không được đoán. */
    const val NOT_SENT = "(Lượt này không gửi kèm dự báo thời tiết, không nhắc tới việc này. KHÔNG đoán thời tiết; " +
        "chỉ khi người dùng hỏi về thời tiết thì nhờ họ nhắn lại có chữ \"thời tiết\".)\n"

    fun isNeeded(userMessages: List<String>): Boolean =
        AIScheduleContextHelper.mentionsAny(userMessages, WORDS, AMBIGUOUS_WITHOUT_MARKS)

    /**
     * [weather] null: người dùng đã tắt thời tiết. [atDevice] false: dự báo là của nơi mặc định, Đà Nẵng.
     * Toạ độ không có trong lời gửi.
     */
    fun build(weather: List<DayWeather>?, atDevice: Boolean, now: LocalDateTime = LocalDateTime.now()): String = buildString {
        append("--- [DỰ BÁO THỜI TIẾT] ---\n")
        val days = weather.orEmpty().filter { it.date >= now.toLocalDate() }.sortedBy { it.date }
        if (days.isEmpty()) {
            val why = if (weather == null) "Người dùng đang tắt thời tiết, bật lại trong Cài đặt." else "Ứng dụng chưa tải được dự báo, cần có mạng."
            append("(Chưa có dự báo. $why Nói đúng như vậy khi được hỏi, KHÔNG đoán thời tiết.)\n")
            return@buildString
        }
        val place = if (atDevice) "nơi app lấy được vị trí máy gần đây nhất (app không biết tên nơi đó)" else "Đà Nẵng (nơi mặc định, vì app chưa biết vị trí máy)"
        val updated = Instant.ofEpochMilli(days.first().updatedAt).atZone(DateUtils.EVENT_ZONE).format(UPDATED)
        append("Dự báo ở $place. Nguồn Open-Meteo.com, cập nhật $updated.\n")
        if (days.first().updatedAt < now.minusDays(1).atZone(DateUtils.EVENT_ZONE).toInstant().toEpochMilli()) {
            append("Bản này đã cũ hơn một ngày: nói rõ giờ cập nhật khi trả lời.\n")
        }
        days.forEach { day ->
            val facts = listOfNotNull(day.temperatureText, day.rainChance(now)?.let { "khả năng mưa $it%" })
            append("${day.date.format(DAY)}: ${facts.joinToString(", ").ifEmpty { day.description }}\n")
            day.parts(now).forEach { append("- ${describe(it)}\n") }
        }
        append("CÁCH TRẢ LỜI VỀ THỜI TIẾT:\n")
        append("- Nói thẳng ngày nào, buổi nào nên đi hay nên tránh và vì sao (mưa, mây, nhiệt độ), không kể hết số. Không ngày nào đẹp thì nói vậy.\n")
        append("- Nói rõ dự báo là của nơi nào như ghi ở trên. Người dùng nêu tên nơi khác thì KHÔNG lấy số liệu này làm của nơi đó.\n")
        append("- Các buổi chỉ tính từ 6h đến 23h; số của cả ngày gồm cả đêm.\n")
        append("- Chỉ dùng số liệu trên. Ngày ngoài danh sách, nơi khác, hay tin bão, lũ, cảnh báo: nói là ứng dụng chưa có, KHÔNG đoán.\n")
        append("- Tin MỚI NHẤT chỉ hỏi thời tiết thì chỉ trả lời, không tự tạo lịch; có nhờ thêm, xếp, dời hay xoá lịch thì làm như thường. Hỏi cả lúc rảnh thì đối chiếu thêm với lịch.\n")
    }

    private fun describe(part: WeatherPart): String {
        val facts = listOfNotNull(
            part.code?.let { WeatherSky.describe(it).lowercase() },
            part.rainChance?.let { "khả năng mưa $it%" },
            part.rainMm?.let { String.format(Locale.US, "lượng mưa %.1f mm", it) },
            part.cloudCover?.let { "mây $it%" },
            if (part.tempMin != null && part.tempMax != null) "${part.tempMin}-${part.tempMax}°C" else null
        )
        return "${part.name} (${part.startHour}h-${part.endHour}h): ${facts.joinToString(", ")}"
    }
}
