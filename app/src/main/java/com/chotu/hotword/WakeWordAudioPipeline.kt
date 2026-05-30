package com.chotu.hotword

import android.content.Context
import android.os.Process
import android.util.Log
import com.chotu.hotword.audio.AudioCaptureConfig
import com.chotu.hotword.audio.AudioCaptureManager
import com.chotu.hotword.audio.RingBuffer
import com.chotu.hotword.detection.DetectionResult
import com.chotu.hotword.detection.DetectionThreshold
import com.chotu.hotword.detection.WakeWordDetector
import com.chotu.hotword.feature.EmbeddingExtractor
import com.chotu.hotword.feature.MelSpectrogramExtractor
import com.chotu.hotword.inference.TfliteInterpreterPool
import com.chotu.hotword.vad.VadWrapper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Audio processing pipeline for wake word detection.
 * Orchestrates audio capture, VAD filtering, and wake word detection
 * on dedicated threads for real-time performance.
 */
class WakeWordAudioPipeline(
    private val context: Context,
    private val wakeWordDetector: WakeWordDetector,
    private val listener: WakeWordListener
) {
    
    private val audioCapture = AudioCaptureManager(context)
    private val ringBuffer = RingBuffer(AudioCaptureConfig.BUFFER_CAPACITY)
    private val vad = VadWrapper()
    
    /** Audio capture thread */
    private var audioThread: Thread? = null
    
    /** Processing thread */
    private var processingThread: Thread? = null
    
    /** Whether pipeline is running */
    private val isRunning = AtomicBoolean(false)
    
    /** Whether audio focus is held */
    @Volatile
    private var audioFocusHeld = false
    
    /** Pipeline state */
    private val _state = MutableStateFlow(PipelineState.IDLE)
    val state: StateFlow<PipelineState> = _state.asStateFlow()
    
    /** Audio frame buffer */
    private val audioFrame = ShortArray(AudioCaptureConfig.FRAME_LENGTH)
    
    /** Processing frame buffer */
    private val processingBuffer = ShortArray(AudioCaptureConfig.OPENWAKEWORD_FRAME_LENGTH)
    
    /**
     * Pipeline state enum.
     */
    enum class PipelineState {
        IDLE,
        STARTING,
        RUNNING,
        STOPPING,
        ERROR
    }
    
    /**
     * Start the audio pipeline.
     */
    fun start(): Boolean {
        if (isRunning.get()) {
            Log.w(TAG, "Pipeline already running")
            return true
        }
        
        _state.value = PipelineState.STARTING
        
        // Initialize audio capture
        if (!audioCapture.initialize()) {
            Log.e(TAG, "Failed to initialize audio capture")
            _state.value = PipelineState.ERROR
            listener.onError(WakeWordError.AudioInitFailed)
            return false
        }
        
        // Initialize VAD
        if (!vad.init()) {
            Log.w(TAG, "VAD initialization failed, continuing without VAD")
        }
        
        // Start recording
        if (!audioCapture.startRecording()) {
            Log.e(TAG, "Failed to start recording")
            _state.value = PipelineState.ERROR
            listener.onError(WakeWordError.AudioInitFailed)
            return false
        }
        
        isRunning.set(true)
        
        // Start audio capture thread
        audioThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            captureLoop()
        }, "WakeWordAudioCapture").apply { start() }
        
        // Start processing thread
        processingThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            processingLoop()
        }, "WakeWordProcessing").apply { start() }
        
        _state.value = PipelineState.RUNNING
        listener.onStateChanged(WakeWordState.Listening)
        
        Log.d(TAG, "Audio pipeline started")
        return true
    }
    
    /**
     * Stop the audio pipeline.
     */
    fun stop() {
        if (!isRunning.getAndSet(false)) {
            return
        }
        
        _state.value = PipelineState.STOPPING
        
        // Stop recording
        audioCapture.stopRecording()
        
        // Interrupt threads
        audioThread?.interrupt()
        processingThread?.interrupt()
        
        // Wait for threads to finish
        try {
            audioThread?.join(1000)
            processingThread?.join(1000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        
        // Release resources
        vad.release()
        audioCapture.release()
        ringBuffer.clear()
        
        _state.value = PipelineState.IDLE
        
        Log.d(TAG, "Audio pipeline stopped")
    }
    
    /**
     * Release all resources.
     */
    fun release() {
        stop()
    }
    
    /**
     * Audio capture loop - reads from AudioRecord and writes to ring buffer.
     */
    private fun captureLoop() {
        Log.d(TAG, "Audio capture loop started")
        
        while (isRunning.get() && !Thread.currentThread().isInterrupted) {
            try {
                val read = audioCapture.read(audioFrame)
                
                if (read > 0) {
                    val written = ringBuffer.write(audioFrame, 0, read)
                    
                    if (written < read) {
                        Log.w(TAG, "Ring buffer overflow: dropped ${read - written} samples")
                    }
                } else if (read < 0) {
                    Log.e(TAG, "Audio read error: $read")
                    break
                }
                
            } catch (e: InterruptedException) {
                Log.d(TAG, "Audio capture interrupted")
                break
            } catch (e: Exception) {
                Log.e(TAG, "Error in capture loop", e)
                break
            }
        }
        
        Log.d(TAG, "Audio capture loop ended")
    }
    
    /**
     * Processing loop - reads from ring buffer, runs VAD and wake word detection.
     */
    private fun processingLoop() {
        Log.d(TAG, "Processing loop started")
        
        while (isRunning.get() && !Thread.currentThread().isInterrupted) {
            try {
                // Read 80ms frame from ring buffer
                val read = ringBuffer.readBlocking(
                    processingBuffer, 0,
                    AudioCaptureConfig.OPENWAKEWORD_FRAME_LENGTH,
                    timeoutMs = AudioCaptureConfig.READ_TIMEOUT_MS
                )
                
                if (read < AudioCaptureConfig.OPENWAKEWORD_FRAME_LENGTH) {
                    // Not enough data yet
                    continue
                }
                
                // Check audio focus
                if (!audioFocusHeld) {
                    // Paused due to audio focus loss
                    continue
                }
                
                // Run VAD on 32ms frame
                val vadResult = vad.process(audioFrame)
                
                // Only process speech frames through wake word detection
                if (vadResult == VadWrapper.VoiceActivity.SPEECH ||
                    vadResult == VadWrapper.VoiceActivity.POSSIBLE_SPEECH) {
                    
                    // Process through wake word detector
                    val result = wakeWordDetector.processAudioFrame(processingBuffer)
                    
                    if (result != null) {
                        listener.onWakeWordDetected(result)
                    }
                }
                
            } catch (e: InterruptedException) {
                Log.d(TAG, "Processing loop interrupted")
                break
            } catch (e: Exception) {
                Log.e(TAG, "Error in processing loop", e)
            }
        }
        
        Log.d(TAG, "Processing loop ended")
    }
    
    /**
     * Set audio focus state.
     */
    fun setAudioFocus(hasFocus: Boolean) {
        audioFocusHeld = hasFocus
        Log.d(TAG, "Audio focus: $hasFocus")
    }
    
    /**
     * Check if pipeline is running.
     */
    fun isActive(): Boolean = isRunning.get()
    
    /**
     * Get VAD wrapper for state monitoring.
     */
    fun getVad(): VadWrapper = vad
    
    /**
     * Get ring buffer fill level.
     */
    fun getBufferFillLevel(): Float = ringBuffer.fillLevel()
    
    companion object {
        private const val TAG = "WakeWordAudioPipeline"
        
        /**
         * Create a pipeline with default configuration.
         */
        fun create(
            context: Context,
            models: List<String>,
            threshold: DetectionThreshold,
            listener: WakeWordListener
        ): WakeWordAudioPipeline {
            // Initialize TFLite interpreter pool
            val interpreterPool = TfliteInterpreterPool(context)
            
            // Initialize feature extractors
            val melExtractor = MelSpectrogramExtractor(interpreterPool)
            val embeddingExtractor = EmbeddingExtractor(interpreterPool)
            
            // Initialize wake word detector
            val detector = WakeWordDetector(
                melExtractor,
                embeddingExtractor,
                interpreterPool,
                models,
                threshold,
                object : WakeWordDetector.DetectorListener {
                    override fun onDetected(result: DetectionResult) {
                        listener.onWakeWordDetected(result)
                    }
                    
                    override fun onError(error: WakeWordError) {
                        listener.onError(error)
                    }
                }
            )
            
            return WakeWordAudioPipeline(context, detector, listener)
        }
    }
}
