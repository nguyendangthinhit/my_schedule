package com.example.viewmodel

import com.example.models.Event
import com.example.models.ai.AISuggestedScheduleItem
import org.json.JSONArray
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern

/**
 * Hàng rào kiểm tra đề xuất của AI trước khi người dùng duyệt:
 * - Xóa: chỉ nhận mã E# có thật, báo rõ mã bị bỏ qua.
 * - Thêm: gắn cảnh báo trùng / đụng giờ, bỏ tick sẵn mục trùng.
 * Không tự ghi gì vào DB; mọi thay đổi vẫn do người dùng bấm xác nhận.
 */
object AiProposalChecker {

    data class DeletionResult(
        /** Văn bản đã gỡ khối delete_json. */
        val text: String,
        val candidates: List<DeletionCandidate>,
        /** AI có gửi khối delete_json hay không (kể cả khi không khớp mã nào). */
        val hadBlock: Boolean,
        /** Cảnh báo cho người dùng khi danh sách xóa của AI không đọc được / có mã không tồn tại. */
        val note: String?
    )

    private val deletePattern =
        Pattern.compile("(?:```)?\\s*delete_json\\s*(\\[[^\\]]*\\])\\s*(?:```)?", Pattern.CASE_INSENSITIVE)

    /** Đọc đề xuất xóa của AI (mã ngắn E1, E2...) và đối chiếu với lịch thật qua [refMap]. */
    fun extractDeletions(rawText: String, refMap: Map<String, String>, allEvents: List<Event>): DeletionResult {
        val m = deletePattern.matcher(rawText)
        if (!m.find()) return DeletionResult(rawText, emptyList(), hadBlock = false, note = null)

        // Đọc group(1) TRƯỚC replaceAll: replaceAll reset matcher nên group() sau đó sẽ ném lỗi
        val listJson = m.group(1)
        val cleaned = m.replaceAll("").trim()
        val refs = try {
            val arr = JSONArray(listJson)
            (0 until arr.length()).map { arr.optString(it).trim().uppercase() }.distinct()
        } catch (_: Exception) {
            return DeletionResult(
                cleaned, emptyList(), hadBlock = true,
                note = "⚠️ Không đọc được danh sách lịch cần xóa mà AI gửi, nên chưa xóa lịch nào."
            )
        }

        val byId = allEvents.associateBy { it.id }
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
        val dateFmt = DateTimeFormatter.ofPattern("dd/MM")
        val unmatched = mutableListOf<String>()
        val candidates = refs.mapNotNull { ref ->
            val ev = refMap[ref]?.let { byId[it] }
            if (ev == null) {
                unmatched.add(ref)
                return@mapNotNull null
            }
            DeletionCandidate(
                eventId = ev.id,
                title = ev.title,
                whenText = "${ev.startTime.format(dateFmt)} ${ev.startTime.format(timeFmt)}-${ev.endTime.format(timeFmt)}"
            )
        }

        val note = when {
            refs.isEmpty() -> "⚠️ AI gửi danh sách xóa rỗng, chưa xóa lịch nào."
            unmatched.isEmpty() -> null
            candidates.isEmpty() ->
                "⚠️ AI đề xuất xóa ${refs.size} lịch nhưng không mã nào khớp lịch thật (${unmatched.joinToString(", ")}), nên chưa xóa lịch nào."
            else ->
                "⚠️ AI đề xuất xóa ${refs.size} lịch nhưng chỉ ${candidates.size} khớp lịch thật; đã bỏ qua mã không tồn tại: ${unmatched.joinToString(", ")}."
        }
        return DeletionResult(cleaned, candidates, hadBlock = true, note = note)
    }

    /**
     * Gắn cảnh báo cho các mục AI đề xuất thêm.
     * [ignoreEventIds]: lịch đang chờ xóa trong cùng câu trả lời (sửa/dời = xóa cũ + thêm mới) nên không tính là trùng.
     */
    fun annotate(
        items: List<AISuggestedScheduleItem>,
        existing: List<Event>,
        ignoreEventIds: Set<String> = emptySet()
    ): List<AISuggestedScheduleItem> {
        val others = existing.filter { it.id !in ignoreEventIds }
        val seen = mutableSetOf<Triple<String, java.time.LocalDate, java.time.LocalTime>>()
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

        return items.map { item ->
            val warnings = item.warnings.toMutableList()
            var selected = item.isSelected
            val key = Triple(item.title.trim().lowercase(), item.date, item.startTime)

            val sameAsExisting = others.any {
                it.title.trim().lowercase() == key.first && it.date == key.second && it.startTime.toLocalTime() == key.third
            }
            when {
                sameAsExisting -> {
                    warnings.add("Đã có lịch giống hệt trong lịch của bạn")
                    selected = false
                }
                !seen.add(key) -> {
                    warnings.add("Trùng với một mục phía trên trong danh sách này")
                    selected = false
                }
                else -> {
                    val start = LocalDateTime.of(item.date, item.startTime)
                    // Giống AISuggestedScheduleItem.toEvent: giờ kết thúc không sau giờ bắt đầu thì lưu 1 giờ
                    val end = if (item.endTime.isAfter(item.startTime)) LocalDateTime.of(item.date, item.endTime) else start.plusHours(1)
                    val clashes = others.filter { it.startTime < end && it.endTime > start }
                    if (clashes.isNotEmpty()) {
                        val names = clashes.take(2).joinToString(", ") {
                            "\"${it.title}\" ${it.startTime.format(timeFmt)}-${it.endTime.format(timeFmt)}"
                        }
                        val more = if (clashes.size > 2) " và ${clashes.size - 2} lịch khác" else ""
                        warnings.add("Đụng giờ với $names$more")
                    }
                }
            }
            item.copy(warnings = warnings, isSelected = selected)
        }
    }
}
