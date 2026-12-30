package com.example.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Đọc ngày do AI hoặc người dùng viết. Ngày không có năm thì chọn năm theo hôm nay. */
object AiDateParser {
    /** Ngày thiếu năm đã qua quá số ngày này thì hiểu là năm sau: 30/12/2026 gõ "3/1" là 03/01/2027. */
    private const val MAX_DAYS_BACK = 60L

    private val yearFirst = Regex("""(?<![\d/-])(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?![\d/-])""")
    private val dayFirst = Regex("""(?<![\d/-])(\d{1,2})[-/](\d{1,2})[-/](\d{4}|\d{2})(?![\d/-])""")
    private val noYear = Regex("""(?<![\d/-])(\d{1,2})/(\d{1,2})(?![\d/-])""")

    /** [weekday]: thứ ghi kèm ngày (nếu có) cho biết chắc năm nào, kể cả danh sách dán đầu năm sau. */
    fun withoutYear(day: Int, month: Int, today: LocalDate, weekday: DayOfWeek? = null): LocalDate? {
        val candidates = (today.year - 1..today.year + 1).mapNotNull { dateOrNull(it, month, day) }
        val sameWeekday = candidates.filter { it.dayOfWeek == weekday }
        return sameWeekday.minByOrNull { abs(ChronoUnit.DAYS.between(today, it)) }
            ?: candidates.firstOrNull { !it.isBefore(today.minusDays(MAX_DAYS_BACK)) }
    }

    /** Nhận yyyy-MM-dd, dd/MM, dd/MM/yyyy, dd-MM-yyyy, có thể kèm chữ; null nếu không đọc được hoặc không hợp lệ. */
    fun parse(text: String, today: LocalDate): LocalDate? {
        yearFirst.find(text)?.let { m ->
            val (year, month, day) = m.destructured
            return dateOrNull(year.toInt(), month.toInt(), day.toInt())
        }
        dayFirst.find(text)?.let { m ->
            val (day, month, year) = m.destructured
            return dateOrNull(year.toInt().let { if (it < 100) 2000 + it else it }, month.toInt(), day.toInt())
        }
        return noYear.find(text)?.let { m -> withoutYear(m.groupValues[1].toInt(), m.groupValues[2].toInt(), today, weekdayIn(text)) }
    }

    /** "Thứ 2" là thứ Hai, "Chủ nhật" hoặc "CN" là Chủ Nhật; null nếu không ghi thứ. */
    fun weekdayIn(text: String): DayOfWeek? {
        val number = Regex("""thứ\s*([2-7])(?!\d)""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toInt()
        return when {
            number != null -> DayOfWeek.of(number - 1)
            Regex("""chủ\s*nhật|(?<!\p{L})cn(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> DayOfWeek.SUNDAY
            else -> null
        }
    }

    private fun dateOrNull(year: Int, month: Int, day: Int): LocalDate? =
        try { LocalDate.of(year, month, day).takeIf { it.year in 2000..2100 } } catch (_: Exception) { null }
}
