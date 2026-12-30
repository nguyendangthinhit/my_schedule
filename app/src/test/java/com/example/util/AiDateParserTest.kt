package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AiDateParserTest {
    private val endOfYear = LocalDate.of(2026, 12, 30)

    private fun parse(text: String, today: LocalDate = endOfYear) = AiDateParser.parse(text, today)

    @Test
    fun `january typed in late december is next year`() {
        assertEquals(LocalDate.of(2027, 1, 3), parse("3/1"))
        assertEquals(LocalDate.of(2026, 12, 28), parse("28/12"))
    }

    @Test
    fun `december typed in early january is last year`() {
        assertEquals(LocalDate.of(2026, 12, 28), parse("28/12", LocalDate.of(2027, 1, 2)))
    }

    @Test
    fun `recent past stays in this year, long past moves to next year`() {
        assertEquals(LocalDate.of(2026, 11, 2), parse("02/11"))
        assertEquals(LocalDate.of(2027, 9, 2), parse("2/9"))
    }

    @Test
    fun `a written year is kept`() {
        assertEquals(LocalDate.of(2026, 1, 3), parse("2026-01-03"))
        assertEquals(LocalDate.of(2026, 1, 3), parse("03/01/2026"))
        assertEquals(LocalDate.of(2026, 1, 3), parse("3-1-26"))
    }

    @Test
    fun `unreadable or impossible dates are null`() {
        listOf("", "ngày mốt", "31/02", "2026-13-01", "5-12").forEach { assertNull(it, parse(it)) }
    }

    @Test
    fun `text around the date never changes the day`() {
        listOf("2026-11-02 (Thứ 2)", "Thứ 2, 2026-11-02", "2026/11/02", "ngày 02/11/2026").forEach {
            assertEquals(it, LocalDate.of(2026, 11, 2), parse(it))
        }
        assertNull(parse("24/7/365"))
    }

    @Test
    fun `weekday decides the year`() {
        // 26/10/2026 là thứ Hai; không có thứ thì đã qua quá 60 ngày nên hiểu là năm sau
        assertEquals(LocalDate.of(2026, 10, 26), parse("Thứ 2 (26/10)"))
        assertEquals(LocalDate.of(2027, 10, 26), parse("26/10"))
    }
}
