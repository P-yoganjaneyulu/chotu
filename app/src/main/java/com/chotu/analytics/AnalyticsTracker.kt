package com.chotu.analytics

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnalyticsTracker @Inject constructor(
    private val firebaseAnalytics: FirebaseAnalytics,
    @ApplicationContext private val context: Context
) {
    
    companion object {
        private const val TAG = "AnalyticsTracker"
        private const val EVENT_VOICE_SUCCESS = "voice_command_success"
        private const val EVENT_VOICE_FAILURE = "voice_command_failure"
        private const val EVENT_WAKE_WORD = "wake_word_detected"
        private const val EVENT_MACRO_STARTED = "macro_started"
        private const val EVENT_MACRO_COMPLETED = "macro_completed"
        private const val EVENT_MACRO_FAILED = "macro_failed"
        private const val EVENT_INFERENCE = "inference_latency"
        private const val EVENT_CACHE_HIT = "cache_hit"
        private const val EVENT_MODEL_SWITCH = "model_switch"
        private const val EVENT_SCREEN_VIEW = "screen_view"
        private const val EVENT_LLM_ERROR = "llm_error"
        private const val EVENT_NETWORK_ERROR = "network_error"
        private const val EVENT_APP_STARTED = "app_started"
    }

    fun logVoiceCommandSuccess(commandType: String, executionTimeMs: Long) {
        try {
            val bundle = Bundle().apply {
                putString("command_type", commandType.take(40))
                putLong("execution_time_ms", executionTimeMs)
            }
            firebaseAnalytics.logEvent(EVENT_VOICE_SUCCESS, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging voice success: ${e.message}")
        }
    }

    fun logVoiceCommandFailure(errorType: String, commandType: String) {
        try {
            val bundle = Bundle().apply {
                putString("error_type", errorType.take(40))
                putString("command_type", commandType.take(40))
            }
            firebaseAnalytics.logEvent(EVENT_VOICE_FAILURE, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging voice failure: ${e.message}")
        }
    }

    fun logWakeWordDetection(wakeWord: String, confidence: Float) {
        try {
            val bundle = Bundle().apply {
                putString("wake_word", wakeWord.take(40))
                putFloat("confidence", confidence)
            }
            firebaseAnalytics.logEvent(EVENT_WAKE_WORD, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging wake word: ${e.message}")
        }
    }

    fun logMacroStarted(macroId: String, macroName: String, totalSteps: Int) {
        try {
            val bundle = Bundle().apply {
                putString("macro_id", macroId.take(40))
                putString("macro_name", macroName.take(40))
                putInt("total_steps", totalSteps)
            }
            firebaseAnalytics.logEvent(EVENT_MACRO_STARTED, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging macro started: ${e.message}")
        }
    }

    fun logMacroCompleted(macroId: String, stepsCompleted: Int, totalSteps: Int) {
        try {
            val bundle = Bundle().apply {
                putString("macro_id", macroId.take(40))
                putInt("steps_completed", stepsCompleted)
                putInt("total_steps", totalSteps)
            }
            firebaseAnalytics.logEvent(EVENT_MACRO_COMPLETED, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging macro completed: ${e.message}")
        }
    }

    fun logMacroFailed(macroId: String, error: String) {
        try {
            val bundle = Bundle().apply {
                putString("macro_id", macroId.take(40))
                putString("error_message", error.take(100))
            }
            firebaseAnalytics.logEvent(EVENT_MACRO_FAILED, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging macro failed: ${e.message}")
        }
    }

    fun logInferenceLatency(model: String, latencyMs: Long, success: Boolean) {
        try {
            val bundle = Bundle().apply {
                putString("model", model.take(40))
                putLong("latency_ms", latencyMs)
                putString("success", if (success) "true" else "false")
            }
            firebaseAnalytics.logEvent(EVENT_INFERENCE, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging inference: ${e.message}")
        }
    }

    fun logCacheHit(key: String, latencySavedMs: Long) {
        try {
            val bundle = Bundle().apply {
                putString("cache_key", key.take(40))
                putLong("latency_saved_ms", latencySavedMs)
            }
            firebaseAnalytics.logEvent(EVENT_CACHE_HIT, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging cache hit: ${e.message}")
        }
    }

    fun logModelSwitch(from: String, to: String, reason: String) {
        try {
            val bundle = Bundle().apply {
                putString("from_model", from.take(40))
                putString("to_model", to.take(40))
                putString("reason", reason.take(100))
            }
            firebaseAnalytics.logEvent(EVENT_MODEL_SWITCH, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging model switch: ${e.message}")
        }
    }

    fun logScreenView(screenName: String) {
        try {
            val bundle = Bundle().apply {
                putString("screen_name", screenName.take(40))
            }
            firebaseAnalytics.logEvent(EVENT_SCREEN_VIEW, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging screen view: ${e.message}")
        }
    }

    fun logLlmError(errorType: String, errorMessage: String) {
        try {
            val bundle = Bundle().apply {
                putString("error_type", errorType.take(40))
                putString("error_message", errorMessage.take(100))
            }
            firebaseAnalytics.logEvent(EVENT_LLM_ERROR, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging LLM error: ${e.message}")
        }
    }
    
    // Backward compatibility alias
    @Deprecated("Use logLlmError instead", ReplaceWith("logLlmError(errorType, errorMessage)"))
    fun logVlmError(errorType: String, errorMessage: String) {
        logLlmError(errorType, errorMessage)
    }

    fun logNetworkError(errorType: String, errorMessage: String) {
        try {
            val bundle = Bundle().apply {
                putString("error_type", errorType.take(40))
                putString("error_message", errorMessage.take(100))
            }
            firebaseAnalytics.logEvent(EVENT_NETWORK_ERROR, bundle)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging network error: ${e.message}")
        }
    }

    fun logAppStarted() {
        try {
            firebaseAnalytics.logEvent(EVENT_APP_STARTED, null)
        } catch (e: Exception) {
            Log.e(TAG, "Error logging app started: ${e.message}")
        }
    }
    
    // Alias for legacy code
    fun logSkillUsed(skillName: String, result: String) {
        // Legacy method - do nothing or log generically
        Log.d(TAG, "Skill used: $skillName, result: $result")
    }
    
    // Settings
    fun isAnalyticsEnabled(): Boolean {
        return prefs.getBoolean("analytics_enabled", true)
    }
    
    fun setAnalyticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("analytics_enabled", enabled).apply()
        firebaseAnalytics.setAnalyticsCollectionEnabled(enabled)
    }
    
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("chotu_analytics_prefs", Context.MODE_PRIVATE)
    }
}
