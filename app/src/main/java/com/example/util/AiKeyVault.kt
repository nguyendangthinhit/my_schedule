package com.example.util

import android.content.SharedPreferences
import android.util.Log

/** Nơi lưu key của một nhà cung cấp. [plainNames]: tên các mục lưu key dạng thô của bản app cũ, mới nhất trước. */
enum class AiKeySlot(val encryptedName: String, val plainNames: List<String>) {
    GEMINI("encrypted_gemini_api_keys", listOf("custom_gemini_api_keys", "custom_gemini_api_key")),
    GROQ("encrypted_groq_api_keys", listOf("custom_groq_api_keys"))
}

/** Đọc/ghi key AI đã mã hoá trong SharedPreferences và chuyển key dạng thô của bản app cũ sang dạng mã hoá. */
class AiKeyVault(private val cipher: TextCipher) {

    @Synchronized
    fun read(prefs: SharedPreferences, slot: AiKeySlot): String {
        // Còn mục dạng thô nghĩa là chưa chuyển được sang dạng mã hoá: vẫn dùng để người dùng không mất key
        readPlain(prefs, slot)?.let { return it }
        val data = prefs.getString(slot.encryptedName, null) ?: return ""
        val iv = prefs.getString(slot.ivName, null) ?: return ""
        return try {
            cipher.decrypt(EncryptedText(data, iv))
        } catch (e: Exception) {
            // Khoá Keystore mất (khôi phục sang máy khác...): coi như chưa có key, người dùng nhập lại
            Log.w(TAG, "Không giải mã được key ${slot.name}: ${e.javaClass.simpleName}")
            ""
        }
    }

    /**
     * Trả về false khi [keys] sẽ mất lúc đóng app vì không mã hoá được: khi đó không ghi gì, dữ liệu cũ giữ nguyên,
     * không bao giờ lưu dạng thô.
     * Thử giải mã lại trước khi ghi vì bản cũ bị xoá ngay trong lần ghi này.
     */
    @Synchronized
    fun write(prefs: SharedPreferences, slot: AiKeySlot, keys: String): Boolean {
        val editor = prefs.edit()
        slot.plainNames.forEach { editor.remove(it) }
        if (keys.isBlank()) {
            editor.remove(slot.encryptedName).remove(slot.ivName).apply()
            return true
        }
        return try {
            val encrypted = cipher.encrypt(keys)
            check(cipher.decrypt(encrypted) == keys) { "Giải mã lại không khớp" }
            editor.putString(slot.encryptedName, encrypted.data).putString(slot.ivName, encrypted.iv).apply()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Không mã hoá được key ${slot.name}: ${e.javaClass.simpleName}")
            readPlain(prefs, slot) == keys // key của bản app cũ chưa chuyển được thì vẫn còn trên máy
        }
    }

    /** Mã hoá key dạng thô của bản app cũ. Lỗi thì giữ nguyên và thử lại ở lần mở app sau. */
    @Synchronized
    fun migratePlainKeys(prefs: SharedPreferences) {
        AiKeySlot.entries.forEach { slot ->
            readPlain(prefs, slot)?.let { write(prefs, slot, it) }
        }
    }

    private fun readPlain(prefs: SharedPreferences, slot: AiKeySlot): String? =
        slot.plainNames.firstNotNullOfOrNull { name -> prefs.getString(name, null)?.trim()?.takeIf { it.isNotBlank() } }

    private val AiKeySlot.ivName get() = "${encryptedName}_iv"

    private companion object {
        const val TAG = "AiKeyVault"
    }
}
