package com.example.viewmodel

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric: cần org.json thật (JVM thường chỉ có bản giả)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParseAiResponseWarningsTest {

    private val vm = AIChatViewModel()

    private fun parse(json: String, prompt: String = "thêm lịch") =
        vm.parseAiResponse("Đây nhé\n```schedule_json\n$json\n```", prompt).second

    @Test
    fun `complete item has no warnings`() {
        val item = parse("""[{"title":"Họp","date":"2026-12-01","startTime":"09:00","endTime":"10:00"}]""").single()
        assertTrue(item.warnings.isEmpty())
        assertEquals(LocalDate.of(2026, 12, 1), item.date)
        assertEquals(LocalTime.of(9, 0), item.startTime)
    }

    @Test
    fun `reminder is off unless the user asked for it or the event is important`() {
        fun item(extra: String) =
            parse("""[{"title":"Đi làm","date":"2026-12-01","startTime":"09:00","endTime":"10:00"$extra}]""").single()
        assertFalse(item("").hasReminder)
        assertFalse(item(""","remind":false""").toEvent(emptyList()).hasReminder)
        assertTrue(item(""","remind":true""").toEvent(emptyList()).hasReminder)
        assertTrue(item(""","important":true""").toEvent(emptyList()).run { hasReminder && isImportant })
        // Người dùng tắt chuông trên thẻ: sự kiện quan trọng không còn nổi lên nữa
        val silenced = item(""","important":true""").copy(hasReminder = false).toEvent(emptyList())
        assertFalse(silenced.hasReminder || silenced.isImportant)
    }

    @Test
    fun `missing date is warned not silent`() {
        val item = parse("""[{"title":"Họp","startTime":"09:00","endTime":"10:00"}]""").single()
        assertTrue(item.warnings.single().contains("không ghi ngày"))
    }

    @Test
    fun `unreadable date is warned with the original text`() {
        val item = parse("""[{"title":"Họp","date":"ngày mốt","startTime":"09:00","endTime":"10:00"}]""").single()
        assertTrue(item.warnings.single().contains("ngày mốt"))
    }

    @Test
    fun `impossible date like 31-02 is warned`() {
        val item = parse("""[{"title":"Họp","date":"31/02","startTime":"09:00","endTime":"10:00"}]""").single()
        assertTrue(item.warnings.single().contains("31/02"))
    }

    @Test
    fun `dd-MM and dd-MM-yyyy formats are still understood`() {
        val a = parse("""[{"title":"A","date":"05/12","startTime":"09:00","endTime":"10:00"}]""").single()
        val b = parse("""[{"title":"B","date":"05/12/2026","startTime":"09:00","endTime":"10:00"}]""").single()
        assertTrue(a.warnings.isEmpty() && b.warnings.isEmpty())
        assertEquals(LocalDate.of(2026, 12, 5), b.date)
    }

    @Test
    fun `missing times and title are warned`() {
        val item = parse("""[{"date":"2026-12-01"}]""").single()
        assertEquals(3, item.warnings.size)
        assertTrue(item.warnings.any { it.contains("tên") })
        assertTrue(item.warnings.any { it.contains("giờ bắt đầu") })
        assertTrue(item.warnings.any { it.contains("giờ kết thúc") })
    }

    @Test
    fun `end before start is warned`() {
        val item = parse("""[{"title":"Họp","date":"2026-12-01","startTime":"10:00","endTime":"09:00"}]""").single()
        assertTrue(item.warnings.single().contains("không sau giờ bắt đầu"))
    }

    @Test
    fun `reply without schedule never invents a template schedule`() {
        val items = vm.parseAiResponse("Mình chưa rõ bạn muốn thêm lịch gì, bạn nói rõ hơn nhé?", "thêm lịch học giúp mình").second
        assertTrue(items.isEmpty())
    }

    @Test
    fun `times extracted from plain AI text carry a default-date warning`() {
        val items = vm.parseAiResponse("- 08:00 - 09:30: Học lập trình", "phân bổ lịch học").second
        assertEquals(1, items.size)
        assertTrue(items.single().warnings.single().contains("không ghi ngày"))
    }
}
