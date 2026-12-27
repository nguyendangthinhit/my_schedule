package com.example.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Trạng thái đồng bộ cục bộ: con trỏ kéo từng bảng, cờ token bị từ chối, kết quả lần chạy cuối. */
interface SyncStateStore {
    suspend fun getCursor(table: String): String?
    suspend fun setCursor(table: String, cursor: String)
    suspend fun isAuthFailed(): Boolean
    suspend fun setAuthFailed(failed: Boolean)
    suspend fun recordRun(atMillis: Long, ok: Boolean, message: String)
    /** Kết nối mới (quét QR): bỏ cờ 401 và mọi con trỏ, lần đồng bộ sau kéo lại toàn bộ (an toàn, idempotent). */
    suspend fun resetForNewConnection()
    suspend fun setClockSkew(skewMs: Long?)
}

/** Ảnh chụp trạng thái cho màn Cài đặt (doc 14 mục 4.4). */
data class SyncStatusSnapshot(
    val lastRunAt: Long?,
    val lastRunOk: Boolean?,
    val lastRunMessage: String?,
    val authFailed: Boolean,
    val clockSkewMs: Long?
)

internal const val SYNC_STATE_STORE = "calendar_sync_state"

private val Context.syncDataStore: DataStore<Preferences> by preferencesDataStore(name = SYNC_STATE_STORE)

/** Lưu bằng DataStore (doc 14 mục 4.2). Con trỏ là chuỗi server đưa, app chỉ lưu và gửi lại. */
class DataStoreSyncStateStore(context: Context) : SyncStateStore {
    private val store = context.applicationContext.syncDataStore

    override suspend fun getCursor(table: String): String? = store.data.first()[cursorKey(table)]

    override suspend fun setCursor(table: String, cursor: String) {
        store.edit { it[cursorKey(table)] = cursor }
    }

    override suspend fun isAuthFailed(): Boolean = store.data.first()[AUTH_FAILED] ?: false

    override suspend fun setAuthFailed(failed: Boolean) {
        store.edit { it[AUTH_FAILED] = failed }
    }

    override suspend fun recordRun(atMillis: Long, ok: Boolean, message: String) {
        store.edit {
            it[LAST_RUN_AT] = atMillis
            it[LAST_RUN_OK] = ok
            it[LAST_RUN_MESSAGE] = message
        }
    }

    override suspend fun resetForNewConnection() {
        store.edit { prefs ->
            prefs[AUTH_FAILED] = false
            prefs.asMap().keys.filter { it.name.startsWith("cursor_") }.forEach { prefs.remove(it) }
        }
    }

    override suspend fun setClockSkew(skewMs: Long?) {
        store.edit { if (skewMs == null) it.remove(CLOCK_SKEW) else it[CLOCK_SKEW] = skewMs }
    }

    val snapshot: Flow<SyncStatusSnapshot> = store.data.map {
        SyncStatusSnapshot(it[LAST_RUN_AT], it[LAST_RUN_OK], it[LAST_RUN_MESSAGE], it[AUTH_FAILED] ?: false, it[CLOCK_SKEW])
    }

    private fun cursorKey(table: String) = stringPreferencesKey("cursor_$table")

    private companion object {
        val AUTH_FAILED = booleanPreferencesKey("auth_failed")
        val LAST_RUN_AT = longPreferencesKey("last_run_at")
        val LAST_RUN_OK = booleanPreferencesKey("last_run_ok")
        val LAST_RUN_MESSAGE = stringPreferencesKey("last_run_message")
        val CLOCK_SKEW = longPreferencesKey("clock_skew_ms")
    }
}
