package com.chotu.hotword.detection

import android.content.Context
import android.util.Log
import com.chotu.hotword.WakeWordError
import com.chotu.hotword.feature.EmbeddingExtractor
import com.chotu.hotword.feature.MelSpectrogramExtractor
import com.chotu.hotword.inference.ModelLoader
import com.chotu.hotword.inference.TfliteInterpreterPool

/**
 * Wake word detection configuration and settings.
 * Allows tuning detection sensitivity for different environments.
 */
data class DetectionThreshold(
    /** Minimum confidence score to trigger detection (0.0 - 1.0) */
    val confidenceThreshold: Float = 0.5f,
    
    /** Number of consecutive detections required */
    val minActivations: Int = 3,
    
    /** Number of frames to average for smoothing */
    val slidingWindowSize: Int = 5,
    
    /** Cooldown between detections in milliseconds */
    val cooldownMs: Long = 2000L,
    
    /** Sensitivity preset */
    val preset: Preset = Preset.BALANCED
) {
    enum class Preset {
        /** Higher recall, more false positives */
        SENSITIVE,
        
        /** Balanced detection */
        BALANCED,
        
        /** Lower recall, fewer false positives */
        AGGRESSIVE
    }
    
    companion object {
        val DEFAULT = DetectionThreshold(
            confidenceThreshold = 0.5f,
            minActivations = 3,
            slidingWindowSize = 5,
            cooldownMs = 2000L,
            preset = Preset.BALANCED
        )
        
        val SENSITIVE = DetectionThreshold(
            confidenceThreshold = 0.3f,
            minActivations = 2,
            slidingWindowSize = 3,
            cooldownMs = 1500L,
            preset = Preset.SENSITIVE
        )
        
        val AGGRESSIVE = DetectionThreshold(
            confidenceThreshold = 0.7f,
            minActivations = 4,
            slidingWindowSize = 7,
            cooldownMs = 3000L,
            preset = Preset.AGGRESSIVE
        )
        
        /**
         * Create threshold from sensitivity level (0-100).
         * 0 = most sensitive, 100 = most aggressive.
         */
        fun fromSensitivity(sensitivity: Int): DetectionThreshold {
            return when {
                sensitivity <= 30 -> SENSITIVE
                sensitivity >= 70 -> AGGRESSIVE
                else -> DEFAULT
            }
        }
    }
}

/**
 * Result of wake word detection.
 */
data class DetectionResult(
    /** The detected wake word phrase */
    val wakeWord: String,
    
    /** Confidence score (0.0 - 1.0) */
    val confidence: Float,
    
    /** Timestamp of detection */
    val timestamp: Long,
    
    /** Model that detected the wake word */
    val model: String? = null,
    
    /** Audio level at time of detection */
    val audioLevel: Float? = null
)

/**
 * Wake word model configuration.
 */
data class WakeWordConfig(
    val modelName: String,
    val assetPath: String = "wakeword_models/$modelName",
    val isEnabled: Boolean = true,
    val customThreshold: Float? = null
)

/**
 * Audio configuration for wake word detection.
 */
object WakeWordAudioConfig {
    const val SAMPLE_RATE = 16000
    const val CHANNEL_CONFIG_MONO = 1
    const val ENCODING_PCM_16BIT = 16
    const val FRAME_LENGTH_SAMPLES = 1280  // 80ms at 16kHz
    const val FRAME_LENGTH_MS = 80
    const val BUFFER_CAPACITY_SAMPLES = FRAME_LENGTH_SAMPLES * 10  // 800ms buffer
    const val READ_TIMEOUT_MS = 100L
}

/**
 * Model availability checker.
 */
object ModelAvailabilityChecker {
    
    /**
     * Check which required models are available.
     */
    fun checkModels(context: Context): ModelAvailability {
        val requiredModels = listOf(
            "melspectrogram.tflite",
            "speech_embedding.tflite",
            "hey_chotu.tflite"
        )
        
        val available = mutableListOf<String>()
        val missing = mutableListOf<String>()
        
        for (model in requiredModels) {
            if (ModelLoader.modelExistsInAssets(context, "wakeword_models/$model")) {
                available.add(model)
            } else {
                missing.add(model)
            }
        }
        
        return ModelAvailability(
            availableModels = available,
            missingModels = missing,
            isComplete = missing.isEmpty()
        )
    }
    
    /**
     * Result of model availability check.
     */
    data class ModelAvailability(
        val availableModels: List<String>,
        val missingModels: List<String>,
        val isComplete: Boolean
    ) {
        val missingCount: Int get() = missingModels.size
        val availableCount: Int get() = availableModels.size
        
        fun getMissingDescription(): String {
            return if (isComplete) {
                "All models available"
            } else {
                "Missing: ${missingModels.joinToString(", ")}"
            }
        }
    }
}
