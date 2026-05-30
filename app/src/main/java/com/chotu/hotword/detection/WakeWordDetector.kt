package com.chotu.hotword.detection

import android.util.Log
import com.chotu.hotword.WakeWordError
import com.chotu.hotword.feature.EmbeddingExtractor
import com.chotu.hotword.feature.MelSpectrogramExtractor
import com.chotu.hotword.inference.TfliteInterpreterPool
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Main wake word detection logic.
 * Combines feature extraction and classification to detect wake words.
 * 
 * Uses a sliding window approach with confidence averaging
 * to reduce false positives while maintaining good detection rates.
 */
class WakeWordDetector(
    private val melExtractor: MelSpectrogramExtractor,
    private val embeddingExtractor: EmbeddingExtractor,
    private val interpreterPool: TfliteInterpreterPool,
    private val wakeWordModels: List<String>,
    private val threshold: DetectionThreshold,
    private val listener: DetectorListener
) {
    
    /** Sliding window of recent confidence scores */
    private val confidenceWindow = ArrayDeque<Float>()
    
    /** Last detection timestamp */
    private var lastDetectionTime = 0L
    
    /** Current active wake word model */
    private var activeModel: String? = null
    
    /** Whether detection is enabled */
    @Volatile
    private var isEnabled = true
    
    /** Total frames processed */
    private var totalFramesProcessed = 0
    
    /** Total detections */
    private var totalDetections = 0
    
    init {
        // Load wake word models
        for (model in wakeWordModels) {
            if (interpreterPool.loadModel(model)) {
                Log.d(TAG, "Loaded wake word model: $model")
            } else {
                Log.w(TAG, "Failed to load wake word model: $model")
            }
        }
        
        // Set first available model as active
        activeModel = wakeWordModels.firstOrNull { interpreterPool.isModelLoaded(it) }
        
        Log.d(TAG, "WakeWordDetector initialized with models: $wakeWordModels, threshold: $threshold")
    }
    
    /**
     * Listener interface for detector events.
     */
    interface DetectorListener {
        fun onDetected(result: DetectionResult)
        fun onError(error: WakeWordError)
    }
    
    /**
     * Process an audio frame for wake word detection.
     * 
     * @param audioFrame Audio samples (1280 samples = 80ms at 16kHz)
     * @return DetectionResult if wake word detected, null otherwise
     */
    fun processAudioFrame(audioFrame: ShortArray): DetectionResult? {
        if (!isEnabled) return null
        
        if (audioFrame.size < 1280) {
            Log.w(TAG, "Audio frame too short: ${audioFrame.size} < 1280")
            return null
        }
        
        totalFramesProcessed++
        
        // Check cooldown
        val now = System.currentTimeMillis()
        if (now - lastDetectionTime < threshold.cooldownMs) {
            return null
        }
        
        // Extract mel-spectrogram features
        val melFeatures = melExtractor.extract(audioFrame)
        
        // Process frame for embedding
        val embedding = embeddingExtractor.processFrame(melFeatures)
        
        // Need embedding for classification
        if (embedding == null) {
            return null
        }
        
        // Run wake word classification
        val result = classifyWakeWord(embedding)
        
        if (result != null) {
            // Update confidence window
            confidenceWindow.addLast(result.confidence)
            while (confidenceWindow.size > threshold.slidingWindowSize) {
                confidenceWindow.removeFirst()
            }
            
            // Check if we should trigger detection
            if (shouldTriggerDetection()) {
                lastDetectionTime = now
                totalDetections++
                
                Log.d(TAG, "Wake word detected: ${result.wakeWord} (confidence: ${String.format("%.2f", result.confidence)})")
                
                listener.onDetected(result)
                return result
            }
        }
        
        return null
    }
    
    /**
     * Classify audio embedding against wake word models.
     */
    private fun classifyWakeWord(embedding: FloatArray): DetectionResult? {
        val model = activeModel ?: return null
        
        // Prepare input: [1, embeddingDim]
        val inputBuffer = ByteBuffer.allocateDirect(embedding.size * 4).apply {
            order(ByteOrder.nativeOrder())
        }
        val floatBuffer = inputBuffer.asFloatBuffer()
        for (value in embedding) {
            floatBuffer.put(value)
        }
        floatBuffer.rewind()
        
        // Prepare output: [1, 1]
        val outputBuffer = ByteBuffer.allocateDirect(4).apply {
            order(ByteOrder.nativeOrder())
        }
        
        // Run inference
        val success = interpreterPool.runInference(model, inputBuffer, outputBuffer)
        
        if (!success) {
            Log.w(TAG, "Inference failed for model $model")
            return null
        }
        
        // Get output
        outputBuffer.rewind()
        val confidence = outputBuffer.float
        
        // Map model name to readable wake word
        val wakeWord = mapModelToWakeWord(model)
        
        return DetectionResult(
            wakeWord = wakeWord,
            confidence = confidence.coerceIn(0f, 1f),
            timestamp = System.currentTimeMillis()
        )
    }
    
    /**
     * Check if detection should trigger based on threshold.
     */
    private fun shouldTriggerDetection(): Boolean {
        if (confidenceWindow.size < threshold.minActivations) {
            return false
        }
        
        // Get average confidence of recent frames
        val avgConfidence = confidenceWindow.takeLast(threshold.minActivations).average().toFloat()
        
        return avgConfidence >= threshold.confidenceThreshold
    }
    
    /**
     * Map model file name to readable wake word.
     */
    private fun mapModelToWakeWord(modelName: String): String {
        return when {
            modelName.contains("hey_chotu") -> "hey_chotu"
            modelName.contains("alexa") -> "alexa"
            modelName.contains("hey_mycroft") -> "hey_mycroft"
            modelName.contains("hey_rhasspy") -> "hey_rhasspy"
            modelName.contains("ok_google") || modelName.contains("okay_google") -> "ok_google"
            else -> modelName.replace(".tflite", "").replace("_", " ")
        }
    }
    
    /**
     * Enable or disable detection.
     */
    fun setEnabled(enabled: Boolean) {
        isEnabled = enabled
    }
    
    /**
     * Check if detection is enabled.
     */
    fun isEnabled(): Boolean = isEnabled
    
    /**
     * Set the active wake word model.
     */
    fun setActiveModel(model: String) {
        if (interpreterPool.isModelLoaded(model)) {
            activeModel = model
            Log.d(TAG, "Active model set to: $model")
        } else {
            Log.w(TAG, "Cannot set active model to unloaded model: $model")
        }
    }
    
    /**
     * Reset detection state (clear cooldown).
     */
    fun reset() {
        confidenceWindow.clear()
        lastDetectionTime = 0L
        embeddingExtractor.reset()
    }
    
    /**
     * Update detection threshold.
     */
    fun updateThreshold(newThreshold: DetectionThreshold) {
        // This would require storing threshold as mutable state
        Log.d(TAG, "Threshold update requested (not implemented)")
    }
    
    /**
     * Get detection statistics.
     */
    fun getStats(): DetectorStats {
        return DetectorStats(
            totalFramesProcessed = totalFramesProcessed,
            totalDetections = totalDetections,
            activeModel = activeModel,
            currentConfidence = confidenceWindow.lastOrNull() ?: 0f
        )
    }
    
    /**
     * Detector statistics.
     */
    data class DetectorStats(
        val totalFramesProcessed: Int,
        val totalDetections: Int,
        val activeModel: String?,
        val currentConfidence: Float
    )
    
    companion object {
        private const val TAG = "WakeWordDetector"
    }
}
