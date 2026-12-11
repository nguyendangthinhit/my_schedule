package com.example.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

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

    override fun load(): SyncCredentials? {
        val cipherText = prefs.getString(KEY_DATA, null) ?: return null
        val iv = prefs.getString(KEY_IV, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            val json = JSONObject(String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8))
            SyncCredentials(json.getString("url"), json.getString("token"))
        } catch (e: Exception) {
            // Khoá Keystore mất (xoá dữ liệu bảo mật, đổi khoá màn hình...): coi như chưa kết nối, quét lại QR
            Log.w(TAG, "Không đọc được thông tin đồng bộ: ${e.javaClass.simpleName}")
            null
        }
    }

    override fun save(credentials: SyncCredentials) {
        val plain = JSONObject().put("url", credentials.baseUrl).put("token", credentials.token).toString()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_DATA, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val TAG = "CalendarSync"
        const val PREFS = "calendar_sync_credentials"
        const val KEY_DATA = "data"
        const val KEY_IV = "iv"
        const val KEY_ALIAS = "calendar_sync_credentials_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
