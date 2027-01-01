package com.example.util

import com.example.models.Stay
import com.example.models.ai.AISuggestedScheduleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Cùng các ca với `agent-core/tests/test_calendar_place_note.py` của agent chính (D-42). */
class PlaceWarningTest {
    private fun stay(place: String, from: String, to: String) =
        Stay("$place$from", place, LocalDateTime.parse(from), LocalDateTime.parse(to), "#22C55E")

    private val stays = listOf(
        stay("Quê", "2027-10-01T00:00", "2027-10-04T09:00"),
        stay("Đà Nẵng", "2027-10-04T09:00", "2027-10-06T00:00"),
        stay("đà nẵng ", "2027-10-06T00:00", "2027-10-08T00:00")
    )

    private fun warning(
        day: Int, start: String, end: String, place: String = "", online: Boolean? = null, among: List<Stay> = stays, note: String = ""
    ): String? = PlaceWarning.of(
        AISuggestedScheduleItem(
            title = "Việc", date = LocalDate.of(2027, 10, day), startTime = LocalTime.parse(start), endTime = LocalTime.parse(end),
            place = place, isOnline = online, reminderNote = note
        ), among
    )

    @Test
    fun somewhereElse() {
        val text = "Việc này ở Đà Nẵng, nhưng lúc đó bạn ở Quê"
        assertEquals(text, warning(2, "09:00", "10:00", "Đà Nẵng"))
        assertEquals(text, warning(2, "00:00", "23:59", "Đà Nẵng", online = false))
    }

    @Test
    fun samePlace_evenWrittenDifferently() {
        listOf("Đà Nẵng", "da nang", "ĐÀ NẴNG", "TP Đà Nẵng", "TP.Đà Nẵng", "Thành phố  Đà Nẵng", "thanh pho da nang")
            .forEach { assertNull(it, warning(5, "12:00", "13:00", it)) }
        assertNull("Hai chặng liền nhau cùng nơi, không đổi nơi", warning(5, "22:30", "23:30", "Đà Nẵng"))
    }

    @Test
    fun marksMatter_whenBothNamesAreRecordedAroundThatDay() {
        val both = listOf(stay("Quế", "2027-10-01T00:00", "2027-10-03T00:00"), stay("Quê", "2027-10-03T00:00", "2027-10-09T00:00"))
        assertEquals("Việc này ở Quê, nhưng lúc đó bạn ở Quế", warning(2, "09:00", "10:00", "Quê", among = both))
        val renamedLongAgo = listOf(stay("Đà Nẵng", "2027-01-01T00:00", "2027-02-01T00:00"), stay("Da Nang", "2027-10-01T00:00", "2027-10-09T00:00"))
        assertNull(warning(4, "09:00", "10:00", "Đà Nẵng", among = renamedLongAgo))
    }

    @Test
    fun noteThatNamesARecordedPlace_isThePlace() {
        assertEquals("Việc này ở Đà Nẵng, nhưng lúc đó bạn ở Quê", warning(3, "09:00", "10:00", note = "Đà Nẵng"))
        assertNull(warning(5, "12:00", "13:00", note = "đà nẵng"))
        assertNull("Phòng học không cho biết thành phố", warning(2, "09:00", "10:00", note = "P. 506, 78A Phan Văn Trị"))
    }

    @Test
    fun overlappingStays_andMoveAtMidnight() {
        val overlap = listOf(
            stay("Vinh", "2027-10-10T00:00", "2027-10-14T00:00"), stay("vinh", "2027-10-11T00:00", "2027-10-12T10:00"),
            stay("Huế", "2027-10-13T08:00", "2027-10-13T12:00")
        )
        assertNull(warning(12, "09:00", "10:00", "Vinh", among = overlap))
        assertEquals("Việc này ở Vinh, nhưng lúc đó bạn ở Vinh và Huế", warning(13, "09:00", "10:00", "Vinh", among = overlap))
        val midnight = listOf(stay("Huế", "2027-10-20T00:00", "2027-10-22T00:00"), stay("Hà Nội", "2027-10-22T00:00", "2027-10-24T00:00"))
        assertEquals("Sát lúc bạn đổi nơi ở (00:00 22/10)", warning(22, "01:00", "02:00", "Hà Nội", among = midnight))
        assertNull(warning(22, "00:00", "23:59", "Hà Nội", among = midnight))
    }

    @Test
    fun closeToAMove() {
        val text = "Sát lúc bạn đổi nơi ở (09:00 04/10)"
        assertEquals(text, warning(4, "10:30", "11:30", "Đà Nẵng"))
        assertEquals(text, warning(4, "06:00", "07:30", "Quê"))
        assertNull("Đủ hai tiếng", warning(4, "11:00", "12:00", "Đà Nẵng"))
        assertNull(warning(4, "06:00", "07:00", "Quê"))
        assertEquals("Sát lúc bạn đổi nơi ở (00:00 08/10)", warning(7, "22:30", "23:30", "Đà Nẵng"))
        assertNull("Việc cả ngày không sát lúc hết ngày", warning(7, "00:00", "23:59", "Đà Nẵng"))
    }

    @Test
    fun closestMoveIsNamed() {
        val day = listOf(
            stay("Quê", "2027-10-10T00:00", "2027-10-11T09:00"), stay("Vinh", "2027-10-11T09:00", "2027-10-11T13:00"),
            stay("Quê", "2027-10-11T13:00", "2027-10-13T00:00")
        )
        assertEquals("Sát lúc bạn đổi nơi ở (13:00 11/10)", warning(11, "10:55", "12:50", "Vinh", among = day))
        assertEquals("Lúc đó bạn ở Quê và Vinh, bạn xem lại địa điểm", warning(11, "00:00", "23:59", online = false, among = day))
    }

    @Test
    fun acrossAMove() {
        val text = "Việc này ở Đà Nẵng, nhưng lúc đó bạn ở Quê và Đà Nẵng"
        assertEquals(text, warning(4, "08:00", "10:00", "Đà Nẵng"))
        assertEquals(text, warning(4, "00:00", "23:59", "Đà Nẵng"))
    }

    @Test
    fun inPersonWithoutAPlace() {
        assertEquals("Lúc đó bạn ở Quê, bạn xem lại địa điểm", warning(2, "09:00", "10:00", online = false))
        assertNull("Không có gì để so", warning(15, "09:00", "10:00", online = false))
    }

    @Test
    fun nothingToSay() {
        assertNull("Online", warning(2, "09:00", "10:00", "Đà Nẵng", online = true))
        assertNull("AI không biết nơi và kiểu gặp", warning(2, "09:00", "10:00"))
        assertNull("Chưa dùng nơi ở", warning(2, "09:00", "10:00", "Đà Nẵng", among = emptyList()))
    }

    @Test
    fun dayWithoutAStay() = assertEquals("Chưa ghi nơi ở lúc đó, bạn kiểm tra lại", warning(15, "09:00", "10:00", "Đà Nẵng"))
}
