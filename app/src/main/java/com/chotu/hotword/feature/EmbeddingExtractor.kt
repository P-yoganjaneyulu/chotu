package com.chotu.hotword.feature

import android.util.Log
import com.chotu.hotword.audio.AudioCaptureConfig
import com.chotu.hotword.inference.TfliteInterpreterPool
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Speech embedding extractor using OpenWakeWord embedding model.
 * Combines multiple mel-spectrogram frames into a fixed-length
 * speech embedding vector (96 dimensions).
 * 
 * The embedding model takes a sequence of mel-spectrogram frames
 * and produces a compact representation of the speech characteristics.
 */
class EmbeddingExtractor(
    private val interpreterPool: TfliteInterpreterPool
) {
    
    /** Number of frames in a window (80ms at 16kHz / 1280 samples) */
    private val numFrames = 22
    
    /** Embedding vector dimension */
    private val embeddingDim = 96
    
    /** Frame history buffer for temporal context */
    private val frameHistory = ArrayDeque<FloatArray>()
    
    /** Ring buffer for mel features */
    private val melFeatureBuffer: Array<FloatArray>
    
    /** Current buffer position */
    private var bufferPosition = 0
    
    /** Whether buffer is full */
    private var isBufferFull = false
    
    init {
        melFeatureBuffer = Array(AudioCaptureConfig.FRAMES_PER_WINDOW) { FloatArray(128) }
        
        // Load embedding model
        interpreterPool.loadModel("speech_embedding")
        
        Log.d(TAG, "EmbeddingExtractor initialized: numFrames=$numFrames, embeddingDim=$embeddingDim")
    }
    
    /**
     * Process a new audio frame and extract embedding if window is complete.
     * 
     * @param melFeatures Mel-spectrogram features from current frame
     * @return Speech embedding vector (96-dim) or null if insufficient frames
     */
    fun processFrame(melFeatures: FloatArray): FloatArray? {
        // Store frame in history
        frameHistory.addLast(melFeatures.copyOf())
        
        // Keep only recent frames
        while (frameHistory.size > numFrames) {
            frameHistory.removeFirst()
        }
        
        // Check if we have enough frames for embedding
        if (frameHistory.size < numFrames) {
            return null
        }
        
        // Generate embedding from accumulated frames
        return extractEmbedding()
    }
    
    /**
     * Extract embedding from accumulated frames.
     */
    private fun extractEmbedding(): FloatArray {
        // Use TFLite model if available
        return if (interpreterPool.isModelLoaded("speech_embedding")) {
            extractWithModel()
        } else {
            extractFallback()
        }
    }
    
    /**
     * Extract embedding using TFLite model.
     */
    private fun extractWithModel(): FloatArray {
        // Prepare input tensor: [1, numFrames, numMels]
        val inputSize = numFrames * 128
        val inputBuffer = ByteBuffer.allocateDirect(inputSize * 4).apply {
            order(ByteOrder.nativeOrder())
        }
        val floatBuffer = inputBuffer.asFloatBuffer()
        
        for (frame in frameHistory) {
            for (value in frame) {
                floatBuffer.put(value)
            }
        }
        floatBuffer.rewind()
        
        // Prepare output buffer: [1, embeddingDim]
        val outputBuffer = ByteBuffer.allocateDirect(embeddingDim * 4).apply {
            order(ByteOrder.nativeOrder())
        }
        
        // Run inference
        val success = interpreterPool.runInference("speech_embedding", inputBuffer, outputBuffer)
        
        return if (success) {
            val embedding = FloatArray(embeddingDim)
            outputBuffer.asFloatBuffer().get(embedding)
            embedding
        } else {
            extractFallback()
        }
    }
    
    /**
     * Extract embedding using fallback method (mean pooling of mel features).
     */
    private fun extractFallback(): FloatArray {
        // Simple fallback: compute mean of accumulated frames per mel bin
        val embedding = FloatArray(embeddingDim)
        
        for (frame in frameHistory) {
            for (i in frame.indices) {
                if (i < embedding.size) {
                    embedding[i] += frame[i] / frameHistory.size
                }
            }
        }
        
        // Normalize embedding
        normalize(embedding)
        
        return embedding
    }
    
    /**
     * Normalize embedding vector to unit length.
     */
    private fun normalize(vector: FloatArray) {
        var sumSquares = 0f
        for (value in vector) {
            sumSquares += value * value
        }
        val magnitude = kotlin.math.sqrt(sumSquares)
        
        if (magnitude > 1e-10) {
            for (i in vector.indices) {
                vector[i] /= magnitude
            }
        }
    }
    
    /**
     * Add mel features from raw audio.
     * 
     * @param audioSamples Raw audio samples
     * @param melExtractor Mel-spectrogram extractor
     * @return Speech embedding or null
     */
    fun addAudioFrame(audioSamples: ShortArray, melExtractor: MelSpectrogramExtractor): FloatArray? {
        val melFeatures = melExtractor.extract(audioSamples)
        return processFrame(melFeatures)
    }
    
    /**
     * Reset the frame history.
     */
    fun reset() {
        frameHistory.clear()
        bufferPosition = 0
        isBufferFull = false
    }
    
    /**
     * Get current frame history size.
     */
    fun getHistorySize(): Int = frameHistory.size
    
    /**
     * Check if enough frames accumulated for embedding.
     */
    fun isReady(): Boolean = frameHistory.size >= numFrames
    
    companion object {
        private const val TAG = "EmbeddingExtractor"
    }
}
