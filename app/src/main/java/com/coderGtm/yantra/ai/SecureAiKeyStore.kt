package com.coderGtm.yantra.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.concurrent.ConcurrentHashMap

interface AiKeyStorage {
    fun getApiKey(providerKey: String): String?
    fun setApiKey(providerKey: String, apiKey: String)
    fun clearApiKey(providerKey: String)
    fun hasApiKey(providerKey: String): Boolean = !getApiKey(providerKey).isNullOrBlank()
}

/**
 * Hardware-backed Android Keystore EncryptedSharedPreferences storage for BYOK AI API keys.
 * Never falls back to unencrypted SharedPreferences.
 */
class EncryptedAiKeyStore(context: Context) : AiKeyStorage {

    private val appContext = context.applicationContext

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun openEncryptedPrefs(): SharedPreferences {
        cachedPrefs?.let { return it }
        return synchronized(this) {
            cachedPrefs ?: run {
                val masterKey = MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appContext,
                    PREFS_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                ).also { cachedPrefs = it }
            }
        }
    }

    override fun getApiKey(providerKey: String): String? {
        val normalized = normalizeKey(providerKey)
        return runCatching {
            openEncryptedPrefs().getString(normalized, null)?.trim()?.ifEmpty { null }
        }.getOrNull()
    }

    override fun setApiKey(providerKey: String, apiKey: String) {
        val normalized = normalizeKey(providerKey)
        val trimmed = apiKey.trim()
        openEncryptedPrefs().edit().apply {
            if (trimmed.isEmpty()) remove(normalized) else putString(normalized, trimmed)
        }.apply()
    }

    override fun clearApiKey(providerKey: String) {
        val normalized = normalizeKey(providerKey)
        runCatching {
            openEncryptedPrefs().edit().remove(normalized).apply()
        }
    }

    private fun normalizeKey(providerKey: String): String =
        "api_key_${providerKey.trim().lowercase()}"

    companion object {
        const val PREFS_FILE = "shiro_ai_keystore"
    }
}

class InMemoryAiKeyStore : AiKeyStorage {
    private val map = ConcurrentHashMap<String, String>()

    override fun getApiKey(providerKey: String): String? =
        map[providerKey.trim().lowercase()]?.ifBlank { null }

    override fun setApiKey(providerKey: String, apiKey: String) {
        val key = providerKey.trim().lowercase()
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) map.remove(key) else map[key] = trimmed
    }

    override fun clearApiKey(providerKey: String) {
        map.remove(providerKey.trim().lowercase())
    }
}
