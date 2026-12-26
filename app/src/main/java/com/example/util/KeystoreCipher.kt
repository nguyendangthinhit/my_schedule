package com.example.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Bản mã và IV, đều dạng Base64. */
data class EncryptedText(val data: String, val iv: String)

interface TextCipher {
    fun encrypt(plain: String): EncryptedText
    fun decrypt(encrypted: EncryptedText): String
}

/**
 * Mã hoá AES-GCM bằng khoá trong Android Keystore (khoá không rời phần cứng/hệ thống).
 * Cả hai hàm ném lỗi khi Keystore hỏng hoặc khoá đã mất; nơi gọi tự quyết định xử lý.
 */
class KeystoreCipher(private val alias: String) : TextCipher {

    override fun encrypt(plain: String): EncryptedText {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return EncryptedText(Base64.encodeToString(data, Base64.NO_WRAP), Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
    }

    override fun decrypt(encrypted: EncryptedText): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(128, Base64.decode(encrypted.iv, Base64.NO_WRAP))
        // Không tạo khoá mới ở đây: khoá mới không giải mã được dữ liệu cũ
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(findKey()) { "Không có khoá $alias" }, spec)
        return String(cipher.doFinal(Base64.decode(encrypted.data, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    /** Dùng `getKey`, không dùng `getEntry`: `getEntry` trả null cả khi Keystore lỗi tạm thời, khoá cũ sẽ bị tạo đè. */
    private fun findKey(): SecretKey? =
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.getKey(alias, null) as? SecretKey

    private fun getOrCreateKey(): SecretKey {
        findKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
