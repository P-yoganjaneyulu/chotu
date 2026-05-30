package com.chotu.macro.voice

import android.util.Log
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.playback.PlaybackOptions
import com.chotu.macro.service.MacroRecorder
import com.chotu.macro.playback.MacroPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Processes voice commands for macro operations.
 * Listens for CommandSpoken events and translates them to macro actions.
 */
@Singleton
class MacroVoiceCommandProcessor @Inject constructor(
    private val macroRecorder: MacroRecorder,
    private val macroPlayer: MacroPlayer,
    private val macroRepository: MacroRepository,
    private val eventBus: EventBus
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    private val _results = MutableSharedFlow<MacroCommandResult>()
    val results: SharedFlow<MacroCommandResult> = _results.asSharedFlow()
    
    private var isProcessing = false
    
    companion object {
        private const val TAG = "MacroVoiceProcessor"
    }

    /**
     * Starts listening for voice commands.
     */
    fun start() {
        if (isProcessing) return
        isProcessing = true
        
        scope.launch {
            eventBus.events.collect { event ->
                when (event) {
                    is ChotuEvent.CommandSpoken -> {
                        handleCommand(event.text)
                    }
                    else -> {}
                }
            }
        }
        
        Log.d(TAG, "Voice command processor started")
    }

    /**
     * Processes a text command (for non-voice input).
     */
    suspend fun processCommand(command: String) {
        handleCommand(command)
    }

    /**
     * Handles a voice command by parsing and executing it.
     */
    private suspend fun handleCommand(command: String) {
        val intent = MacroVoiceIntent.parse(command)
        
        Log.d(TAG, "Processing voice intent: $intent")
        
        when (intent) {
            is MacroVoiceIntent.StartRecording -> {
                handleStartRecording(intent.name)
            }
            is MacroVoiceIntent.StopRecording -> {
                handleStopRecording()
            }
            is MacroVoiceIntent.SaveRecording -> {
                handleSaveRecording(intent.name)
            }
            is MacroVoiceIntent.DiscardRecording -> {
                handleDiscardRecording()
            }
            is MacroVoiceIntent.PlayMacro -> {
                handlePlayMacro(intent.macroName, intent.speed)
            }
            is MacroVoiceIntent.PausePlayback -> {
                handlePausePlayback()
            }
            is MacroVoiceIntent.ResumePlayback -> {
                handleResumePlayback()
            }
            is MacroVoiceIntent.StopPlayback -> {
                handleStopPlayback()
            }
            is MacroVoiceIntent.ListMacros -> {
                handleListMacros()
            }
            is MacroVoiceIntent.DeleteMacro -> {
                handleDeleteMacro(intent.macroName)
            }
            is MacroVoiceIntent.RenameMacro -> {
                handleRenameMacro(intent.oldName, intent.newName)
            }
            is MacroVoiceIntent.Unknown -> {
                emitResult(MacroCommandResult.Unknown(command))
            }
        }
    }

    // ==========================================================================
    // Command Handlers
    // ==========================================================================

    private fun handleStartRecording(name: String?) {
        if (macroRecorder.isRecording()) {
            scope.launch {
                emitResult(MacroCommandResult.Error("Already recording"))
            }
            return
        }
        
        macroRecorder.startRecording(name)
        
        scope.launch {
            emitResult(MacroCommandResult.RecordingStarted(name))
        }
    }

    private suspend fun handleStopRecording() {
        if (!macroRecorder.isRecording()) {
            emitResult(MacroCommandResult.Error("Not currently recording"))
            return
        }
        
        val steps = macroRecorder.stopRecording()
        
        scope.launch {
            emitResult(
                if (steps.isEmpty()) {
                    MacroCommandResult.Error("Recording was empty")
                } else {
                    MacroCommandResult.RecordingStopped(steps.size)
                }
            )
        }
    }

    private suspend fun handleSaveRecording(name: String) {
        val macro = macroRecorder.saveMacro(name)
        
        scope.launch {
            emitResult(
                if (macro != null) {
                    MacroCommandResult.MacroSaved(macro)
                } else {
                    MacroCommandResult.Error("Failed to save recording")
                }
            )
        }
    }

    private fun handleDiscardRecording() {
        macroRecorder.discardRecording()
        
        scope.launch {
            emitResult(MacroCommandResult.RecordingDiscarded)
        }
    }

    private suspend fun handlePlayMacro(name: String, speed: Float) {
        val options = PlaybackOptions(speed = speed)
        val result = macroPlayer.play(name, options)
        
        scope.launch {
            emitResult(
                if (result != null) {
                    MacroCommandResult.PlaybackStarted(result.macro, speed)
                } else {
                    MacroCommandResult.Error("Macro not found: $name")
                }
            )
        }
    }

    private fun handlePausePlayback() {
        macroPlayer.pause()
        
        scope.launch {
            emitResult(MacroCommandResult.PlaybackPaused)
        }
    }

    private fun handleResumePlayback() {
        macroPlayer.resume()
        
        scope.launch {
            emitResult(MacroCommandResult.PlaybackResumed)
        }
    }

    private fun handleStopPlayback() {
        macroPlayer.stop()
        
        scope.launch {
            emitResult(MacroCommandResult.PlaybackStopped)
        }
    }

    private suspend fun handleListMacros() {
        val macros = macroRepository.getAllMacros()
        
        scope.launch {
            emitResult(MacroCommandResult.MacroList(macros))
        }
    }

    private suspend fun handleDeleteMacro(name: String) {
        val macro = macroRepository.getMacroByName(name)
        
        if (macro == null) {
            scope.launch {
                emitResult(MacroCommandResult.Error("Macro not found: $name"))
            }
            return
        }
        
        macroRepository.deleteMacro(macro.id)
        
        scope.launch {
            emitResult(MacroCommandResult.MacroDeleted(macro))
        }
    }

    private suspend fun handleRenameMacro(oldName: String, newName: String) {
        val macro = macroRepository.getMacroByName(oldName)
        
        if (macro == null) {
            scope.launch {
                emitResult(MacroCommandResult.Error("Macro not found: $oldName"))
            }
            return
        }
        
        val updated = macro.copy(name = newName)
        macroRepository.saveMacro(updated)
        
        scope.launch {
            emitResult(MacroCommandResult.MacroRenamed(macro, newName))
        }
    }

    private suspend fun emitResult(result: MacroCommandResult) {
        _results.emit(result)
        
        // Also emit to event bus for broader system notification
        val event = when (result) {
            is MacroCommandResult.RecordingStarted -> ChotuEvent.MacroRecordingStarted(
                macroId = "", // Recording not yet saved, no ID
                name = result.name
            )
            is MacroCommandResult.RecordingStopped -> ChotuEvent.MacroRecordingStopped(
                macroId = "", // Recording not yet saved, no ID
                stepCount = result.stepCount
            )
            is MacroCommandResult.MacroSaved -> ChotuEvent.MacroSaved(
                macroId = result.macro.id,
                name = result.macro.name,
                stepCount = result.macro.steps.size
            )
            else -> null
        }
        
        event?.let { eventBus.emit(it) }
    }
}

/**
 * Result of a macro voice command.
 */
sealed class MacroCommandResult {
    // Recording results
    data class RecordingStarted(val name: String?) : MacroCommandResult()
    data class RecordingStopped(val stepCount: Int) : MacroCommandResult()
    object RecordingDiscarded : MacroCommandResult()
    
    // Macro results
    data class MacroSaved(val macro: Macro) : MacroCommandResult()
    data class MacroDeleted(val macro: Macro) : MacroCommandResult()
    data class MacroRenamed(val oldMacro: Macro, val newName: String) : MacroCommandResult()
    data class MacroList(val macros: List<Macro>) : MacroCommandResult()
    
    // Playback results
    data class PlaybackStarted(val macro: Macro, val speed: Float) : MacroCommandResult()
    object PlaybackPaused : MacroCommandResult()
    object PlaybackResumed : MacroCommandResult()
    object PlaybackStopped : MacroCommandResult()
    
    // Error/unknown
    data class Error(val message: String) : MacroCommandResult()
    data class Unknown(val command: String) : MacroCommandResult()
}


