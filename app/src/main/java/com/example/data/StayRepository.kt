package com.example.data

import androidx.room.withTransaction
import com.example.data.dao.StayDao
import com.example.data.entities.StayEntity
import com.example.models.Stay
import com.example.models.StayCalendar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDateTime

sealed interface StaySaveResult {
    data object Saved : StaySaveResult
    data object BlankPlace : StaySaveResult
    data object EndNotAfterStart : StaySaveResult
    /** Không thể ở hai nơi cùng lúc: [existing] là chặng đang chiếm khoảng thời gian đó. */
    data class Overlaps(val existing: Stay) : StaySaveResult
}

/** Các chặng nơi ở, lưu trong Room và đồng bộ với agent lịch. [onLocalWrite] được gọi sau mỗi lần người dùng ghi. */
class StayRepository(
    private val db: AppDatabase,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val onLocalWrite: () -> Unit = {}
) {
    private val dao: StayDao get() = db.stayDao()

    val stays: Flow<List<Stay>> get() = dao.observeStays().map { rows -> rows.mapNotNull { it.toStayOrNull() } }

    /** Thêm chặng mới ([id] null) hoặc sửa chặng có sẵn. Các chặng khác cùng nơi được đổi theo màu mới. */
    suspend fun save(
        id: String?,
        placeName: String,
        start: LocalDateTime,
        end: LocalDateTime,
        colorHex: String
    ): StaySaveResult {
        val place = placeName.trim()
        if (place.isEmpty()) return StaySaveResult.BlankPlace
        if (!end.isAfter(start)) return StaySaveResult.EndNotAfterStart

        val result = db.withTransaction {
            val rows = dao.getStays()
            val others = rows.filter { it.id != id }
            val clash = StayCalendar.overlapping(others.mapNotNull { it.toStayOrNull() }, start, end).firstOrNull()
            if (clash != null) return@withTransaction StaySaveResult.Overlaps(clash)

            val time = now()
            val current = rows.firstOrNull { it.id == id }
            val saved = (current ?: StayEntity(placeName = place, startAt = "", endAt = "", colorHex = colorHex, createdAt = time)).copy(
                placeName = place,
                startAt = start.toString(),
                endAt = end.toString(),
                colorHex = colorHex,
                updatedAt = stampAfter(current?.updatedAt, time),
                dirty = true
            )
            val recolored = others
                .filter { StayCalendar.samePlace(it.placeName, place) && !it.colorHex.equals(colorHex, ignoreCase = true) }
                .map { it.copy(colorHex = colorHex, updatedAt = stampAfter(it.updatedAt, time), dirty = true) }
            dao.upsert(recolored + saved)
            StaySaveResult.Saved
        }
        if (result == StaySaveResult.Saved) onLocalWrite()
        return result
    }

    suspend fun delete(id: String) {
        dao.softDelete(id, now())
        onLocalWrite()
    }
}

/** Null nếu mốc thời gian không đọc được, để một dòng hỏng không làm sập màn lịch. */
private fun StayEntity.toStayOrNull(): Stay? = try {
    Stay(id, placeName, LocalDateTime.parse(startAt), LocalDateTime.parse(endAt), colorHex)
} catch (_: java.time.format.DateTimeParseException) {
    null
}
