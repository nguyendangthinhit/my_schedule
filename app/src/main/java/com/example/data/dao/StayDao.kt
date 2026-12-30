package com.example.data.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.entities.StayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StayDao {
    @Query("SELECT * FROM stays WHERE deleted_at IS NULL ORDER BY start_at ASC")
    fun observeStays(): Flow<List<StayEntity>>

    @Query("SELECT * FROM stays WHERE deleted_at IS NULL ORDER BY start_at ASC")
    suspend fun getStays(): List<StayEntity>

    @Upsert
    suspend fun upsert(stays: List<StayEntity>)

    @Query("UPDATE stays SET deleted_at = :now, updated_at = MAX(:now, updated_at + 1), dirty = 1 WHERE id = :id AND deleted_at IS NULL")
    suspend fun softDelete(id: String, now: Long)
}
