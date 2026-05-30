package com.chotu.voice

/**
 * Audio configuration constants for voice engines (STT/TTS).
 * Consolidated configuration to avoid duplication across engines.
 */
object AudioConfig {

    // Audio format constants
    const val SAMPLE_RATE = 16000
    const val CHANNEL_CONFIG_MONO = 1
    const val ENCODING_PCM_16BIT = 16

    // Network timeout values (in seconds)
    const val CONNECT_TIMEOUT_SECONDS = 30L
    const val READ_TIMEOUT_SECONDS = 60L
    const val WRITE_TIMEOUT_SECONDS = 60L

    // Retry delays for network operations (in milliseconds)
    val RETRY_DELAYS = listOf(1000L, 2000L, 4000L)
    
    // Number of retry attempts
    const val MAX_RETRIES = 3

    // Audio file settings
    const val TEMP_AUDIO_PREFIX = "audio"
    const val TEMP_AUDIO_EXTENSION = ".wav"
    const val AUDIO_MIME_TYPE = "audio/wav"

    // TTS settings
    const val TTS_UTTERANCE_DELAY_MS = 100L

    // STT settings
    const val MAX_RECOGNITION_RESULTS = 1
    const val ENABLE_PARTIAL_RESULTS = true
    const val LANGUAGE_MODEL = "free_form"
}

/**
 * Shared retry configuration for network operations.
 */
object RetryConfig {
    const val MAX_RETRIES = 3
    val RETRY_DELAYS_MS = listOf(1000L, 2000L, 4000L)
    
    /**
     * Get delay for a specific retry attempt.
     */
    fun getDelayForAttempt(attempt: Int): Long {
        return RETRY_DELAYS_MS.getOrElse(attempt) { RETRY_DELAYS_MS.last() }
    }
}

/**
 * Utility function for executing operations with retry logic.
 * Shared across voice engines.
 */
suspend fun <T> withRetry(
    maxRetries: Int = RetryConfig.MAX_RETRIES,
    delays: List<Long> = RetryConfig.RETRY_DELAYS_MS,
    tag: String = "Retry",
    operation: suspend () -> T
): T {
    var lastException: Exception? = null
    
    for (attempt in 0 until maxRetries) {
        try {
            return operation()
        } catch (e: java.net.UnknownHostException) {
            lastException = Exception("DNS resolution failed: ${e.message}", e)
            android.util.Log.e(tag, "Attempt ${attempt + 1} failed (DNS): ${e.message}")
            if (attempt < maxRetries - 1) kotlinx.coroutines.delay(delays.getOrElse(attempt) { delays.last() })
        } catch (e: java.net.SocketTimeoutException) {
            lastException = Exception("Timeout: ${e.message}", e)
            android.util.Log.e(tag, "Attempt ${attempt + 1} failed (timeout): ${e.message}")
            if (attempt < maxRetries - 1) kotlinx.coroutines.delay(delays.getOrElse(attempt) { delays.last() })
        } catch (e: java.io.IOException) {
            lastException = Exception("IO error: ${e.message}", e)
            android.util.Log.e(tag, "Attempt ${attempt + 1} failed (IO): ${e.message}")
            if (attempt < maxRetries - 1) kotlinx.coroutines.delay(delays.getOrElse(attempt) { delays.last() })
        } catch (e: Exception) {
            // Non-retryable error - propagate immediately
            android.util.Log.e(tag, "Non-retryable error: ${e.message}")
            throw e
        }
    }
    
    throw lastException ?: Exception("Operation failed after $maxRetries attempts")
}

/**
 * STT model configuration.
 */
object SttModels {
    const val GROQ_WHISPER = "whisper-large-v3-turbo"
    const val OPENAI_WHISPER = "whisper-1"
    const val LANGUAGE_AUTO = "auto"
    
    // Provider endpoints
    const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1/audio/transcriptions"
    const val OPENAI_ENDPOINT_PATH = "/v1/audio/transcriptions"
}

/**
 * TTS provider configuration.
 */
object TtsModels {
    // Sarvam TTS
    const val SARVAM_MODEL = "bulbul-v3"
    const val SARVAM_ENDPOINT = "https://api.sarvam.ai/text-to-speech"
    
    // Google TTS
    const val GOOGLE_TTS_ENDPOINT = "https://texttospeech.googleapis.com/v1/text:synthesize"
    const val AUDIO_ENCODING_MP3 = "MP3"
}
