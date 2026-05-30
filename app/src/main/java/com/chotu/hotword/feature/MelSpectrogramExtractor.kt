package com.chotu.hotword.feature

import android.util.Log
import com.chotu.hotword.audio.AudioCaptureConfig
import com.chotu.hotword.inference.TfliteInterpreterPool
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mel-spectrogram feature extractor for wake word detection.
 * Converts raw audio frames to mel-spectrogram features
 * as required by OpenWakeWord models.
 * 
 * Implements the mel-spectrogram transformation:
 * 1. Apply Hann window
 * 2. Compute STFT
 * 3. Convert to mel scale
 * 4. Apply log compression
 */
class MelSpectrogramExtractor(
    private val interpreterPool: TfliteInterpreterPool
) {
    
    /** Number of mel filter banks */
    private val numMels = 128
    
    /** FFT size (window length) */
    private val nFft = 512
    
    /** Hop length (stride between frames) */
    private val hopLength = 160
    
    /** Number of FFT bins */
    private val nFreqs = nFft / 2 + 1
    
    /** Sample rate */
    private val sampleRate = AudioCaptureConfig.SAMPLE_RATE
    
    /** Precomputed mel filterbank matrix */
    private val melFilterbank: Array<FloatArray>
    
    /** Hann window */
    private val hannWindow: FloatArray
    
    /** Frame length */
    private val frameLength = AudioCaptureConfig.OPENWAKEWORD_FRAME_LENGTH
    
    init {
        // Precompute mel filterbank
        melFilterbank = createMelFilterbank()
        
        // Precompute Hann window
        hannWindow = createHannWindow(frameLength)
        
        // Load mel spectrogram model if available
        interpreterPool.loadModel("melspectrogram")
        
        Log.d(TAG, "MelSpectrogramExtractor initialized: nFft=$nFft, hopLength=$hopLength, numMels=$numMels")
    }
    
    /**
     * Extract mel-spectrogram features from audio samples.
     * 
     * @param audioSamples Raw audio samples (16-bit PCM)
     * @return Mel-spectrogram features as float array (128 features)
     */
    fun extract(audioSamples: ShortArray): FloatArray {
        // Use TFLite model if available, otherwise compute manually
        return if (interpreterPool.isModelLoaded("melspectrogram")) {
            extractWithModel(audioSamples)
        } else {
            extractManual(audioSamples)
        }
    }
    
    /**
     * Extract features using TFLite model.
     */
    private fun extractWithModel(audioSamples: ShortArray): FloatArray {
        // Convert to float32 and normalize
        val inputBuffer = ByteBuffer.allocateDirect(audioSamples.size * 4).apply {
            order(ByteOrder.nativeOrder())
        }
        val floatBuffer = inputBuffer.asFloatBuffer()
        for (sample in audioSamples) {
            floatBuffer.put(sample / 32768f)
        }
        floatBuffer.rewind()
        
        // Prepare output buffer
        val outputBuffer = ByteBuffer.allocateDirect(numMels * 4).apply {
            order(ByteOrder.nativeOrder())
        }
        
        // Run inference
        val success = interpreterPool.runInference("melspectrogram", inputBuffer, outputBuffer)
        
        return if (success) {
            val output = FloatArray(numMels)
            outputBuffer.asFloatBuffer().get(output)
            output
        } else {
            extractManual(audioSamples)
        }
    }
    
    /**
     * Extract features using manual computation (fallback).
     */
    private fun extractManual(audioSamples: ShortArray): FloatArray {
        // Pad audio if necessary
        val paddedAudio = if (audioSamples.size < frameLength) {
            audioSamples.copyOf(frameLength)
        } else {
            audioSamples.copyOf(frameLength)
        }
        
        // Apply window and compute STFT magnitude
        val stftMagnitude = FloatArray(nFreqs)
        for (i in 0 until frameLength) {
            val windowedSample = paddedAudio[i] / 32768f * hannWindow[i]
            // Simple DFT approximation for first nFreqs bins
            for (k in 0 until nFreqs) {
                val angle = 2.0 * Math.PI * k * i / frameLength
                stftMagnitude[k] += (windowedSample * cos(angle)).toFloat()
            }
        }
        
        // Compute power spectrum
        for (k in 0 until nFreqs) {
            stftMagnitude[k] = stftMagnitude[k] * stftMagnitude[k]
        }
        
        // Apply mel filterbank and compute log
        val melFeatures = FloatArray(numMels)
        for (m in 0 until numMels) {
            var sum = 0f
            for (k in 0 until nFreqs) {
                sum += melFilterbank[m][k] * stftMagnitude[k]
            }
            // Log compression with small epsilon to avoid log(0)
            melFeatures[m] = if (sum > 1e-10f) log10(sum + 1e-10f).toFloat() else -10f
        }
        
        return melFeatures
    }
    
    /**
     * Create mel filterbank matrix.
     */
    private fun createMelFilterbank(): Array<FloatArray> {
        // Convert Hz to mel
        fun hzToMel(hz: Float): Float {
            return 2595f * log10(1f + hz / 700f)
        }
        
        fun melToHz(mel: Float): Float {
            return 700f * (10f.pow(mel / 2595f) - 1f)
        }
        
        // Mel frequency bounds
        val fmin = 0f
        val fmax = sampleRate / 2f
        val melMin = hzToMel(fmin)
        val melMax = hzToMel(fmax)
        
        // Create mel frequency points
        val melPoints = FloatArray(numMels + 2)
        for (i in 0 until numMels + 2) {
            melPoints[i] = melMin + (melMax - melMin) * i / (numMels + 1)
        }
        
        // Convert to Hz
        val hzPoints = FloatArray(numMels + 2)
        for (i in 0 until numMels + 2) {
            hzPoints[i] = melToHz(melPoints[i])
        }
        
        // Convert to FFT bin numbers
        val binPoints = IntArray(numMels + 2)
        for (i in 0 until numMels + 2) {
            binPoints[i] = ((hzPoints[i] * nFft) / sampleRate).toInt()
        }
        
        // Create filterbank
        val filterbank = Array(numMels) { FloatArray(nFreqs) }
        for (m in 1 until numMels + 1) {
            val left = binPoints[m - 1]
            val center = binPoints[m]
            val right = binPoints[m + 1]
            
            for (k in left until center) {
                if (k < nFreqs) {
                    filterbank[m - 1][k] = (k - left).toFloat() / (center - left)
                }
            }
            for (k in center until right) {
                if (k < nFreqs) {
                    filterbank[m - 1][k] = (right - k).toFloat() / (right - center)
                }
            }
        }
        
        return filterbank
    }
    
    /**
     * Create Hann window.
     */
    private fun createHannWindow(length: Int): FloatArray {
        val window = FloatArray(length)
        for (i in 0 until length) {
            window[i] = (0.5 * (1 - cos(2 * Math.PI * i / (length - 1)))).toFloat()
        }
        return window
    }
    
    /**
     * Get the number of mel bins.
     */
    fun getNumMels(): Int = numMels
    
    companion object {
        private const val TAG = "MelSpectrogramExtractor"
    }
}
