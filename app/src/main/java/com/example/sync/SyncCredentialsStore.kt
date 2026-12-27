package com.example.sync

import android.content.Context
import android.util.Log
import com.example.util.EncryptedText
import com.example.util.KeystoreCipher
import org.json.JSONObject

/** Địa chỉ agent lịch + token đồng bộ, lấy từ mã QR (doc 14 mục 8.1). */
data class SyncCredentials(val baseUrl: String, val token: String) {
    override fun toString(): String = "SyncCredentials(baseUrl=$baseUrl, token=***)" // không lộ token ra log
}

interface SyncCredentialsStore {
    fun load(): SyncCredentials?
    fun save(credentials: SyncCredentials)
    fun clear()
}

/**
 * Lưu url + token mã hoá AES-GCM bằng khoá trong Android Keystore (khoá không rời phần cứng/hệ thống);
 * bản mã để trong SharedPreferences riêng. Không dùng BuildConfig, không vào git (doc 14 mục 8.2).
 */
class KeystoreSyncCredentialsStore(context: Context) : SyncCredentialsStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val cipher = KeystoreCipher(KEY_ALIAS)

    override fun load(): SyncCredentials? {
        val cipherText = prefs.getString(KEY_DATA, null) ?: return null
        val iv = prefs.getString(KEY_IV, null) ?: return null
        return try {
            val json = JSONObject(cipher.decrypt(EncryptedText(cipherText, iv)))
            SyncCredentials(json.getString("url"), json.getString("token"))
        } catch (e: Exception) {
            // Khoá Keystore mất (xoá dữ liệu bảo mật, đổi khoá màn hình...): coi như chưa kết nối, quét lại QR
            Log.w(TAG, "Không đọc được thông tin đồng bộ: ${e.javaClass.simpleName}")
            null
        }
    }

    override fun save(credentials: SyncCredentials) {
        val plain = JSONObject().put("url", credentials.baseUrl).put("token", credentials.token).toString()
        val encrypted = cipher.encrypt(plain)
        prefs.edit()
            .putString(KEY_DATA, encrypted.data)
            .putString(KEY_IV, encrypted.iv)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    internal companion object {
        private const val TAG = "CalendarSync"
        const val PREFS = "calendar_sync_credentials"
        private const val KEY_DATA = "data"
        private const val KEY_IV = "iv"
        private const val KEY_ALIAS = "calendar_sync_credentials_key"
    }
}
