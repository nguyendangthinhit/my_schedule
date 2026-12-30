package com.example.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Một chặng ở một nơi (quê, Đà Nẵng...), dùng để tô màu lịch.
 * `start_at`, `end_at`: "yyyy-MM-ddTHH:mm" theo giờ Việt Nam; `end_at` không tính vào chặng.
 * Có sẵn cột chung của bảng đồng bộ, nhưng hiện chỉ lưu trên máy vì agent lịch chưa có bảng này.
 */
@Entity(tableName = "stays")
data class StayEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "place_name") val placeName: String,
    @ColumnInfo(name = "start_at") val startAt: String,
    @ColumnInfo(name = "end_at") val endAt: String,
    @ColumnInfo(name = "color_hex") val colorHex: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val dirty: Boolean = true
)
