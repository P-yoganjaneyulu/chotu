package com.chotu.voice

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.Volatile

/**
 * Voice state sealed class representing all possible voice assistant states.
 */
sealed class VoiceState {
    object Idle : VoiceState()
    object Listening : VoiceState()
    object Processing : VoiceState()
    object Speaking : VoiceState()
    object Paused : VoiceState()
    data class Error(val message: String) : VoiceState()
}

private const val TAG = "VoiceManager"

/**
 * VoiceManager handles speech-to-text and text-to-speech operations.
 * 
 * Architecture: Domain/Voice Layer
 * - Receives CoroutineScope via DI for event observation
 * - Uses dedicated voiceScope for voice-specific async operations
 * - Manages voice input/output state and engine selection
 */
@Singleton
class VoiceManager @Inject constructor(
    private val context: Context,
    private val eventBus: EventBus,
    private val preferencesManager: PreferencesManager,
    private val scope: CoroutineScope // DI-provided scope for async operations
) {
    
    private var androidStt: AndroidSttEngine? = null
    private var groqStt: GroqSttEngine? = null
    private var customStt: CustomSttEngine? = null
    private var androidTts: AndroidTtsEngine? = null
    
    private var _voiceScope: CoroutineScope? = null
    private val voiceScope: CoroutineScope
        get() {
            ensureVoiceScope()
            return _voiceScope!!
        }

    private val _voiceState = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()
    
    private val _lastResult = MutableStateFlow<SttResult?>(null)
    val lastResult: StateFlow<SttResult?> = _lastResult.asStateFlow()
    
    @Volatile private var isPaused = false
    @Volatile private var pausedReason: String? = null
    
    private var listeningJob: Job? = null

    init {
        initializeEngines()
        observeSignalEvents()
    }

    private fun ensureVoiceScope() {
        if (_voiceScope == null || !_voiceScope!!.isActive) {
            _voiceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        }
    }

    private fun initializeEngines() {
        androidStt = AndroidSttEngine(context)
        androidTts = AndroidTtsEngine(context)
        groqStt = preferencesManager.getGroqSttEngine(context)
        customStt = preferencesManager.getCustomSttEngine()
        
        // FIX: Add logging for STT/TTS engine selection
        Log.d(TAG, "=== Voice Engine Initialization ===")
        
        // Log STT engine selection
        val sttProvider = preferencesManager.getSttProvider()
        val groqSttAvailable = groqStt?.isAvailable() == true
        val customSttAvailable = customStt?.isAvailable() == true
        
        Log.d(TAG, "STT Provider configured: $sttProvider")
        Log.d(TAG, "Groq STT available: $groqSttAvailable (apiKey: ${preferencesManager.getSttApiKey().isNotBlank()})")
        Log.d(TAG, "Custom STT available: $customSttAvailable")
        Log.d(TAG, "Android STT available: ${androidStt?.isAvailable() == true}")
        
        // Log TTS engine selection
        val ttsProvider = preferencesManager.getTtsProvider()
        val ttsApiKey = preferencesManager.getTtsApiKey()
        
        Log.d(TAG, "TTS Provider configured: $ttsProvider")
        Log.d(TAG, "TTS API key present: ${ttsApiKey.isNotBlank()}")
        Log.d(TAG, "Android TTS available: ${androidTts?.isAvailable() == true}")
        
        Log.d(TAG, "===================================")
    }

    private fun observeSignalEvents() {
        voiceScope.launch {
            eventBus.events.collect { event ->
                when (event) {
                    is ChotuEvent.CallStarted -> {
                        withContext(Dispatchers.Main) {
                            pause("Incoming call")
                        }
                    }
                    is ChotuEvent.CallEnded -> {
                        withContext(Dispatchers.Main) {
                            resume()
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    suspend fun startListening() {
        if (isPaused) {
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Paused
            }
            return
        }

        withContext(Dispatchers.Main) {
            _voiceState.value = VoiceState.Listening
        }
        
        try {
            val provider = preferencesManager.getSttProvider()
            
            val result = try {
                when (provider) {
                    SttProvider.GROQ -> {
                        // Try Groq STT with fallback to Android
                        groqStt?.let { stt ->
                            if (stt.isAvailable()) {
                                try {
                                    stt.transcribe()
                                } catch (e: Exception) {
                                    Log.w(TAG, "Groq STT failed, falling back to Android: ${e.message}")
                                    androidStt?.transcribe() ?: throw Exception("STT not available")
                                }
                            } else {
                                Log.w(TAG, "Groq STT not configured, falling back to Android")
                                androidStt?.transcribe() ?: throw Exception("STT not available")
                            }
                        } ?: run {
                            Log.w(TAG, "Groq STT not available, falling back to Android")
                            androidStt?.transcribe() ?: throw Exception("STT not available")
                        }
                    }
                    SttProvider.CUSTOM -> {
                        // Try Custom STT with fallback to Android
                        customStt?.let { stt ->
                            if (stt.isAvailable()) {
                                try {
                                    stt.transcribe()
                                } catch (e: Exception) {
                                    Log.w(TAG, "Custom STT failed, falling back to Android: ${e.message}")
                                    androidStt?.transcribe() ?: throw Exception("STT not available")
                                }
                            } else {
                                Log.w(TAG, "Custom STT not configured, falling back to Android")
                                androidStt?.transcribe() ?: throw Exception("STT not available")
                            }
                        } ?: run {
                            Log.w(TAG, "Custom STT not available, falling back to Android")
                            androidStt?.transcribe() ?: throw Exception("STT not available")
                        }
                    }
                    SttProvider.ANDROID -> {
                        androidStt?.transcribe() ?: throw Exception("STT not available")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    // TODO: i18n - extract to string resources
                    Toast.makeText(
                        context, 
                        "Voice input unavailable. Please try again.", 
                        Toast.LENGTH_SHORT
                    ).show()
                }
                throw e
            }
            
            _lastResult.value = result
            
            // Emit command spoken event
            eventBus.emit(ChotuEvent.CommandSpoken(result.text, result.language))
            
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Processing
            }
            
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Error(e.message ?: "Unknown error")
            }
            delay(2000)
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Idle
            }
        }
    }

    /**
     * Process text input from the user (when they type and send instead of using voice)
     */
    suspend fun processTextInput(text: String) {
        if (isPaused) {
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Paused
            }
            return
        }

        withContext(Dispatchers.Main) {
            _voiceState.value = VoiceState.Processing
        }

        try {
            // Emit the text as a spoken command
            eventBus.emit(ChotuEvent.CommandSpoken(text, "en"))
            
            // The response will be handled by the HomeViewModel observing responses
            
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Error(e.message ?: "Unknown error")
            }
            delay(2000)
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Idle
            }
        }
    }

    suspend fun speak(text: String, language: String) {
        if (isPaused) return
        
        withContext(Dispatchers.Main) {
            _voiceState.value = VoiceState.Speaking
        }
        
        try {
            val tts = androidTts
            if (tts == null) {
                Log.e("VoiceManager", "TTS engine not initialized")
                return
            }
            val engine = preferencesManager.getTtsEngine(tts)
            engine.speak(text, language)
            
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                // TODO: i18n - extract to string resources
                Toast.makeText(context, "Switching to local voice", Toast.LENGTH_SHORT).show()
            }
        } finally {
            withContext(Dispatchers.Main) {
                _voiceState.value = VoiceState.Idle
            }
        }
    }

    fun pause(reason: String) {
        isPaused = true
        pausedReason = reason
        // State updates on Main thread for thread-safety
        _voiceState.value = VoiceState.Paused
        
        // Stop any ongoing operations (can be called from any thread)
        listeningJob?.cancel()
        androidStt?.stop()
        androidTts?.stop()
        
        // Emit paused event
        voiceScope.launch {
            eventBus.emit(ChotuEvent.VoicePaused(reason))
        }
    }

    fun resume() {
        if (!isPaused) return
        
        isPaused = false
        pausedReason = null
        // State updates on Main thread for thread-safety
        _voiceState.value = VoiceState.Idle
        
        // Emit resumed event
        voiceScope.launch {
            eventBus.emit(ChotuEvent.VoiceResumed)
        }
    }

    fun stop() {
        listeningJob?.cancel()
        androidStt?.stop()
        androidTts?.stop()
        _voiceState.value = VoiceState.Idle
    }

    fun isPaused(): Boolean = isPaused

    fun getPausedReason(): String? = pausedReason

    /**
     * Destroys the VoiceManager and releases all resources.
     * This method is thread-safe and should be called when the manager
     * is no longer needed (e.g., when the service is destroyed).
     */
    fun destroy() {
        // 1. Signal that we're stopping to prevent new operations
        isPaused = true
        pausedReason = "destroying"
        
        // 2. Cancel listening job first to stop active voice operations
        listeningJob?.cancel()
        listeningJob = null

        // 3. Stop STT/TTS engines (synchronous cleanup)
        androidStt?.stop()
        androidTts?.shutdown()

        // 4. Cancel voice scope - stops only voice-related coroutines
        _voiceScope?.cancel()
        _voiceScope = null
        
        // 5. Clear engine references
        androidStt = null
        androidTts = null
        groqStt = null
        customStt = null
        
        // 6. Reset state flows
        _voiceState.value = VoiceState.Idle
        _lastResult.value = null
    }
}
