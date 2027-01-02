package com.example.data.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.entities.NoteEntity
import kotlinx.coroutines.flow.Flow

/** Truy vấn của màn Ghi chú; phần đồng bộ ở `SyncDao`. Mọi lần sửa đều tăng `updated_at`, kể cả khi đồng hồ máy chậm. */
@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE deleted_at IS NULL ORDER BY is_pinned DESC, updated_at DESC, id")
    fun observeNotes(): Flow<List<NoteEntity>>

    /** Ghi chú đã xoá hẳn chỉ còn cái vỏ rỗng, không hiện ở đâu cả. */
    @Query("SELECT * FROM notes WHERE deleted_at IS NOT NULL AND (title <> '' OR body <> '') ORDER BY deleted_at DESC, id")
    fun observeTrash(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observe(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun find(id: String): NoteEntity?

    @Upsert
    suspend fun upsert(note: NoteEntity)

    @Query("""UPDATE notes SET deleted_at = :now, updated_at = MAX(:now, updated_at + 1), dirty = 1
        WHERE id = :id AND deleted_at IS NULL""")
    suspend fun moveToTrash(id: String, now: Long): Int

    /** Nơi khác vừa xoá hẳn thì không còn chữ để khôi phục. */
    @Query("""UPDATE notes SET deleted_at = NULL, updated_at = MAX(:now, updated_at + 1), dirty = 1
        WHERE id = :id AND deleted_at IS NOT NULL AND (title <> '' OR body <> '')""")
    suspend fun restore(id: String, now: Long): Int

    @Query("""UPDATE notes SET title = '', body = '', label = NULL, updated_at = MAX(:now, updated_at + 1), dirty = 1
        WHERE id = :id AND deleted_at IS NOT NULL""")
    suspend fun deleteForever(id: String, now: Long): Int
}
