package com.chotu.agent

import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.voice.VoiceManager
import com.chotu.voice.VoiceState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Voice state machine for coordinating voice assistant flow.
 * Handles transitions between IDLE, LISTENING, THINKING, SPEAKING states.
 */
@Singleton
class VoiceStateManager @Inject constructor(
    private val eventBus: EventBus,
    private val voiceManager: VoiceManager
) {
    
    private val _agentState = MutableStateFlow<AgentVoiceState>(AgentVoiceState.Idle)
    val agentState: StateFlow<AgentVoiceState> = _agentState.asStateFlow()
    
    private var scope: CoroutineScope? = null
    
    /**
     * Initialize the voice state manager.
     */
    fun initialize(coroutineScope: CoroutineScope) {
        scope = coroutineScope
        observeEvents()
    }
    
    /**
     * Handle wake word detection - start listening.
     */
    suspend fun onWakeWordDetected() {
        _agentState.value = AgentVoiceState.Listening
        voiceManager.startListening()
    }
    
    /**
     * Handle command spoken - start thinking.
     */
    suspend fun onCommandSpoken(text: String) {
        _agentState.value = AgentVoiceState.Thinking
        eventBus.emit(ChotuEvent.CommandSpoken(text, "en"))
    }
    
    /**
     * Handle thinking complete - start speaking.
     */
    suspend fun onThinkingComplete(text: String) {
        _agentState.value = AgentVoiceState.Speaking
        voiceManager.speak(text, "en")
    }
    
    /**
     * Handle speaking complete - return to idle.
     */
    fun onSpeakingComplete() {
        _agentState.value = AgentVoiceState.Idle
    }
    
    /**
     * Handle interruption (new wake word during thinking/speaking).
     */
    suspend fun onInterrupted() {
        val currentState = _agentState.value
        if (currentState is AgentVoiceState.Thinking || currentState is AgentVoiceState.Speaking) {
            _agentState.value = AgentVoiceState.Listening
            voiceManager.stop()
            voiceManager.startListening()
        }
    }
    
    private fun observeEvents() {
        scope?.launch {
            voiceManager.voiceState.collect { voiceState ->
                when (voiceState) {
                    is VoiceState.Idle -> {
                        if (_agentState.value != AgentVoiceState.Listening) {
                            _agentState.value = AgentVoiceState.Idle
                        }
                    }
                    is VoiceState.Speaking -> {
                        _agentState.value = AgentVoiceState.Speaking
                    }
                    is VoiceState.Error -> {
                        _agentState.value = AgentVoiceState.Idle
                    }
                    else -> {}
                }
            }
        }
        
        scope?.launch {
            eventBus.events.collect { event ->
                when (event) {
                    is ChotuEvent.HotwordDetected -> {
                        onWakeWordDetected()
                    }
                    is ChotuEvent.VoicePaused -> {
                        // Handle pause
                    }
                    is ChotuEvent.VoiceResumed -> {
                        // Handle resume
                    }
                    else -> {}
                }
            }
        }
    }
}

sealed class AgentVoiceState {
    object Idle : AgentVoiceState()
    object Listening : AgentVoiceState()
    object Thinking : AgentVoiceState()
    object Speaking : AgentVoiceState()
}
