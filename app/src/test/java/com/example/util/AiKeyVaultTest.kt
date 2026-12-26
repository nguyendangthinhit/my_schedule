package com.example.util

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Key AI không được nằm dạng thô trong SharedPreferences, và key của bản app cũ không được mất khi chuyển đổi. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiKeyVaultTest {

    /** Robolectric không có Android Keystore; phần Keystore thật phải thử trên điện thoại. */
    private class FakeCipher : TextCipher {
        var broken = false
        var wrongDecrypt = false

        override fun encrypt(plain: String): EncryptedText {
            check(!broken) { "Keystore hỏng" }
            return EncryptedText(plain.reversed(), "iv")
        }

        override fun decrypt(encrypted: EncryptedText): String {
            check(!broken) { "Keystore hỏng" }
            return if (wrongDecrypt) "sai" else encrypted.data.reversed()
        }
    }

    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("gemini_ai_prefs", Context.MODE_PRIVATE)
    private val cipher = FakeCipher()
    private val realVault = AiConfigHelper.keyVault

    @Before
    fun setUp() {
        AiConfigHelper.keyVault = AiKeyVault(cipher)
        forgetKeysInMemory()
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        AiConfigHelper.keyVault = realVault
        forgetKeysInMemory()
    }

    /** Như khi mở lại app: key phải đọc từ máy. */
    private fun forgetKeysInMemory() {
        AiConfigHelper.setInMemoryKeys("")
        AiConfigHelper.setInMemoryGroqKeys("")
    }

    private fun assertNotStoredPlain(vararg keys: String) {
        val stored = prefs.all.values.joinToString("\n")
        keys.forEach { assertFalse("$it nằm dạng thô", stored.contains(it)) }
    }

    @Test
    fun savedKeysAreEncryptedAndReadBack() {
        assertTrue(AiConfigHelper.smartSaveKeysInput(app, "gsk_one AIza_two"))
        forgetKeysInMemory()
        assertNotStoredPlain("gsk_one", "AIza_two")
        assertTrue("gsk_one" in AiConfigHelper.getAllConfiguredGroqKeys(app))
        assertTrue("AIza_two" in AiConfigHelper.getAllConfiguredKeys(app))
    }

    @Test
    fun plainKeysOfOldVersionAreEncryptedWithoutLoss() {
        prefs.edit().putString("custom_gemini_api_keys", "AIza_a\nAIza_b").putString("custom_groq_api_keys", "gsk_a").commit()
        AiConfigHelper.encryptSavedPlainKeys(app)
        assertNotStoredPlain("AIza_a", "AIza_b", "gsk_a")
        assertEquals("AIza_a\nAIza_b", AiConfigHelper.getRawSavedKeys(app))
        assertEquals("gsk_a", AiConfigHelper.getRawSavedGroqKeys(app))
    }

    @Test
    fun oldestSingleKeyIsEncryptedToo() {
        prefs.edit().putString("custom_gemini_api_key", "AIza_old").commit()
        AiConfigHelper.encryptSavedPlainKeys(app)
        assertNotStoredPlain("AIza_old")
        assertEquals("AIza_old", AiConfigHelper.getRawSavedKeys(app))
    }

    @Test
    fun plainKeyIsKeptWhenEncryptionFails() {
        for (breakIt in listOf<() -> Unit>({ cipher.broken = true }, { cipher.broken = false; cipher.wrongDecrypt = true })) {
            breakIt()
            prefs.edit().putString("custom_groq_api_keys", "gsk_a").commit()
            AiConfigHelper.encryptSavedPlainKeys(app)
            assertEquals("gsk_a", AiConfigHelper.getRawSavedGroqKeys(app))
            assertTrue("Lưu lại đúng key đó thì không báo là mất", AiConfigHelper.saveRawGroqKeysInput(app, "gsk_a"))
        }
    }

    @Test
    fun newKeyIsNeverStoredPlainWhenEncryptionFails() {
        cipher.broken = true
        assertFalse(AiConfigHelper.saveRawGroqKeysInput(app, "gsk_new"))
        assertNotStoredPlain("gsk_new")
        assertTrue("Vẫn dùng được tới khi đóng app", "gsk_new" in AiConfigHelper.getAllConfiguredGroqKeys(app))
    }

    @Test
    fun lostKeystoreKeyMeansNoKeyInsteadOfCrash() {
        assertTrue(AiConfigHelper.saveRawGroqKeysInput(app, "gsk_one"))
        assertEquals("gsk_one", AiConfigHelper.getRawSavedGroqKeys(app))
        cipher.broken = true
        assertEquals("", AiConfigHelper.getRawSavedGroqKeys(app))
    }

    @Test
    fun addingKeyKeepsTheOthersEvenWhenTheyCannotBeRead() {
        AiConfigHelper.smartSaveKeysInput(app, "gsk_one")
        AiConfigHelper.smartSaveKeysInput(app, "gsk_two")
        assertEquals("gsk_one\ngsk_two", AiConfigHelper.getRawSavedGroqKeys(app))
        cipher.broken = true
        AiConfigHelper.smartSaveKeysInput(app, "gsk_three")
        assertTrue(AiConfigHelper.getAllConfiguredGroqKeys(app).containsAll(listOf("gsk_one", "gsk_two", "gsk_three")))
    }

    @Test
    fun savingBlankRemovesEveryStoredKey() {
        prefs.edit().putString("custom_gemini_api_key", "AIza_old").commit()
        AiConfigHelper.saveRawKeysInput(app, "AIza_new")
        AiConfigHelper.saveRawKeysInput(app, "")
        assertEquals("", AiConfigHelper.getRawSavedKeys(app))
    }
}
