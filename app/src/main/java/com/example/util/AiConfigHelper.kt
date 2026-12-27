package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.BuildConfig
import com.example.network.GeminiApiService
import com.example.network.GroqApiService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class AiProvider(val key: String, val displayName: String, val subtitle: String, val iconBadge: String) {
    GROQ("groq", "Groq Cloud (LPU)", "Siêu tốc ~300 tok/s • Không lo cao tải server", "🚀"),
    GEMINI("gemini", "Google Gemini", "Đa năng • Phân tích lịch trình thông minh", "⚡")
}

data class AiModelInfo(
    val id: String,
    val provider: AiProvider,
    val displayName: String,
    val description: String,
    val isRecommended: Boolean = false
)

data class ApiKeyInfo(
    val key: String,
    val isRateLimited: Boolean = false,
    val rateLimitedUntil: Long = 0L,
    /** Lần gọi gần nhất nhà cung cấp từ chối key này (sai, hết hạn, bị thu hồi). */
    val isInvalid: Boolean = false,
    val isFromBuildConfig: Boolean = false,
    val provider: AiProvider = AiProvider.GEMINI
) {
    val maskedKey: String
        get() = if (key.length > 8) "${key.take(4)}...${key.takeLast(4)}" else key

    val hasProblem: Boolean
        get() = isInvalid || isRateLimited

    val statusLabel: String
        get() = when {
            isInvalid -> "🔴 Key không hợp lệ"
            isRateLimited -> "🔴 Rate Limit"
            else -> "🟢 Sẵn sàng"
        }
}

object AiConfigHelper {
    private const val TAG = "AiConfigHelper"
    internal const val PREFS_NAME = "gemini_ai_prefs"

    // Storage Keys
    private const val KEY_SELECTED_PROVIDER = "selected_ai_provider"
    private const val KEY_SELECTED_MODEL = "selected_ai_model"

    // Supported Models Catalog
    val AVAILABLE_MODELS = listOf(
        // Groq Models
        AiModelInfo(
            id = GroqApiService.MODEL_GPT_OSS_120B,
            provider = AiProvider.GROQ,
            displayName = "Groq GPT-OSS 120B",
            description = "Mạnh nhất, suy luận lịch trình chuẩn xác, tốc độ cực nhanh, không lo cao tải server",
            isRecommended = true
        ),
        AiModelInfo(
            id = GroqApiService.MODEL_GPT_OSS_20B,
            provider = AiProvider.GROQ,
            displayName = "Groq GPT-OSS 20B",
            description = "Nhẹ và nhanh, thích hợp hội thoại ngắn",
            isRecommended = false
        ),

        // Gemini Models (Chỉ giữ 3.5 Flash Lite và 3.1 Flash Lite)
        AiModelInfo(
            id = GeminiApiService.MODEL_GEMINI_3_5_FLASH_LITE,
            provider = AiProvider.GEMINI,
            displayName = "Gemini 3.5 Flash Lite",
            description = "Mô hình Gemini mặc định tối ưu, xử lý ngôn ngữ tự nhiên và phân tích thời gian biểu",
            isRecommended = true
        ),
        AiModelInfo(
            id = GeminiApiService.MODEL_GEMINI_3_1_FLASH_LITE,
            provider = AiProvider.GEMINI,
            displayName = "Gemini 3.1 Flash Lite (Preview)",
            description = "Bản xem trước thử nghiệm thế hệ mới, dự phòng khi 3.5 gặp sự cố",
            isRecommended = false
        )
    )

    @Volatile
    private var inMemoryGeminiKeys: List<String>? = null

    @Volatile
    private var inMemoryGroqKeys: List<String>? = null

    /** Test thay bằng bộ mã hoá giả: Robolectric không có Android Keystore. */
    internal var keyVault = AiKeyVault(KeystoreCipher("ai_api_keys_key"))

    private val rateLimitedKeys = ConcurrentHashMap<String, Long>() // Key -> Expiration timestamp
    private val invalidKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val activeGeminiKeyIndex = AtomicInteger(0)
    private val activeGroqKeyIndex = AtomicInteger(0)

    // Cooldown duration for rate limited key (e.g. 2 minutes)
    private const val RATE_LIMIT_COOLDOWN_MS = 2 * 60 * 1000L

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // -------------------------------------------------------------
    // Provider & Model Selection
    // -------------------------------------------------------------

    fun getSelectedProvider(context: Context): AiProvider {
        val saved = getPrefs(context).getString(KEY_SELECTED_PROVIDER, null)
        if (saved != null) {
            return try {
                AiProvider.valueOf(saved)
            } catch (_: Exception) {
                if (saved.equals("groq", ignoreCase = true)) AiProvider.GROQ else AiProvider.GEMINI
            }
        }
        // If user already has a Groq key configured, default to GROQ, else GEMINI
        val hasGroq = getAllConfiguredGroqKeys(context).isNotEmpty()
        return if (hasGroq) AiProvider.GROQ else AiProvider.GEMINI
    }

    fun setSelectedProvider(context: Context, provider: AiProvider) {
        getPrefs(context).edit().putString(KEY_SELECTED_PROVIDER, provider.name).apply()
        Log.d(TAG, "Selected AI Provider: ${provider.name}")
    }

    fun getSelectedModel(context: Context): String {
        val provider = getSelectedProvider(context)
        val saved = getPrefs(context).getString(KEY_SELECTED_MODEL, null)
        if (!saved.isNullOrBlank()) {
            // Verify model matches current provider
            val modelMatches = AVAILABLE_MODELS.any { it.id == saved && it.provider == provider }
            if (modelMatches) return saved
        }
        // Default based on provider
        return if (provider == AiProvider.GROQ) {
            GroqApiService.MODEL_GPT_OSS_120B
        } else {
            GeminiApiService.MODEL_GEMINI_3_5_FLASH_LITE
        }
    }

    fun setSelectedModel(context: Context, modelId: String) {
        getPrefs(context).edit().putString(KEY_SELECTED_MODEL, modelId).apply()
        Log.d(TAG, "Selected AI Model: $modelId")
    }

    // -------------------------------------------------------------
    // Gemini Keys Management
    // -------------------------------------------------------------

    fun getRawSavedKeys(context: Context): String {
        return keyVault.read(getPrefs(context), AiKeySlot.GEMINI)
    }

    /** Mã hoá key do bản app cũ lưu dạng thô. Gọi khi mở app, ngoài luồng giao diện. */
    fun encryptSavedPlainKeys(context: Context) {
        keyVault.migratePlainKeys(getPrefs(context))
    }

    /** Trả về false khi máy không mã hoá được: key chỉ dùng được tới khi đóng app. */
    fun saveRawKeysInput(context: Context, rawInput: String): Boolean {
        val parsedKeys = parseKeysString(rawInput)
        inMemoryGeminiKeys = parsedKeys
        invalidKeys.removeAll(parsedKeys.toSet())
        activeGeminiKeyIndex.set(0)

        val joined = parsedKeys.joinToString("\n")
        return keyVault.write(getPrefs(context), AiKeySlot.GEMINI, joined)
    }

    fun saveApiKey(context: Context, key: String) {
        saveRawKeysInput(context, key)
    }

    fun setInMemoryKey(key: String) {
        setInMemoryKeys(key)
    }

    fun setInMemoryKeys(keysInput: String) {
        inMemoryGeminiKeys = parseKeysString(keysInput)
        activeGeminiKeyIndex.set(0)
    }

    fun getAllConfiguredKeys(context: Context? = null): List<String> {
        val resultList = mutableListOf<String>()

        inMemoryGeminiKeys?.let { keys ->
            if (keys.isNotEmpty()) resultList.addAll(keys)
        }

        if (resultList.isEmpty() && context != null) {
            val savedRaw = getRawSavedKeys(context)
            val savedList = parseKeysString(savedRaw)
            if (savedList.isNotEmpty()) {
                inMemoryGeminiKeys = savedList
                resultList.addAll(savedList)
            }
        }

        val buildKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (_: Exception) {
            ""
        }?.trim()

        if (!buildKey.isNullOrBlank() && buildKey != "null" && buildKey != "GEMINI_API_KEY_DEFAULT_VALUE" && !buildKey.startsWith("your_api_key")) {
            if (!resultList.contains(buildKey)) {
                resultList.add(buildKey)
            }
        }

        return resultList.distinct()
    }

    fun getEffectiveApiKey(context: Context? = null): String {
        val keys = getAllConfiguredKeys(context)
        if (keys.isEmpty()) return ""

        val now = System.currentTimeMillis()
        for (i in keys.indices) {
            val idx = (activeGeminiKeyIndex.get() + i) % keys.size
            val key = keys[idx]
            val blockedUntil = rateLimitedKeys[key] ?: 0L
            if (blockedUntil <= now) {
                return key
            }
        }

        val fallbackIdx = activeGeminiKeyIndex.get() % keys.size
        return keys[fallbackIdx]
    }

    // -------------------------------------------------------------
    // Groq Keys Management
    // -------------------------------------------------------------

    fun getRawSavedGroqKeys(context: Context): String {
        return keyVault.read(getPrefs(context), AiKeySlot.GROQ)
    }

    /** Trả về false như [saveRawKeysInput]. */
    fun saveRawGroqKeysInput(context: Context, rawInput: String): Boolean {
        val parsedKeys = parseKeysString(rawInput)
        inMemoryGroqKeys = parsedKeys
        invalidKeys.removeAll(parsedKeys.toSet())
        activeGroqKeyIndex.set(0)

        val joined = parsedKeys.joinToString("\n")
        return keyVault.write(getPrefs(context), AiKeySlot.GROQ, joined)
    }

    fun setInMemoryGroqKeys(keysInput: String) {
        inMemoryGroqKeys = parseKeysString(keysInput)
        activeGroqKeyIndex.set(0)
    }

    fun getAllConfiguredGroqKeys(context: Context? = null): List<String> {
        val resultList = mutableListOf<String>()

        inMemoryGroqKeys?.let { keys ->
            if (keys.isNotEmpty()) resultList.addAll(keys)
        }

        if (resultList.isEmpty() && context != null) {
            val savedRaw = getRawSavedGroqKeys(context)
            val savedList = parseKeysString(savedRaw)
            if (savedList.isNotEmpty()) {
                inMemoryGroqKeys = savedList
                resultList.addAll(savedList)
            }
        }

        val buildKey = try {
            BuildConfig::class.java.getField("GROQ_API_KEY").get(null) as? String
        } catch (_: Throwable) {
            ""
        }?.trim()

        if (!buildKey.isNullOrBlank() && buildKey != "null" && buildKey != "GROQ_API_KEY_DEFAULT_VALUE" && !buildKey.startsWith("your_")) {
            if (!resultList.contains(buildKey)) {
                resultList.add(buildKey)
            }
        }

        return resultList.distinct()
    }

    fun getEffectiveGroqKey(context: Context? = null): String {
        val keys = getAllConfiguredGroqKeys(context)
        if (keys.isEmpty()) return ""

        val now = System.currentTimeMillis()
        for (i in keys.indices) {
            val idx = (activeGroqKeyIndex.get() + i) % keys.size
            val key = keys[idx]
            val blockedUntil = rateLimitedKeys[key] ?: 0L
            if (blockedUntil <= now) {
                return key
            }
        }

        val fallbackIdx = activeGroqKeyIndex.get() % keys.size
        return keys[fallbackIdx]
    }

    // -------------------------------------------------------------
    // Smart Key Auto-Detection & Unified Info List
    // -------------------------------------------------------------

    /**
     * Smart save: Automatically routes keys starting with `gsk_` to Groq,
     * and keys starting with `AIza` to Gemini. Otherwise saves to active provider.
     * Trả về false như [saveRawKeysInput].
     */
    fun smartSaveKeysInput(context: Context, rawInput: String): Boolean {
        var saved = true
        val allKeys = parseKeysString(rawInput)
        val groqKeys = mutableListOf<String>()
        val geminiKeys = mutableListOf<String>()

        allKeys.forEach { key ->
            when {
                key.startsWith("gsk_", ignoreCase = true) -> groqKeys.add(key)
                key.startsWith("AIza", ignoreCase = true) -> geminiKeys.add(key)
                else -> {
                    val currentProvider = getSelectedProvider(context)
                    if (currentProvider == AiProvider.GROQ) {
                        groqKeys.add(key)
                    } else {
                        geminiKeys.add(key)
                    }
                }
            }
        }

        if (groqKeys.isNotEmpty()) {
            // Gộp cả key trong bộ nhớ: key trên máy có thể đang không đọc được
            val existing = inMemoryGroqKeys.orEmpty() + parseKeysString(getRawSavedGroqKeys(context))
            val combined = (existing + groqKeys).distinct()
            saved = saveRawGroqKeysInput(context, combined.joinToString("\n"))
        }

        if (geminiKeys.isNotEmpty()) {
            val existing = inMemoryGeminiKeys.orEmpty() + parseKeysString(getRawSavedKeys(context))
            val combined = (existing + geminiKeys).distinct()
            saved = saveRawKeysInput(context, combined.joinToString("\n")) && saved
        }
        return saved
    }

    fun parseKeysString(input: String): List<String> {
        if (input.isBlank()) return emptyList()
        return input.split("\n", ",", ";", " ")
            .map { it.trim() }
            .filter { key ->
                key.isNotBlank() &&
                        key != "null" &&
                        key != "GEMINI_API_KEY_DEFAULT_VALUE" &&
                        key != "GROQ_API_KEY_DEFAULT_VALUE" &&
                        !key.startsWith("your_")
            }
            .distinct()
    }

    fun getApiKeyInfoList(context: Context? = null, provider: AiProvider = AiProvider.GEMINI): List<ApiKeyInfo> {
        val now = System.currentTimeMillis()
        val keys = if (provider == AiProvider.GROQ) getAllConfiguredGroqKeys(context) else getAllConfiguredKeys(context)

        val buildKey = if (provider == AiProvider.GEMINI) {
            try { BuildConfig.GEMINI_API_KEY } catch (_: Exception) { "" }?.trim()
        } else {
            try { BuildConfig::class.java.getField("GROQ_API_KEY").get(null) as? String } catch (_: Throwable) { "" }?.trim()
        }

        return keys.map { key ->
            val blockedUntil = rateLimitedKeys[key] ?: 0L
            val isBlocked = blockedUntil > now
            val isBuildKey = (key == buildKey)
            ApiKeyInfo(
                key = key,
                isRateLimited = isBlocked,
                rateLimitedUntil = blockedUntil,
                isInvalid = key in invalidKeys,
                isFromBuildConfig = isBuildKey,
                provider = provider
            )
        }
    }

    // -------------------------------------------------------------
    // Execution with Key Rotation
    // -------------------------------------------------------------

    suspend fun <T> executeWithKeyRotation(
        context: Context? = null,
        block: suspend (apiKey: String) -> T
    ): T = runWithKeys("Gemini", getAllConfiguredKeys(context), activeGeminiKeyIndex, block)

    suspend fun <T> executeGroqWithKeyRotation(
        context: Context? = null,
        block: suspend (apiKey: String) -> T
    ): T = runWithKeys("Groq", getAllConfiguredGroqKeys(context), activeGroqKeyIndex, block)

    /**
     * Thử lần lượt từng key: key đang dùng trước, key bị giới hạn hoặc bị từ chối sau cùng.
     * Mọi key đều lỗi thì ném lỗi không phải "key sai" nếu có, vì ít nhất một key vẫn dùng được.
     */
    private suspend fun <T> runWithKeys(
        label: String,
        keys: List<String>,
        activeIndex: AtomicInteger,
        block: suspend (apiKey: String) -> T
    ): T {
        if (keys.isEmpty()) return block("")

        val now = System.currentTimeMillis()
        val start = activeIndex.get() % keys.size
        val ordered = (keys.drop(start) + keys.take(start))
            .sortedBy { it in invalidKeys || (rateLimitedKeys[it] ?: 0L) > now }

        val errors = mutableListOf<Exception>()
        for (key in ordered) {
            try {
                val result = block(key)
                rateLimitedKeys.remove(key)
                invalidKeys.remove(key)
                activeIndex.set(keys.indexOf(key))
                return result
            } catch (e: Exception) {
                if (!AiErrorClassifier.shouldTryNextKey(e)) throw e
                errors += e
                val kind = AiErrorClassifier.kindOf(e)
                if (kind == AiErrorKind.INVALID_KEY) invalidKeys += key
                if (kind == AiErrorKind.RATE_LIMIT) rateLimitedKeys[key] = System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS
                Log.w(TAG, "$label key failed: $kind (${e.message})")
            }
        }
        throw errors.firstOrNull { AiErrorClassifier.kindOf(it) != AiErrorKind.INVALID_KEY } ?: errors.first()
    }
}
