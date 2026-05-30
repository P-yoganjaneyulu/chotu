package com.chotu.ui.screens

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotu.agent.ChotuAgentLoop
import com.chotu.agent.FastPathRouter
import com.chotu.agent.VoiceStateManager
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.core.memory.EpisodicMemory
import com.chotu.core.memory.TaskHistoryEntity
import com.chotu.core.response.ChotuResponse
import com.chotu.tools.IntentEngine
import com.chotu.ui.model.ChatMessage
import com.chotu.ui.model.MessageType
import com.chotu.voice.VoiceManager
import com.chotu.voice.VoiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * HomeUiState - Gemini-style home screen with chat session support.
 */
data class HomeUiState(
    val voiceState: VoiceState = VoiceState.Idle,
    val isOverlayVisible: Boolean = false,
    val overlayMessage: String = "Tap to start",
    val lastResponse: ChotuResponse? = null,
    val recentSessions: List<TaskHistoryEntity> = emptyList(),
    val error: String? = null,
    val requiresOverlayPermission: Boolean = false,
    // Chat session state
    val messages: List<ChatMessage> = emptyList(),
    val activeSessionId: String? = null,
    val isTyping: Boolean = false,
    // Suggestions for home screen
    val suggestions: List<String> = listOf(
        "Open Chrome",
        "Set alarm for 6AM",
        "What's the weather?",
        "Call Mom",
        "Search contacts",
        "Calculate 15% tip"
    )
)

private object HomeStateKeys {
    const val VOICE_STATE = "voice_state"
    const val OVERLAY_VISIBLE = "overlay_visible"
    const val OVERLAY_MESSAGE = "overlay_message"
    const val ERROR = "error"
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val voiceManager: VoiceManager,
    private val intentEngine: IntentEngine,
    private val eventBus: EventBus,
    private val episodicMemory: EpisodicMemory,
    private val fastPathRouter: FastPathRouter,
    private val chotuAgentLoop: ChotuAgentLoop,
    private val voiceStateManager: VoiceStateManager,
    private val savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context
) : ViewModel() {

    companion object {
    }

    private val isProcessing = AtomicBoolean(false)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _hintIndex = MutableStateFlow(0)
    val hintIndex: StateFlow<Int> = _hintIndex.asStateFlow()

    private var isInputFocused = false
    private var lastQuery: String = ""
    private var sessionStartTime: Long = 0L

    init {
        restoreFromSavedState()
        voiceStateManager.initialize(viewModelScope)
        observeVoiceState()
        loadRecentSessions()
        startHintCycling()
        observeWakeWordEvents()
    }

    // =========================================================================
    // Wake Word
    // =========================================================================

    private fun observeWakeWordEvents() {
        viewModelScope.launch {
            eventBus.events.collect { event ->
                if (event is ChotuEvent.HotwordDetected) {
                    onWakeWordDetected()
                }
            }
        }
    }

    fun onWakeWordDetected() {
        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(isOverlayVisible = true)
                voiceManager.startListening()
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = e.message,
                    isOverlayVisible = false
                )
            }
        }
    }

    // =========================================================================
    // Hint Cycling
    // =========================================================================

    private fun startHintCycling() {
        viewModelScope.launch {
            while (true) {
                delay(3000)
                if (!isInputFocused && _uiState.value.lastResponse == null) {
                    _hintIndex.value = (_hintIndex.value + 1) % 6
                }
            }
        }
    }

    fun onFocusChanged(focused: Boolean) {
        isInputFocused = focused
    }

    // =========================================================================
    // Processing Lock
    // =========================================================================

    private fun setProcessing(value: Boolean) {
        isProcessing.set(value)
    }

    private fun checkAndSetProcessing(): Boolean {
        return !isProcessing.compareAndSet(false, true)
    }

    // =========================================================================
    // Voice State
    // =========================================================================

    private fun observeVoiceState() {
        viewModelScope.launch {
            voiceManager.voiceState.collect { state ->
                _uiState.value = _uiState.value.copy(
                    voiceState = state,
                    overlayMessage = when (state) {
                        is VoiceState.Idle -> "Tap to start"
                        is VoiceState.Listening -> "Listening..."
                        is VoiceState.Processing -> "Processing..."
                        is VoiceState.Speaking -> "Speaking..."
                        is VoiceState.Paused -> "Paused: ${voiceManager.getPausedReason() ?: "Unknown"}"
                        is VoiceState.Error -> "Error: ${state.message}"
                    }
                )
            }
        }
    }

    // =========================================================================
    // Saved State
    // =========================================================================

    private fun restoreFromSavedState() {
        val isOverlayVisible = savedStateHandle.get<Boolean>(HomeStateKeys.OVERLAY_VISIBLE) ?: false
        val overlayMessage = savedStateHandle.get<String>(HomeStateKeys.OVERLAY_MESSAGE) ?: "Tap to start"
        if (isOverlayVisible) {
            _uiState.value = _uiState.value.copy(
                isOverlayVisible = isOverlayVisible,
                overlayMessage = overlayMessage
            )
        }
    }

    private fun saveToSavedState() {
        savedStateHandle[HomeStateKeys.OVERLAY_VISIBLE] = _uiState.value.isOverlayVisible
        savedStateHandle[HomeStateKeys.OVERLAY_MESSAGE] = _uiState.value.overlayMessage
        savedStateHandle[HomeStateKeys.ERROR] = _uiState.value.error
    }

    // =========================================================================
    // Sessions
    // =========================================================================

    fun loadRecentSessions() {
        viewModelScope.launch {
            try {
                val result = episodicMemory.getRecentTasks()
                val sessions = when (result) {
                    is com.chotu.core.memory.EpisodicDbResult.Success -> result.data
                    is com.chotu.core.memory.EpisodicDbResult.Error -> emptyList()
                }
                _uiState.value = _uiState.value.copy(recentSessions = sessions)
            } catch (e: Exception) {
                Log.e("HomeViewModel", "Failed to load sessions", e)
            }
        }
    }

    /**
     * Save session to database after getting a response.
     * FIX: Called directly after response, not through broken observeResponses flow.
     */
    private suspend fun saveSession(query: String, botResponse: String) {
        if (query.isBlank()) return

        val durationMs = System.currentTimeMillis() - sessionStartTime
        val sessionId = "${System.currentTimeMillis()}-${kotlin.random.Random.nextInt(10000)}"
        val task = TaskHistoryEntity(
            taskId = sessionId,
            goal = query,
            success = true,
            stepsExecuted = 1,
            durationMs = durationMs,
            botResponse = botResponse,
            timestamp = System.currentTimeMillis()
        )
        val result = episodicMemory.insertTask(task)
        if (result is com.chotu.core.memory.EpisodicDbResult.Error) {
            Log.e("HomeViewModel", "Failed to save session: ${result.exception.message}")
        }
        loadRecentSessions()
    }

    // =========================================================================
    // Chat Messages
    // =========================================================================

    private fun addUserMessage(text: String) {
        _uiState.value = _uiState.value.copy(
            messages = _uiState.value.messages + ChatMessage(
                text = text,
                isUser = true
            )
        )
    }

    private fun addBotMessage(text: String) {
        _uiState.value = _uiState.value.copy(
            messages = _uiState.value.messages + ChatMessage(
                text = text,
                isUser = false
            ),
            isTyping = false
        )
    }

    private fun addBotErrorMessage(text: String) {
        _uiState.value = _uiState.value.copy(
            messages = _uiState.value.messages + ChatMessage(
                text = text,
                isUser = false,
                type = MessageType.ERROR
            ),
            isTyping = false
        )
    }

    private fun showTypingIndicator() {
        _uiState.value = _uiState.value.copy(isTyping = true)
    }

    private fun hideTypingIndicator() {
        _uiState.value = _uiState.value.copy(isTyping = false)
    }

    // =========================================================================
    // User Actions
    // =========================================================================

    fun onPillTapped() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isOverlayVisible = true)
            try {
                voiceManager.startListening()
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = e.message,
                    isOverlayVisible = false
                )
            } finally {
                saveToSavedState()
            }
        }
    }

    /**
     * Called when user taps a suggestion chip on the home screen.
     * Creates a new session and processes the suggestion.
     */
    fun onSuggestionClicked(text: String): String {
        val sessionId = "${System.currentTimeMillis()}-${kotlin.random.Random.nextInt(10000)}"
        sessionStartTime = System.currentTimeMillis()
        
        // Start LLM session for conversation continuity
        viewModelScope.launch { chotuAgentLoop.startSession() }
        
        _uiState.value = _uiState.value.copy(
            activeSessionId = sessionId,
            messages = emptyList()
        )
        // Process the suggestion as if user typed it
        onSendText(text)
        return sessionId
    }
    
    /**
     * Called when user enters the chat screen.
     * Starts a new LLM session for conversation continuity.
     */
    fun onEnterChat() {
        // Start LLM session - this persists across messages like ChatGPT/Gemini
        viewModelScope.launch { chotuAgentLoop.startSession() }
    }
    
    /**
     * Called when user leaves the chat screen (goes back to home).
     * Saves the session and clears the LLM session.
     */
    fun onLeaveChat() {
        // Clear LLM session when leaving chat
        viewModelScope.launch { chotuAgentLoop.clearSession() }
        
        // Reset UI state
        _uiState.value = _uiState.value.copy(
            activeSessionId = null,
            messages = emptyList(),
            isTyping = false
        )
    }

    /**
     * Called when user sends a message in the chat screen.
     * Handles both fast-path and LLM processing.
     */
    fun onSendText(text: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(error = null)

            if (checkAndSetProcessing()) {
                Log.d("HomeViewModel", "Already processing, ignoring duplicate request")
                return@launch
            }

            try {
                // Check overlay permission (don't block, just warn)
                val hasOverlayPermission = Settings.canDrawOverlays(context)
                if (!hasOverlayPermission) {
                    Log.w("HomeViewModel", "Overlay permission not granted - continuing without overlay")
                }

                // Initialize session if needed
                if (_uiState.value.activeSessionId == null) {
                    val sessionId = "${System.currentTimeMillis()}-${kotlin.random.Random.nextInt(10000)}"
                    sessionStartTime = System.currentTimeMillis()
                    _uiState.value = _uiState.value.copy(activeSessionId = sessionId)
                    // Start LLM session for conversation continuity
                    chotuAgentLoop.startSession()
                }

                // Add user message to chat
                addUserMessage(text)
                showTypingIndicator()

                // Only show overlay if permission granted
                if (hasOverlayPermission) {
                    _uiState.value = _uiState.value.copy(
                        isOverlayVisible = true,
                        voiceState = VoiceState.Processing,
                        overlayMessage = "Processing..."
                    )
                } else {
                    _uiState.value = _uiState.value.copy(
                        voiceState = VoiceState.Processing
                    )
                }
                saveToSavedState()

                lastQuery = text

                try {
                    // Try fast-path first, then LLM
                    val fastPathResult = fastPathRouter.check(text)
                    val result: ChotuResponse = when (fastPathResult) {
                        is FastPathRouter.RouteResult.Matched -> {
                            fastPathRouter.executeMatch(fastPathResult)
                        }
                        is FastPathRouter.RouteResult.Unmatched -> {
                            chotuAgentLoop.process(text)
                        }
                    }

                    // Extract response text and add to chat
                    val responseText = when (result) {
                        is ChotuResponse.Answer -> result.text
                        is ChotuResponse.ActionCompleted -> result.summary
                        else -> null
                    }

                    val errorMessage = when (result) {
                        is ChotuResponse.Error -> result.message
                        else -> null
                    }

                    if (errorMessage != null) {
                        addBotErrorMessage(errorMessage)
                    } else if (responseText != null) {
                        addBotMessage(responseText)
                    } else {
                        hideTypingIndicator()
                    }

                    // Save session to database
                    val saveText = responseText ?: errorMessage ?: "No response"
                    saveSession(text, saveText)

                    // Update UI state
                    _uiState.value = _uiState.value.copy(
                        lastResponse = result,
                        voiceState = if (errorMessage != null) VoiceState.Error(errorMessage) else VoiceState.Idle,
                        overlayMessage = errorMessage ?: "Tap to start",
                        error = errorMessage,
                        isOverlayVisible = errorMessage != null
                    )
                    saveToSavedState()

                    // Speak the response
                    when (result) {
                        is ChotuResponse.Answer -> {
                            voiceManager.speak(result.text, result.language)
                        }
                        is ChotuResponse.ActionCompleted -> {
                            voiceManager.speak(result.summary, "en")
                        }
                        is ChotuResponse.Error -> {
                            voiceManager.speak("Error: ${result.message}", "en")
                        }
                        else -> {}
                    }

                } catch (e: Exception) {
                    hideTypingIndicator()
                    addBotErrorMessage(e.message ?: "Unknown error")
                    _uiState.value = _uiState.value.copy(
                        error = e.message,
                        voiceState = VoiceState.Error(e.message ?: "Unknown error"),
                        isOverlayVisible = false,
                        overlayMessage = "Error: ${e.message}"
                    )
                    saveToSavedState()
                    voiceManager.speak("Error: ${e.message}", "en")
                }
            } finally {
                setProcessing(false)
            }
        }
    }

    fun onStopTapped() {
        voiceManager.stop()
        _uiState.value = _uiState.value.copy(isOverlayVisible = false)
        saveToSavedState()
    }

    fun onConfirmationResult(confirmed: Boolean) {
        viewModelScope.launch {
            val confirmation = _uiState.value.lastResponse as? ChotuResponse.ConfirmationRequired
            if (confirmation != null) {
                eventBus.emit(ChotuEvent.UserConfirmationReceived(confirmation.context, confirmed))
            }
        }
    }

    fun onTakeoverComplete() {
        voiceManager.resume()
    }

    fun onOverlayPermissionGranted() {
        _uiState.value = _uiState.value.copy(requiresOverlayPermission = false)
        saveToSavedState()
    }

    /**
     * Clear chat messages and go back to home screen.
     */
    fun onClearChat() {
        _uiState.value = _uiState.value.copy(
            messages = emptyList(),
            activeSessionId = null,
            isTyping = false,
            lastResponse = null,
            error = null
        )
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.destroy()
    }
}
