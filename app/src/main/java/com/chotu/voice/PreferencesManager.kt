package com.chotu.voice

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesManager @Inject constructor(
    private val context: Context
) {
    private val prefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                context,
                "chotu_voice_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            // Fallback to regular SharedPreferences if encryption fails
            Log.w("PreferencesManager", "EncryptedSharedPreferences failed, falling back to unencrypted storage", e)
            context.getSharedPreferences("chotu_voice_prefs", Context.MODE_PRIVATE)
        }
    }

    companion object {
        // Onboarding
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        
        // VLM Keys
        private const val KEY_VLM_API_KEY = "vlm_api_key"
        
        // LLM Keys (Groq for Chotu AI processing)
        private const val KEY_LLM_API_KEY = "groq_llm_api_key"
        
        // STT Keys
        private const val KEY_STT_PROVIDER = "stt_provider"
        private const val KEY_STT_API_KEY = "stt_api_key"
        private const val KEY_STT_CUSTOM_URL = "stt_custom_url"
        
        // TTS Keys
        private const val KEY_TTS_PROVIDER = "tts_provider"
        private const val KEY_TTS_API_KEY = "tts_api_key"
        private const val KEY_TTS_CUSTOM_URL = "tts_custom_url"
        
        // High Quality Mode
        private const val KEY_HIGH_QUALITY_MODE = "high_quality_mode"
        
        // Wake Word Detection
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        
        // Analytics - Note: AnalyticsTracker has its own preference storage
        // This is kept for backward compatibility and UI binding
        private const val KEY_ANALYTICS_ENABLED = "analytics_enabled"
    }

    // VLM API Key (deprecated - use Groq LLM instead)
    @Deprecated("VLM is deprecated. Use getGroqLlmApiKey() instead.", ReplaceWith("getGroqLlmApiKey()"))
    fun getVlmApiKey(): String = prefs.getString(KEY_VLM_API_KEY, "") ?: ""
    
    @Deprecated("VLM is deprecated. Use setGroqLlmApiKey() instead.", ReplaceWith("setGroqLlmApiKey(key)"))
    fun setVlmApiKey(key: String) = prefs.edit().putString(KEY_VLM_API_KEY, key).apply()

    // Groq LLM API Key (used for Chotu's AI processing)
    fun getGroqLlmApiKey(): String = prefs.getString(KEY_LLM_API_KEY, "") ?: ""
    fun setGroqLlmApiKey(key: String) = prefs.edit().putString(KEY_LLM_API_KEY, key).apply()

    // STT Provider
    fun getSttProvider(): SttProvider {
        val value = prefs.getString(KEY_STT_PROVIDER, SttProvider.ANDROID.name)
        return try {
            SttProvider.valueOf(value ?: SttProvider.ANDROID.name)
        } catch (e: Exception) {
            SttProvider.ANDROID
        }
    }
    fun setSttProvider(provider: SttProvider) = prefs.edit().putString(KEY_STT_PROVIDER, provider.name).apply()

    fun getSttApiKey(): String = prefs.getString(KEY_STT_API_KEY, "") ?: ""
    fun setSttApiKey(key: String) = prefs.edit().putString(KEY_STT_API_KEY, key).apply()

    fun getSttCustomUrl(): String = prefs.getString(KEY_STT_CUSTOM_URL, "") ?: ""
    fun setSttCustomUrl(url: String) = prefs.edit().putString(KEY_STT_CUSTOM_URL, url).apply()

    // TTS Provider
    fun getTtsProvider(): TtsProvider {
        val value = prefs.getString(KEY_TTS_PROVIDER, TtsProvider.ANDROID.name)
        return try {
            TtsProvider.valueOf(value ?: TtsProvider.ANDROID.name)
        } catch (e: Exception) {
            TtsProvider.ANDROID
        }
    }
    fun setTtsProvider(provider: TtsProvider) = prefs.edit().putString(KEY_TTS_PROVIDER, provider.name).apply()

    fun getTtsApiKey(): String = prefs.getString(KEY_TTS_API_KEY, "") ?: ""
    fun setTtsApiKey(key: String) = prefs.edit().putString(KEY_TTS_API_KEY, key).apply()

    fun getTtsCustomUrl(): String = prefs.getString(KEY_TTS_CUSTOM_URL, "") ?: ""
    fun setTtsCustomUrl(url: String) = prefs.edit().putString(KEY_TTS_CUSTOM_URL, url).apply()

    // High Quality Mode
    fun isHighQualityModeEnabled(): Boolean = prefs.getBoolean(KEY_HIGH_QUALITY_MODE, false)
    fun setHighQualityMode(enabled: Boolean) = prefs.edit().putBoolean(KEY_HIGH_QUALITY_MODE, enabled).apply()

    // Wake Word Detection
    fun isWakeWordEnabled(): Boolean = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, true)
    fun setWakeWordEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, enabled).apply()

    // Analytics
    fun isAnalyticsEnabled(): Boolean = prefs.getBoolean(KEY_ANALYTICS_ENABLED, true)
    fun setAnalyticsEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_ANALYTICS_ENABLED, enabled).apply()
    
    // Onboarding state
    fun isOnboardingCompleted(): Boolean = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
    fun setOnboardingCompleted(completed: Boolean) {
        // Use apply() (async) to avoid ANR - writes complete in background
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    // Get Groq STT engine if API key is configured
    fun getGroqSttEngine(context: Context): GroqSttEngine? {
        val apiKey = getSttApiKey()
        return if (apiKey.isNotBlank()) {
            GroqSttEngine(apiKey, context)
        } else {
            null
        }
    }

    // Get Custom STT engine if URL and API key are configured
    fun getCustomSttEngine(): CustomSttEngine? {
        val url = getSttCustomUrl()
        val apiKey = getSttApiKey()
        return if (url.isNotBlank() && apiKey.isNotBlank()) {
            CustomSttEngine(url, apiKey, context)
        } else {
            null
        }
    }

    // Get STT engine based on settings
    fun getSttEngine(androidStt: AndroidSttEngine): SttEngine {
        return when (getSttProvider()) {
            SttProvider.GROQ -> getGroqSttEngine(context) ?: androidStt
            SttProvider.CUSTOM -> getCustomSttEngine() ?: androidStt
            SttProvider.ANDROID -> androidStt
        }
    }

    // Get TTS engine based on settings
    fun getTtsEngine(androidTts: AndroidTtsEngine): TtsEngine {
        return when (getTtsProvider()) {
            TtsProvider.SARVAM -> SarvamTtsEngine(getTtsApiKey(), context)
            TtsProvider.GOOGLE -> GoogleTtsEngine(getTtsApiKey(), context)
            TtsProvider.ELEVENLABS -> {
                Log.w("PreferencesManager", "ElevenLabs TTS not yet implemented, falling back to Android TTS")
                androidTts
            }
            TtsProvider.CUSTOM -> CustomTtsEngine(getTtsCustomUrl(), getTtsApiKey(), context)
            TtsProvider.ANDROID -> androidTts
        }
    }
}
