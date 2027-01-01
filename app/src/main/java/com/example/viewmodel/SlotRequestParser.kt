package com.example.viewmodel

import com.example.models.DayPart
import com.example.models.SlotRequest
import com.example.util.AiDateParser
import com.example.util.SlotFinder
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Khối `find_slots_json`: AI gửi điều kiện tìm giờ, app tự tính giờ trống ([SlotFinder]). */
object SlotRequestParser {
    private const val TAG = "find_slots_json"
    private const val DEFAULT_MINUTES = 60
    /** AI đôi khi quên tên khối và gửi ```json {...}```; nhận ra bằng trường durationMinutes. */
    private val block = Regex(
        "(?:```)?\\s*(?:$TAG\\s*(\\{[^{}]*\\})|(?:json)?\\s*(\\{[^{}]*\"durationMinutes\"[^{}]*\\}))\\s*(?:```)?",
        RegexOption.IGNORE_CASE
    )

    data class Result(
        /** Văn bản đã gỡ khối. */
        val text: String,
        val request: SlotRequest?,
        val hadBlock: Boolean,
        val note: String? = null
    )

    val PROMPT = """
        TÌM GIỜ TRỐNG VÀ GỢI Ý NHIỀU LỰA CHỌN (RẤT QUAN TRỌNG):
        - Dùng khi người dùng nhờ xếp hoặc tìm giờ cho ĐÚNG MỘT buổi họp, hẹn, việc mà CHƯA nêu giờ chính xác. Đã nêu rõ ngày và giờ, hoặc đưa danh sách nhiều việc, thì dùng schedule_json như thường.
        - Cần biết: (1) online hay offline; (2) nếu offline thì ở tỉnh/thành nào, đối chiếu [NƠI Ở CỦA NGƯỜI DÙNG] nếu có gửi kèm; (3) buổi sáng, chiều, tối hoặc khung giờ; (4) kéo dài bao lâu.
        - Còn thiếu thì hỏi lại ĐÚNG những phần còn thiếu, gộp trong MỘT tin nhắn ngắn, kèm số ngày còn lại trong khoảng cần xếp và nơi ở của những ngày đó (nếu có gửi kèm). Khi đang hỏi thì KHÔNG xuất khối dữ liệu nào và chỉ ghi sáng/chiều/tối, không ghi khoảng giờ kiểu 8h-12h.
        - Người dùng đã trả lời, hoặc nói sao cũng được: không hỏi thêm. Không nói buổi nào thì để dayParts rỗng, không nói thời lượng thì để 60.
        - Khi đủ, xuất đúng MỘT khối, viết trên các dòng riêng, không lồng ngoặc nhọn:
        ```$TAG
        {"title": "Họp với Bạn về dự án", "mode": "offline", "place": "Đà Nẵng", "from": "yyyy-MM-dd", "to": "yyyy-MM-dd", "dayParts": ["MORNING"], "startAfter": "", "endBefore": "", "durationMinutes": 60, "category": "MEETING", "note": "nội dung cần bàn, địa điểm cụ thể nếu có", "exclude": []}
        ```
        - mode: "online" hoặc "offline". place: chép đúng tên trong [NƠI Ở CỦA NGƯỜI DÙNG] nếu có; quán, phòng cụ thể thì ghi ở note. dayParts: MORNING, AFTERNOON, EVENING. startAfter/endBefore: "HH:mm", chỉ ghi khi người dùng nêu khung giờ. Người dùng nhờ nhắc hoặc báo chuông cho buổi đó thì thêm "remind": true, không thì bỏ trường này.
        - Ứng dụng sẽ tự đối chiếu lịch thật và nơi ở rồi hiện thẻ khoảng 3 khung giờ để người dùng chọn một. Vì vậy phần chữ chỉ viết 1 câu ngắn, KHÔNG tự nêu giờ cụ thể, KHÔNG nói đã thêm vào lịch, KHÔNG xuất schedule_json cho buổi đó.
        - Người dùng muốn giờ khác: xuất lại khối này, exclude chứa giờ bắt đầu đã gợi ý, dạng "yyyy-MM-ddTHH:mm".
    """.trimIndent() + "\n"

    fun extract(raw: String, today: LocalDate): Result {
        val match = block.find(raw)
        if (match == null) {
            val at = raw.indexOf(TAG, ignoreCase = true)
            if (at < 0) return Result(raw, null, hadBlock = false)
            return unreadable(raw.substring(0, at).trimEnd('`', ' ', '\n'))
        }
        val text = block.replace(raw, "\n").trim()
        val json = try { JSONObject(match.groupValues[1].ifEmpty { match.groupValues[2] }) } catch (_: Exception) { return unreadable(text) }
        return Result(text, toRequest(json, today), hadBlock = true)
    }

    private fun unreadable(text: String) =
        Result(text, null, hadBlock = true, note = "⚠️ Không đọc được yêu cầu tìm giờ mà AI gửi, bạn nhắn lại giúp mình nhé.")

    private fun toRequest(json: JSONObject, today: LocalDate): SlotRequest {
        val (from, to) = range(json, today)
        return SlotRequest(
            title = text(json, "title").ifBlank { "Cuộc họp" },
            from = from,
            to = maxOf(to, from),
            durationMinutes = minutes(text(json, "durationMinutes")),
            isOnline = text(json, "mode").equals("online", ignoreCase = true),
            place = text(json, "place"),
            dayParts = strings(json.optJSONArray("dayParts")).mapNotNull { name -> DayPart.entries.find { it.name.equals(name, ignoreCase = true) } },
            startAfter = time(json, "startAfter"),
            endBefore = time(json, "endBefore"),
            exclude = strings(json.optJSONArray("exclude")).mapNotNull {
                try { LocalDateTime.parse(it.replace(' ', 'T')) } catch (_: Exception) { null }
            },
            categoryType = text(json, "category").uppercase().ifBlank { "MEETING" },
            note = text(json, "note"),
            remind = text(json, "remind").equals("true", ignoreCase = true)
        )
    }

    /**
     * Khoảng ngày cần tìm, không bao giờ trước hôm nay. AI ghi nhầm năm (đang là 30/12/2026 mà ghi đến 2026-01-03)
     * thì lấy lại năm theo hôm nay; chỉ ngày bắt đầu đã qua thì tìm từ hôm nay.
     */
    private fun range(json: JSONObject, today: LocalDate): Pair<LocalDate, LocalDate> {
        fun upcoming(date: LocalDate): LocalDate? =
            if (!date.isBefore(today)) date
            else AiDateParser.withoutYear(date.dayOfMonth, date.monthValue, today)?.takeIf { !it.isBefore(today) }

        val rawFrom = AiDateParser.parse(text(json, "from"), today)
        val rawTo = AiDateParser.parse(text(json, "to"), today)
        val to = rawTo?.let { upcoming(it) ?: today }
        val from = rawFrom?.let { upcoming(it) }?.takeIf { to == null || !it.isAfter(to) } ?: today
        return from to (to ?: from.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)))
    }

    /** "90", "90 phút", "2 tiếng", "1 tiếng 30 phút"; không đọc được thì 60. */
    private fun minutes(value: String): Int {
        val hours = Regex("""(\d{1,2})\s*(?:tiếng|giờ|h)""", RegexOption.IGNORE_CASE).find(value)?.groupValues?.get(1)?.toInt() ?: 0
        val rest = Regex("""(\d{1,3})\s*(?:phút|p|m|$)""", RegexOption.IGNORE_CASE).find(value)?.groupValues?.get(1)?.toInt() ?: 0
        return (hours * 60 + rest).takeIf { it > 0 }?.coerceIn(15, 480) ?: DEFAULT_MINUTES
    }

    /** "9:00", "09:00", "9h", "9h30". */
    private fun time(json: JSONObject, key: String): LocalTime? {
        val match = Regex("""(\d{1,2})(?:[:h](\d{2})?)?(?::\d{2})?""", RegexOption.IGNORE_CASE).matchEntire(text(json, key)) ?: return null
        val hour = match.groupValues[1].toInt()
        if (hour == 24) return LocalTime.of(23, 59)
        return try { LocalTime.of(hour, match.groupValues[2].ifEmpty { "0" }.toInt()) } catch (_: Exception) { null }
    }

    private fun text(json: JSONObject, key: String): String =
        if (json.isNull(key)) "" else json.optString(key, "").replace(Regex("\\s+"), " ").trim()

    private fun strings(array: JSONArray?): List<String> =
        if (array == null) emptyList() else (0 until array.length()).map { array.optString(it).trim() }
}
