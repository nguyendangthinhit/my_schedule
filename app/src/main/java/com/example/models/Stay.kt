package com.example.models

import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Một chặng ở một nơi. [end] không tính vào chặng: "hết 3/1" là 00:00 ngày 4/1. */
data class Stay(
    val id: String,
    val placeName: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val colorHex: String
)

/** Phần của một chặng nằm trong một ngày. [startHour], [endHour] từ 0 đến 24, có phần lẻ. */
data class StaySegment(val stay: Stay, val startHour: Float, val endHour: Float) {
    val coversWholeDay: Boolean get() = startHour <= 0f && endHour >= 24f
}

/** Màu chọn được cho nơi ở. Không có đỏ (ngày lễ) và tím (ngày đang chọn). */
val STAY_COLORS = listOf(
    "#22C55E", "#0EA5E9", "#F59E0B", "#EC4899", "#14B8A6", "#F97316", "#84CC16", "#A16207"
)

/** Tính toán trên các chặng nơi ở, không phụ thuộc giao diện và DB. */
object StayCalendar {
    /** Chừa trước và sau lúc đổi nơi ở, để còn đi lại. */
    const val MOVE_BUFFER_HOURS = 2L
    private val PLACE_PREFIX = Regex("^(?:tp\\.\\s*|(?:tp|thành phố|thanh pho|tỉnh|tinh)\\s+)")
    private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val DATE_TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    fun overlapping(stays: List<Stay>, start: LocalDateTime, end: LocalDateTime): List<Stay> =
        stays.filter { it.start < end && it.end > start }.sortedBy { it.start }

    fun between(stays: List<Stay>, first: LocalDate, last: LocalDate): List<Stay> =
        overlapping(stays, first.atStartOfDay(), last.plusDays(1).atStartOfDay())

    /**
     * Gộp các chặng liền nhau hoặc chồng nhau ở cùng một nơi: ở tiếp thì không tính là đổi nơi ở.
     * App không cho lưu hai chặng chồng nhau, nhưng kéo từ server về thì có thể có.
     */
    fun mergeAdjacent(stays: List<Stay>): List<Stay> {
        val merged = mutableListOf<Stay>()
        for (stay in stays.sortedBy { it.start }) {
            val i = merged.indexOfFirst { it.end >= stay.start && samePlace(it.placeName, stay.placeName) }
            if (i < 0) merged += stay else merged[i] = merged[i].copy(end = maxOf(merged[i].end, stay.end))
        }
        return merged
    }

    fun segmentsOn(stays: List<Stay>, date: LocalDate): List<StaySegment> {
        val dayStart = date.atStartOfDay()
        val dayEnd = dayStart.plusDays(1)
        return overlapping(stays, dayStart, dayEnd).map {
            StaySegment(
                stay = it,
                startHour = if (it.start <= dayStart) 0f else it.start.toLocalTime().toHours(),
                endHour = if (it.end >= dayEnd) 24f else it.end.toLocalTime().toHours()
            )
        }
    }

    /** Ví dụ "Quê đến 09:00 → Đà Nẵng từ 09:00"; ở trọn ngày thì chỉ có tên nơi. */
    fun describeDay(segments: List<StaySegment>): String = segments.joinToString(" → ") { s ->
        val from = s.stay.start.format(TIME)
        val to = s.stay.end.format(TIME)
        when {
            s.coversWholeDay -> s.stay.placeName
            s.startHour <= 0f -> "${s.stay.placeName} đến $to"
            s.endHour >= 24f -> "${s.stay.placeName} từ $from"
            else -> "${s.stay.placeName} $from-$to"
        }
    }

    /** Ví dụ "28/12/2026 → 09:00 31/12/2026" hoặc "09:00 31/12/2026 → hết 03/01/2027". */
    fun describeRange(stay: Stay): String {
        val from = if (stay.start.toLocalTime() == LocalTime.MIDNIGHT) stay.start.format(DATE) else stay.start.format(DATE_TIME)
        val to = if (stay.end.toLocalTime() == LocalTime.MIDNIGHT) "hết ${stay.end.minusDays(1).format(DATE)}" else stay.end.format(DATE_TIME)
        return "$from → $to"
    }

    fun samePlace(a: String, b: String): Boolean = placeKey(a) == placeKey(b)

    /**
     * [stay] có phải ở [place] không, khi [place] do người dùng hoặc AI viết: "TP Đà Nẵng", "da nang" là "Đà Nẵng".
     * Chỉ bỏ dấu khi trong [all] không có tên nào viết đúng như vậy, vì "Quê" khác "Quế".
     */
    fun isAt(stay: Stay, place: String, all: List<Stay>): Boolean {
        val wanted = bareName(place)
        val hasExactName = all.any { bareName(it.placeName) == wanted }
        val name = bareName(stay.placeName)
        return if (hasExactName) name == wanted else withoutMarks(name) == withoutMarks(wanted)
    }

    private fun placeKey(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFC).replace(Regex("\\s+"), " ").trim().lowercase()

    /** Chữ thường, bỏ "TP", "tỉnh"... ở đầu. */
    fun bareName(name: String): String = placeKey(name).replace(PLACE_PREFIX, "")

    /** Chữ thường, bỏ dấu tiếng Việt. */
    fun withoutMarks(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace('đ', 'd')

    /** Nơi đã có thì giữ màu của nó, nơi mới thì lấy màu chưa dùng. */
    fun colorFor(placeName: String, stays: List<Stay>): String =
        stays.firstOrNull { samePlace(it.placeName, placeName) }?.colorHex
            ?: STAY_COLORS.firstOrNull { c -> stays.none { it.colorHex.equals(c, ignoreCase = true) } }
            ?: STAY_COLORS.first()

    /** Màu gợi ý khi đang gõ tên nơi trong form; [editing] là chặng đang sửa (nếu có). */
    fun suggestedColor(placeName: String, editing: Stay?, stays: List<Stay>): String {
        val others = stays.filter { it.id != editing?.id }
        val keepsOwnColor = editing != null &&
            others.none { samePlace(it.placeName, placeName) || it.colorHex.equals(editing.colorHex, ignoreCase = true) }
        return if (keepsOwnColor) editing!!.colorHex else colorFor(placeName, others)
    }

    private fun LocalTime.toHours(): Float = toSecondOfDay() / 3600f
}
