package com.example.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * Dòng bị agent lịch trả `rejected` khi đẩy lên (doc 14 mục 4.1). Chỉ cục bộ, không đồng bộ.
 * Dòng có cùng (`table_name`, `row_id`, `updated_at`) không được gửi lại; người dùng sửa dòng
 * (đổi `updated_at`) thì dòng tự được gửi lại ở lần đồng bộ sau.
 */
@Entity(tableName = "sync_rejections", primaryKeys = ["table_name", "row_id"])
data class SyncRejectionEntity(
    @ColumnInfo(name = "table_name") val tableName: String,
    @ColumnInfo(name = "row_id") val rowId: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val error: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)
