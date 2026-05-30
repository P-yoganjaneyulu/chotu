package com.chotu.sensors

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VoiceSensor @Inject constructor(
    private val eventBus: EventBus
) {
    private var speechRecognizer: SpeechRecognizer? = null
    private val parentJob = SupervisorJob()
    private val scope = CoroutineScope(parentJob + Dispatchers.Main)

    fun startListening(context: Context) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.w(TAG, "Speech recognition not available on this device")
            return
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        if (speechRecognizer == null) {
            Log.w(TAG, "Failed to create SpeechRecognizer")
            return
        }
        
        val detectedLanguage = detectSystemLanguage(context)
        
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, detectedLanguage)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, detectedLanguage)
        }
        
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull() ?: return
                scope.launch {
                    eventBus.emit(ChotuEvent.CommandSpoken(text = text, language = detectedLanguage))
                }
            }

            override fun onError(error: Int) {
                Log.w(TAG, "Speech recognition error: $error")
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        speechRecognizer?.startListening(intent)
    }

    private fun detectSystemLanguage(context: Context): String {
        val locale = Locale.getDefault()
        val language = locale.language
        
        return when (language) {
            "hi" -> "hi-IN"
            "te" -> "te-IN"
            "ta" -> "ta-IN"
            "ml" -> "ml-IN"
            "kn" -> "kn-IN"
            "bn" -> "bn-IN"
            "gu" -> "gu-IN"
            "mr" -> "mr-IN"
            else -> "en-IN"
        }
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }

    fun destroy() {
        stopListening()
        parentJob.cancel()
    }

    companion object {
        private const val TAG = "VoiceSensor"
    }
}
