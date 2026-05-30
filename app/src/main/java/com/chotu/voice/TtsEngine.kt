package com.chotu.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.chotu.util.LanguageMapper
import com.chotu.voice.AudioConfig.CONNECT_TIMEOUT_SECONDS
import com.chotu.voice.AudioConfig.READ_TIMEOUT_SECONDS
import com.chotu.voice.AudioConfig.WRITE_TIMEOUT_SECONDS
import com.chotu.voice.RetryConfig
import com.chotu.voice.RetryConfig.getDelayForAttempt
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okio.BufferedSource
import okio.buffer
import okio.sink
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Check if network is available.
 */
private fun isNetworkAvailable(context: Context): Boolean {
    val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = connectivityManager.activeNetwork ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
           capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

enum class TtsProvider {
    SARVAM,
    GOOGLE,
    ELEVENLABS,
    ANDROID,
    CUSTOM
}

interface TtsEngine {
    suspend fun speak(text: String, language: String)
    fun stop()
    fun isSpeaking(): Boolean
    fun isAvailable(): Boolean
    fun shutdown()
}

@Singleton
class AndroidTtsEngine @Inject constructor(
    private val context: Context
) : TtsEngine, TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: Flow<Boolean> = _isSpeaking.asStateFlow()

    private var currentLanguage = "en"

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isInitialized = true
        }
    }

    override suspend fun speak(text: String, language: String) {
        if (!isInitialized || tts == null) {
            suspendCancellableCoroutine<Unit> { continuation ->
                tts = TextToSpeech(context) { status ->
                    isInitialized = (status == TextToSpeech.SUCCESS)
                    Handler(Looper.getMainLooper()).post {
                        if (isInitialized) continuation.resume(Unit)
                        else continuation.resumeWithException(Exception("TTS init failed: $status"))
                    }
                }
            }
        }

        suspendCancellableCoroutine<Unit> { continuation ->
            val utteranceId = UUID.randomUUID().toString()
            val mainHandler = Handler(Looper.getMainLooper())
            
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { _isSpeaking.value = true }
                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                    mainHandler.post { if (!continuation.isCancelled) continuation.resume(Unit) }
                }
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                    mainHandler.post { if (!continuation.isCancelled) continuation.resumeWithException(Exception("TTS error")) }
                }
            })

            tts?.language = getLocaleForLanguage(language)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    override fun stop() {
        tts?.stop()
        _isSpeaking.value = false
    }

    override fun isSpeaking(): Boolean = tts?.isSpeaking == true
    override fun isAvailable(): Boolean = isInitialized

    private fun getLocaleForLanguage(languageCode: String): Locale {
        return Locale.forLanguageTag(LanguageMapper.toLocaleCode(languageCode))
    }

    override fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}

/**
 * Sarvam AI TTS Engine with streaming audio playback support.
 * 
 * API Documentation: https://docs.sarvam.ai/api-reference-docs/text-to-speech
 * 
 * Features:
 * - Streaming audio playback for faster response
 * - Multiple Indian language support
 * - Multiple voice options
 * - Automatic fallback to Android TTS on failure
 */
@Singleton
class SarvamTtsEngine @Inject constructor(
    private val apiKey: String,
    private val context: Context,
    private val httpClient: OkHttpClient? = null
) : TtsEngine {

    companion object {
        private const val TAG = "SarvamTtsEngine"
        
        // Sarvam API endpoints
        const val SARVAM_TTS_URL = "https://api.sarvam.ai/text-to-speech"
        const val SARVAM_TTS_STREAM_URL = "https://api.sarvam.ai/text-to-speech/stream"
        
        // Audio format
        const val AUDIO_FORMAT_MP3 = "audio/mpeg"
        
        // Model versions
        const val MODEL_V3 = "bulbul-v3"
        const val MODEL_V2 = "bulbul-v2"
        
        // Supported languages with their codes
        val SUPPORTED_LANGUAGES = mapOf(
            "hi" to "hi-IN",  // Hindi
            "en" to "en-IN",  // English (India)
            "ta" to "ta-IN",  // Tamil
            "te" to "te-IN",  // Telugu
            "bn" to "bn-IN",  // Bengali
            "mr" to "mr-IN",  // Marathi
            "kn" to "kn-IN",  // Kannada
            "ml" to "ml-IN",  // Malayalam
            "gu" to "gu-IN",  // Gujarati
            "pa" to "pa-IN",  // Punjabi
            "or" to "od-IN"   // Odia
        )
        
        // Voice options per language
        val VOICE_OPTIONS = mapOf(
            "hi-IN" to listOf("Anushka", "Shubh", "Mithila"),
            "en-IN" to listOf("Machine", "Anushka", "Shubh"),
            "ta-IN" to listOf("Anushka", "Kalai"),
            "te-IN" to listOf("Anushka", "Charan"),
            "bn-IN" to listOf("Anushka", "Ananya"),
            "mr-IN" to listOf("Anushka"),
            "kn-IN" to listOf("Anushka"),
            "ml-IN" to listOf("Anushka", "Midhun"),
            "gu-IN" to listOf("Anushka"),
            "pa-IN" to listOf("Anushka"),
            "od-IN" to listOf("Anushka")
        )
        
        // Default voice
        const val DEFAULT_VOICE = "Anushka"
        
        // Audio encoding
        const val AUDIO_ENCODING = "mp3"
        
        // Max text length
        const val MAX_TEXT_LENGTH = 2500
    }

    private var androidTts: AndroidTtsEngine? = null
    private var mediaPlayer: MediaPlayer? = null
    
    // Cached audio file
    private var currentAudioFile: File? = null

    private val client = httpClient ?: OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())
    
    // State
    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: Flow<Boolean> = _isSpeaking.asStateFlow()

    override suspend fun speak(text: String, language: String) {
        if (!isNetworkAvailable(context)) {
            Log.w(TAG, "No network connectivity - falling back to Android TTS for text: ${text.take(50)}...")
            fallbackToAndroidTts(text, language)
            return
        }

        // Truncate text if too long
        val truncatedText = if (text.length > MAX_TEXT_LENGTH) {
            text.take(MAX_TEXT_LENGTH)
        } else {
            text
        }

        var lastException: Exception? = null
        
        for (attempt in 0 until RetryConfig.MAX_RETRIES) {
            try {
                // Use streaming endpoint for faster response
                val audioFile = withContext(Dispatchers.IO) {
                    fetchStreamingAudio(truncatedText, language)
                }

                if (audioFile != null && audioFile.exists()) {
                    playAudio(audioFile)
                    currentAudioFile = audioFile
                    Log.d(TAG, "Sarvam TTS successful, played audio")
                    return
                } else {
                    throw Exception("No audio file generated")
                }
            } catch (e: java.net.UnknownHostException) {
                lastException = Exception("DNS resolution failed: ${e.message}", e)
                Log.e(TAG, "Sarvam TTS attempt ${attempt + 1} failed (retryable): ${e.message}")
                if (attempt < RetryConfig.MAX_RETRIES - 1) kotlinx.coroutines.delay(getDelayForAttempt(attempt))
            } catch (e: java.net.SocketTimeoutException) {
                lastException = Exception("Sarvam TTS request timed out after 60s", e)
                Log.e(TAG, "Sarvam TTS attempt ${attempt + 1} failed (retryable): ${e.message}")
                if (attempt < RetryConfig.MAX_RETRIES - 1) kotlinx.coroutines.delay(getDelayForAttempt(attempt))
            } catch (e: java.io.IOException) {
                lastException = Exception("IO error: ${e.message}", e)
                Log.e(TAG, "Sarvam TTS attempt ${attempt + 1} failed (retryable): ${e.message}")
                if (attempt < RetryConfig.MAX_RETRIES - 1) kotlinx.coroutines.delay(getDelayForAttempt(attempt))
            } catch (e: Exception) {
                Log.e(TAG, "Sarvam TTS failed with non-retryable error: ${e.message}")
                lastException = e
                break
            }
        }

        Log.w(TAG, "Sarvam TTS failed after ${RetryConfig.MAX_RETRIES} attempts: ${lastException?.message}. Falling back to Android TTS.")
        fallbackToAndroidTts(text, language)
    }

    /**
     * Fetch audio from Sarvam streaming endpoint.
     */
    private suspend fun fetchStreamingAudio(text: String, language: String): File? {
        val languageCode = mapLanguageCode(language)
        val voice = getVoiceForLanguage(languageCode)
        
        val requestBody = JSONObject().apply {
            put("text", text)
            put("target_language", languageCode)
            put("model", MODEL_V3)
            put("voice", voice)
        }.toString().toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url(SARVAM_TTS_STREAM_URL)
            .addHeader("api-subscription-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        return suspendCancellableCoroutine { continuation ->
            client.newCall(request).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    Log.e(TAG, "Request failed: ${e.message}")
                    continuation.resume(null)
                }

                override fun onResponse(call: okhttp3.Call, response: Response) {
                    try {
                        if (!response.isSuccessful) {
                            Log.e(TAG, "API error: ${response.code}")
                            response.close()
                            continuation.resume(null)
                            return
                        }

                        val body = response.body
                        if (body == null) {
                            Log.e(TAG, "Empty response body")
                            response.close()
                            continuation.resume(null)
                            return
                        }

                        // Save to temp file
                        val audioFile = File(context.cacheDir, "sarvam_tts_${System.currentTimeMillis()}.mp3")
                        
                        body.byteStream().use { input ->
                            FileOutputStream(audioFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        
                        response.close()
                        
                        if (audioFile.exists() && audioFile.length() > 0) {
                            continuation.resume(audioFile)
                        } else {
                            continuation.resume(null)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error processing response: ${e.message}")
                        response.close()
                        continuation.resume(null)
                    }
                }
            })

            continuation.invokeOnCancellation {
                client.dispatcher.cancelAll()
            }
        }
    }

    /**
     * Play audio file using MediaPlayer.
     */
    private suspend fun playAudio(audioFile: File) {
        suspendCancellableCoroutine<Unit> { continuation ->
            mainHandler.post {
                try {
                    mediaPlayer?.release()
                    mediaPlayer = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .build()
                        )
                        
                        setDataSource(context, Uri.fromFile(audioFile))
                        
                        setOnPreparedListener {
                            _isSpeaking.value = true
                            start()
                        }
                        
                        setOnCompletionListener {
                            _isSpeaking.value = false
                            if (!continuation.isCompleted) {
                                continuation.resume(Unit)
                            }
                        }
                        
                        setOnErrorListener { _, what, extra ->
                            Log.e(TAG, "MediaPlayer error: what=$what, extra=$extra")
                            _isSpeaking.value = false
                            if (!continuation.isCompleted) {
                                continuation.resumeWithException(Exception("Playback error"))
                            }
                            true
                        }
                        
                        prepareAsync()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error setting up MediaPlayer: ${e.message}")
                    _isSpeaking.value = false
                    if (!continuation.isCompleted) {
                        continuation.resumeWithException(e)
                    }
                }
            }
        }
        
        // Clean up temp file after playback
        mainHandler.postDelayed({
            audioFile.delete()
        }, 1000)
    }

    /**
     * Map language code to Sarvam API format.
     */
    private fun mapLanguageCode(language: String): String {
        val normalized = language.lowercase().take(2)
        return SUPPORTED_LANGUAGES[normalized] ?: "en-IN"
    }

    /**
     * Get default voice for a language.
     */
    private fun getVoiceForLanguage(languageCode: String): String {
        return VOICE_OPTIONS[languageCode]?.firstOrNull() ?: DEFAULT_VOICE
    }

    /**
     * Fallback to Android TTS.
     */
    private suspend fun fallbackToAndroidTts(text: String, language: String) {
        if (androidTts == null) {
            androidTts = AndroidTtsEngine(context)
        }
        androidTts?.speak(text, language)
    }

    override fun stop() {
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
        _isSpeaking.value = false
        androidTts?.stop()
    }

    override fun isSpeaking(): Boolean {
        return _isSpeaking.value || (mediaPlayer?.isPlaying == true)
    }

    override fun isAvailable(): Boolean {
        return apiKey.isNotBlank()
    }

    override fun shutdown() {
        stop()
        mediaPlayer?.release()
        mediaPlayer = null
        androidTts?.shutdown()
        androidTts = null
        client.connectionPool.evictAll()
    }

    /**
     * Get list of supported languages.
     */
    fun getSupportedLanguages(): List<Pair<String, String>> {
        return SUPPORTED_LANGUAGES.map { (code, sarvamCode) ->
            code to sarvamCode
        }
    }

    /**
     * Get voice options for a language.
     */
    fun getVoiceOptions(language: String): List<String> {
        val languageCode = mapLanguageCode(language)
        return VOICE_OPTIONS[languageCode] ?: listOf(DEFAULT_VOICE)
    }
}

@Singleton
class GoogleTtsEngine @Inject constructor(
    private val apiKey: String,
    private val context: Context,
    private val httpClient: OkHttpClient? = null
) : TtsEngine {

    companion object {
        private const val TAG = "GoogleTtsEngine"
    }

    private var androidTts: AndroidTtsEngine? = null

    private val client = httpClient ?: OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    override suspend fun speak(text: String, language: String) {
        if (!isNetworkAvailable(context)) {
            Log.w(TAG, "No network connectivity - falling back to Android TTS for text: ${text.take(50)}...")
            fallbackToAndroidTts(text, language)
            return
        }

        var lastException: Exception? = null
        
        for (attempt in 0 until RetryConfig.MAX_RETRIES) {
            try {
                val audioContent = withContext(Dispatchers.IO) {
                    val requestBody = JSONObject().apply {
                        put("input", JSONObject().put("text", text))
                        put("voice", JSONObject().put("languageCode", mapLanguageCode(language)))
                        put("audioConfig", JSONObject().put("audioEncoding", TtsModels.AUDIO_ENCODING_MP3))
                    }.toString().toRequestBody("application/json".toMediaType())

                    val request = Request.Builder()
                        .url("${TtsModels.GOOGLE_TTS_ENDPOINT}?key=$apiKey")
                        .post(requestBody)
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw Exception("Google TTS API error: ${response.code}")
                        }
                        val responseBody = response.body?.string() ?: ""
                        JSONObject(responseBody).optString("audioContent", "")
                    }
                }

                if (audioContent.isNotEmpty()) {
                    Log.d(TAG, "Google TTS successful")
                    return
                } else {
                    throw Exception("Empty audio response from Google TTS API")
                }
            } catch (e: java.net.UnknownHostException) {
                lastException = Exception("DNS resolution failed: ${e.message}", e)
                Log.e(TAG, "Google TTS attempt ${attempt + 1} failed (retryable): ${e.message}")
                if (attempt < RetryConfig.MAX_RETRIES - 1) kotlinx.coroutines.delay(getDelayForAttempt(attempt))
            } catch (e: java.net.SocketTimeoutException) {
                lastException = Exception("Google TTS request timed out after 60s", e)
                Log.e(TAG, "Google TTS attempt ${attempt + 1} failed (retryable): ${e.message}")
                if (attempt < RetryConfig.MAX_RETRIES - 1) kotlinx.coroutines.delay(getDelayForAttempt(attempt))
            } catch (e: java.io.IOException) {
                lastException = Exception("IO error: ${e.message}", e)
                Log.e(TAG, "Google TTS attempt ${attempt + 1} failed (retryable): ${e.message}")
                if (attempt < RetryConfig.MAX_RETRIES - 1) kotlinx.coroutines.delay(getDelayForAttempt(attempt))
            } catch (e: Exception) {
                Log.e(TAG, "Google TTS failed with non-retryable error: ${e.message}")
                lastException = e
                break
            }
        }

        Log.w(TAG, "Google TTS failed after ${RetryConfig.MAX_RETRIES} attempts: ${lastException?.message}. Falling back to Android TTS.")
        fallbackToAndroidTts(text, language)
    }

    private suspend fun fallbackToAndroidTts(text: String, language: String) {
        if (androidTts == null) {
            androidTts = AndroidTtsEngine(context)
        }
        androidTts?.speak(text, language)
    }

    private fun mapLanguageCode(language: String): String = LanguageMapper.toLocaleCode(language)

    override fun stop() {
        androidTts?.stop()
    }
    override fun isSpeaking(): Boolean = androidTts?.isSpeaking() == true
    override fun isAvailable(): Boolean = apiKey.isNotBlank()

    override fun shutdown() {
        androidTts?.shutdown()
        androidTts = null
        client.connectionPool.evictAll()
    }
}

@Singleton
class CustomTtsEngine @Inject constructor(
    private val customUrl: String,
    private val apiKey: String,
    private val context: Context
) : TtsEngine {

    companion object {
        private const val TAG = "CustomTtsEngine"
    }

    private var androidTts: AndroidTtsEngine? = null

    override suspend fun speak(text: String, language: String) {
        // Placeholder - implement custom endpoint
        // For now, fallback to Android TTS
        if (androidTts == null) {
            androidTts = AndroidTtsEngine(context)
        }
        androidTts?.speak(text, language)
    }

    override fun stop() {
        androidTts?.stop()
    }
    override fun isSpeaking(): Boolean = androidTts?.isSpeaking() == true
    override fun isAvailable(): Boolean = customUrl.isNotBlank()

    override fun shutdown() {
        androidTts?.shutdown()
        androidTts = null
    }
}
