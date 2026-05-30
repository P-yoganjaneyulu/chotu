package com.chotu.voice

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.chotu.util.LanguageMapper
import com.chotu.voice.AudioConfig.CONNECT_TIMEOUT_SECONDS
import com.chotu.voice.AudioConfig.MAX_RETRIES
import com.chotu.voice.AudioConfig.READ_TIMEOUT_SECONDS
import com.chotu.voice.AudioConfig.RETRY_DELAYS
import com.chotu.voice.AudioConfig.WRITE_TIMEOUT_SECONDS
import com.chotu.voice.RetryConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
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

enum class SttProvider {
    GROQ,
    ANDROID,
    CUSTOM
}

data class SttResult(
    val text: String,
    val language: String,
    val confidence: Float = 1.0f
)

interface SttEngine {
    suspend fun transcribe(audioData: ByteArray? = null): SttResult
    fun detectLanguage(text: String): String
    fun isAvailable(): Boolean
}

@Singleton
class AndroidSttEngine @Inject constructor(
    private val context: Context
) : SttEngine {

    private var recognizer: SpeechRecognizer? = null
    private val _isListening = MutableStateFlow(false)
    val isListening: Flow<Boolean> = _isListening.asStateFlow()

    override suspend fun transcribe(audioData: ByteArray?): SttResult {
        return suspendCancellableCoroutine { continuation ->
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                continuation.resumeWithException(Exception("Speech recognition not available"))
                return@suspendCancellableCoroutine
            }

            val mainHandler = Handler(Looper.getMainLooper())
            
            recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    val errorMessage = getRecognitionErrorMessage(error)
                    mainHandler.post {
                        if (!continuation.isCancelled) {
                            continuation.resumeWithException(Exception(errorMessage))
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    
                    if (!matches.isNullOrEmpty()) {
                        val text = matches[0]
                        val confidence = confidences?.getOrNull(0) ?: 1.0f
                        val language = detectLanguage(text)
                        mainHandler.post {
                            if (!continuation.isCancelled) {
                                continuation.resume(SttResult(text, language, confidence))
                            }
                        }
                    } else {
                        mainHandler.post {
                            if (!continuation.isCancelled) {
                                continuation.resumeWithException(Exception("No speech recognized"))
                            }
                        }
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }

            recognizer?.startListening(intent)
            _isListening.value = true

            continuation.invokeOnCancellation {
                recognizer?.destroy()
                _isListening.value = false
            }
        }
    }

    private fun getRecognitionErrorMessage(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
            SpeechRecognizer.ERROR_CLIENT -> "Client side error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
            SpeechRecognizer.ERROR_NETWORK -> "Network error"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
            SpeechRecognizer.ERROR_NO_MATCH -> "No speech match"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognition service busy"
            SpeechRecognizer.ERROR_SERVER -> "Server error"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input"
            else -> "Unknown error"
        }
    }

    override fun detectLanguage(text: String): String = "en"

    override fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun stop() {
        recognizer?.stopListening()
        recognizer?.destroy()
        recognizer = null
        _isListening.value = false
    }
}

@Singleton
class GroqSttEngine @Inject constructor(
    private val apiKey: String,
    private val context: Context,
    private val httpClient: OkHttpClient? = null
) : SttEngine {

    companion object {
        private const val TAG = "GroqSttEngine"
    }

    private val client = httpClient ?: OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val mediaType = "audio/wav".toMediaType()

    override suspend fun transcribe(audioData: ByteArray?): SttResult {
        if (apiKey.isBlank()) {
            throw IllegalArgumentException("API key is empty. Please configure a valid Groq API key.")
        }
        if (!isNetworkAvailable(context)) {
            throw Exception("No network connectivity available")
        }
        if (audioData == null || audioData.isEmpty()) {
            throw IllegalArgumentException("Audio data is null or empty")
        }

        return withRetry(tag = TAG) {
            withContext(Dispatchers.IO) {
                val tempFile = File.createTempFile(AudioConfig.TEMP_AUDIO_PREFIX, AudioConfig.TEMP_AUDIO_EXTENSION)
                try {
                    tempFile.writeBytes(audioData)
                    
                    val requestBody = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("file", "audio.wav", tempFile.asRequestBody(mediaType))
                        .addFormDataPart("model", SttModels.GROQ_WHISPER)
                        .addFormDataPart("language", SttModels.LANGUAGE_AUTO)
                        .build()
    
                    val request = Request.Builder()
                        .url(SttModels.GROQ_ENDPOINT)
                        .addHeader("Authorization", "Bearer $apiKey")
                        .post(requestBody)
                        .build()
    
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw Exception("Groq API error: ${response.code}")
                        }
                        val responseBody = response.body?.string() ?: ""
                        val text = parseGroqResponse(responseBody)
                        if (text.isEmpty()) {
                            throw Exception("Empty transcription received from API")
                        }
                        SttResult(text, detectLanguage(text))
                    }
                } finally {
                    tempFile.deleteSafe()
                }
            }
        }
    }

    private fun File.deleteSafe() {
        try { if (exists()) delete() } catch (e: Exception) { Log.w(TAG, "Failed to delete temp file: ${e.message}") }
    }

    private fun parseGroqResponse(json: String): String {
        return try { JSONObject(json).optString("text", "") } catch (e: Exception) { "" }
    }

    override fun detectLanguage(text: String): String = LanguageMapper.detectLanguage(text)
    override fun isAvailable(): Boolean = apiKey.isNotBlank()
}

@Singleton
class CustomSttEngine @Inject constructor(
    private val customUrl: String,
    private val apiKey: String,
    private val context: Context,
    private val httpClient: OkHttpClient? = null
) : SttEngine {

    companion object {
        private const val TAG = "CustomSttEngine"
    }

    private val client = httpClient ?: OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val mediaType = "audio/wav".toMediaType()

    override suspend fun transcribe(audioData: ByteArray?): SttResult {
        if (apiKey.isBlank()) {
            throw IllegalArgumentException("Custom STT API key not configured. Please set a valid API key in settings.")
        }
        if (customUrl.isBlank()) {
            throw IllegalArgumentException("Custom STT URL not configured. Please set a valid URL in settings.")
        }
        if (!isNetworkAvailable(context)) {
            throw Exception("No network connectivity available")
        }
        if (audioData == null || audioData.isEmpty()) {
            throw IllegalArgumentException("Audio data is null or empty")
        }

        return withRetry(tag = TAG) {
            withContext(Dispatchers.IO) {
                val tempFile = File.createTempFile(AudioConfig.TEMP_AUDIO_PREFIX, AudioConfig.TEMP_AUDIO_EXTENSION)
                try {
                    tempFile.writeBytes(audioData)
    
                    val requestBody = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("file", "audio.wav", tempFile.asRequestBody(mediaType))
                        .addFormDataPart("model", SttModels.OPENAI_WHISPER)
                        .addFormDataPart("language", SttModels.LANGUAGE_AUTO)
                        .build()
    
                    val request = Request.Builder()
                        .url(buildEndpoint())
                        .addHeader("Authorization", "Bearer $apiKey")
                        .post(requestBody)
                        .build()
    
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            val errorBody = response.body?.string() ?: ""
                            throw Exception("Custom STT API error (${response.code}): $errorBody")
                        }
                        val responseBody = response.body?.string() ?: ""
                        val text = parseResponse(responseBody)
                        if (text.isEmpty()) {
                            throw Exception("Empty transcription received from custom STT API")
                        }
                        SttResult(text, detectLanguage(text))
                    }
                } finally {
                    tempFile.deleteSafe()
                }
            }
        }
    }

    private fun File.deleteSafe() {
        try { if (exists()) delete() } catch (e: Exception) { Log.w(TAG, "Failed to delete temp file: ${e.message}") }
    }

    private fun buildEndpoint(): String {
        var baseUrl = customUrl.trimEnd('/')
        if (!baseUrl.contains(SttModels.OPENAI_ENDPOINT_PATH)) {
            baseUrl += SttModels.OPENAI_ENDPOINT_PATH
        }
        return baseUrl
    }

    private fun parseResponse(json: String): String {
        return try { JSONObject(json).optString("text", "") } catch (e: Exception) { "" }
    }

    override fun detectLanguage(text: String): String = LanguageMapper.detectLanguage(text)
    override fun isAvailable(): Boolean = apiKey.isNotBlank() && customUrl.isNotBlank()
}
