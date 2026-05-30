package com.chotu.hotword.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages audio capture using AudioRecord.
 * Provides low-latency audio capture at 16kHz mono PCM format.
 */
class AudioCaptureManager(private val context: Context) {
    
    private var audioRecord: AudioRecord? = null
    
    /** Whether recording is currently active */
    @Volatile
    private var isRecording = false
    
    /** Capture state */
    private val _captureState = MutableStateFlow(CaptureState.IDLE)
    val captureState: StateFlow<CaptureState> = _captureState.asStateFlow()
    
    /** Last error message */
    private var lastError: String? = null
    
    /** Buffer for reading audio data */
    private val readBuffer: ShortArray = ShortArray(AudioCaptureConfig.FRAME_LENGTH)
    
    /**
     * Capture state enum
     */
    enum class CaptureState {
        IDLE,
        INITIALIZING,
        RECORDING,
        ERROR,
        RELEASED
    }
    
    /**
     * Initialize the AudioRecord instance.
     * Must be called on a background thread.
     * 
     * @return true if initialization successful
     */
    fun initialize(): Boolean {
        if (_captureState.value == CaptureState.RELEASED) {
            Log.e(TAG, "Cannot initialize: AudioCaptureManager has been released")
            return false
        }
        
        _captureState.value = CaptureState.INITIALIZING
        
        // Check permission
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) 
            != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "RECORD_AUDIO permission not granted")
            lastError = "Permission denied"
            _captureState.value = CaptureState.ERROR
            return false
        }
        
        try {
            val minBufferSize = AudioRecord.getMinBufferSize(
                AudioCaptureConfig.SAMPLE_RATE,
                AudioCaptureConfig.CHANNEL_CONFIG,
                AudioCaptureConfig.AUDIO_FORMAT
            )
            
            if (minBufferSize == AudioRecord.ERROR || minBufferSize == AudioRecord.ERROR_BAD_VALUE) {
                Log.e(TAG, "Invalid buffer size: $minBufferSize")
                lastError = "Invalid buffer size"
                _captureState.value = CaptureState.ERROR
                return false
            }
            
            // Use larger buffer for stability (4x minimum)
            val bufferSize = maxOf(minBufferSize * 4, AudioCaptureConfig.AUDIO_BUFFER_SIZE)
            
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                AudioCaptureConfig.SAMPLE_RATE,
                AudioCaptureConfig.CHANNEL_CONFIG,
                AudioCaptureConfig.AUDIO_FORMAT,
                bufferSize
            )
            
            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                release()
                lastError = "Initialization failed"
                _captureState.value = CaptureState.ERROR
                return false
            }
            
            Log.d(TAG, "AudioRecord initialized: bufferSize=$bufferSize")
            return true
            
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception during initialization", e)
            lastError = "Security: ${e.message}"
            _captureState.value = CaptureState.ERROR
            return false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize AudioRecord", e)
            lastError = e.message
            _captureState.value = CaptureState.ERROR
            return false
        }
    }
    
    /**
     * Start audio recording.
     * AudioRecord must be initialized first.
     * 
     * @return true if recording started successfully
     */
    fun startRecording(): Boolean {
        val record = audioRecord ?: run {
            Log.e(TAG, "Cannot start: AudioRecord not initialized")
            return false
        }
        
        if (_captureState.value == CaptureState.RELEASED) {
            Log.e(TAG, "Cannot start: AudioCaptureManager has been released")
            return false
        }
        
        if (isRecording) {
            Log.w(TAG, "Already recording")
            return true
        }
        
        try {
            record.startRecording()
            isRecording = true
            _captureState.value = CaptureState.RECORDING
            Log.d(TAG, "Recording started")
            return true
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Failed to start recording", e)
            lastError = e.message
            _captureState.value = CaptureState.ERROR
            return false
        }
    }
    
    /**
     * Read audio data into the provided buffer.
     * This is a blocking operation that will wait for data.
     * 
     * @param buffer Destination buffer for audio samples
     * @return Number of samples read, or -1 if error
     */
    fun read(buffer: ShortArray): Int {
        val record = audioRecord ?: run {
            Log.e(TAG, "Cannot read: AudioRecord not initialized")
            return -1
        }
        
        if (!isRecording) {
            Log.w(TAG, "Cannot read: Not recording")
            return 0
        }
        
        return try {
            val result = record.read(buffer, 0, buffer.size)
            if (result < 0) {
                Log.e(TAG, "Read error: $result")
                _captureState.value = CaptureState.ERROR
            }
            result
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Read failed: ${e.message}")
            _captureState.value = CaptureState.ERROR
            -1
        }
    }
    
    /**
     * Read audio data into the internal buffer.
     * 
     * @return Number of samples read, or -1 if error
     */
    fun readFrame(): Int = read(readBuffer)
    
    /**
     * Get the current audio frame buffer.
     */
    fun getCurrentFrame(): ShortArray = readBuffer.copyOf()
    
    /**
     * Stop audio recording.
     */
    fun stopRecording() {
        if (!isRecording) return
        
        try {
            audioRecord?.stop()
            isRecording = false
            _captureState.value = CaptureState.IDLE
            Log.d(TAG, "Recording stopped")
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Failed to stop recording", e)
        }
    }
    
    /**
     * Check if recording is currently active.
     */
    fun isActive(): Boolean = isRecording && _captureState.value == CaptureState.RECORDING
    
    /**
     * Get the last error message.
     */
    fun getLastError(): String? = lastError
    
    /**
     * Release all resources.
     */
    fun release() {
        stopRecording()
        
        audioRecord?.let { record ->
            try {
                if (record.state == AudioRecord.STATE_INITIALIZED) {
                    record.release()
                } else {
                    Log.w(TAG, "AudioRecord not in initialized state, cannot release")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error releasing AudioRecord", e)
            }
        }
        audioRecord = null
        _captureState.value = CaptureState.RELEASED
        Log.d(TAG, "AudioCaptureManager released")
    }
    
    companion object {
        private const val TAG = "AudioCaptureManager"
        
        /**
         * Check if audio recording permission is granted.
         */
        fun hasPermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        }
    }
}
