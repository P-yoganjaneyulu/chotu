package com.chotu.hotword.audio

import android.media.AudioFormat

/**
 * Audio capture configuration constants for wake word detection.
 * All values are optimized for TFLite OpenWakeWord models.
 */
object AudioCaptureConfig {
    /** Sample rate in Hz - MUST be 16000 for OpenWakeWord models */
    const val SAMPLE_RATE = 16000
    
    /** Number of audio channels - MONO only */
    const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    
    /** Audio encoding format - 16-bit PCM */
    const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    
    /** Frame size in samples (32ms at 16kHz = 512 samples) */
    const val FRAME_LENGTH = 512
    
    /** Frame size in bytes (512 samples * 2 bytes per sample) */
    const val FRAME_SIZE_BYTES = FRAME_LENGTH * 2
    
    /** Ring buffer duration in seconds (3 seconds for OpenWakeWord lookback) */
    const val BUFFER_DURATION_SECONDS = 3
    
    /** Ring buffer capacity in samples */
    val BUFFER_CAPACITY = SAMPLE_RATE * BUFFER_DURATION_SECONDS
    
    /** Ring buffer capacity in bytes */
    val BUFFER_SIZE_BYTES = BUFFER_CAPACITY * 2
    
    /** OpenWakeWord specific: 80ms frame for mel-spectrogram (1280 samples at 16kHz) */
    const val OPENWAKEWORD_FRAME_LENGTH = 1280
    
    /** Number of 32ms frames in one 80ms OpenWakeWord window */
    const val FRAMES_PER_WINDOW = OPENWAKEWORD_FRAME_LENGTH / FRAME_LENGTH
    
    /** Audio buffer size for AudioRecord - using 2x minimum for safety */
    const val AUDIO_BUFFER_SIZE = FRAME_SIZE_BYTES * 4
    
    /** Timeout for blocking read operations in milliseconds */
    const val READ_TIMEOUT_MS = 100L
}
