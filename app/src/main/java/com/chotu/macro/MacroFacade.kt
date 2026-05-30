package com.chotu.macro

import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.domain.model.MacroStep
import com.chotu.macro.domain.usecase.DeleteMacroUseCase
import com.chotu.macro.domain.usecase.ListMacrosUseCase
import com.chotu.macro.domain.usecase.PlayMacroUseCase
import com.chotu.macro.domain.usecase.RecordMacroUseCase
import com.chotu.macro.domain.usecase.UpdateMacroUseCase
import com.chotu.macro.playback.PlaybackOptions
import com.chotu.macro.playback.PlaybackResult
import com.chotu.macro.playback.PlaybackState
import com.chotu.macro.service.RecordingState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Facade providing a unified interface for all macro operations.
 * This is the main entry point for UI and other components to interact with the macro system.
 */
@Singleton
class MacroFacade @Inject constructor(
    private val recordMacroUseCase: RecordMacroUseCase,
    private val playMacroUseCase: PlayMacroUseCase,
    private val listMacrosUseCase: ListMacrosUseCase,
    private val deleteMacroUseCase: DeleteMacroUseCase,
    private val updateMacroUseCase: UpdateMacroUseCase,
    private val eventBus: EventBus
) {
    // ==========================================================================
    // Recording
    // ==========================================================================

    /**
     * Current recording state.
     */
    val recordingState: StateFlow<RecordingState> = recordMacroUseCase.recordingState

    /**
     * Recording events.
     */
    val recordingEvents: SharedFlow<*> = recordMacroUseCase.recordingEvents

    /**
     * Starts recording a new macro.
     * @param name Optional name for the macro
     */
    fun startRecording(name: String? = null) {
        recordMacroUseCase.start(name)
    }

    /**
     * Stops the current recording.
     * @return List of recorded steps
     */
    fun stopRecording(): List<MacroStep> {
        return recordMacroUseCase.stop()
    }

    /**
     * Saves the current recording.
     * @param name Optional name override
     * @param description Optional description
     * @return The saved macro, or null if recording is empty
     */
    suspend fun saveRecording(name: String? = null, description: String = ""): Macro? {
        val macro = recordMacroUseCase.save(name, description)
        
        macro?.let {
            eventBus.emit(ChotuEvent.MacroSaved(
                macroId = it.id,
                name = it.name,
                stepCount = it.stepCount
            ))
        }
        
        return macro
    }

    /**
     * Discards the current recording.
     */
    fun discardRecording() {
        recordMacroUseCase.discard()
    }

    /**
     * Pauses the current recording.
     */
    fun pauseRecording() {
        recordMacroUseCase.pause()
    }

    /**
     * Resumes a paused recording.
     */
    fun resumeRecording() {
        recordMacroUseCase.resume()
    }

    /**
     * Checks if currently recording.
     */
    fun isRecording(): Boolean = recordMacroUseCase.isRecording()

    // ==========================================================================
    // Playback
    // ==========================================================================

    /**
     * Current playback state.
     */
    val playbackState: StateFlow<PlaybackState> = playMacroUseCase.playbackState

    /**
     * Playback events.
     */
    val playbackEvents = playMacroUseCase.playbackEvents

    /**
     * Plays a macro by ID.
     */
    suspend fun playById(
        macroId: String,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult? {
        val result = playMacroUseCase.playById(macroId, options)
        
        result?.let { r ->
            emitPlaybackEvents(r, options.speed)
        }
        
        return result
    }

    /**
     * Plays a macro by name.
     */
    suspend fun playByName(
        macroName: String,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult? {
        val result = playMacroUseCase.playByName(macroName, options)
        
        result?.let { r ->
            emitPlaybackEvents(r, options.speed)
        }
        
        return result
    }

    /**
     * Plays a macro.
     */
    suspend fun play(
        macro: Macro,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult {
        val result = playMacroUseCase.play(macro, options)
        emitPlaybackEvents(result, options.speed)
        return result
    }

    /**
     * Pauses playback.
     */
    fun pausePlayback() {
        playMacroUseCase.pause()
    }

    /**
     * Resumes playback.
     */
    fun resumePlayback() {
        playMacroUseCase.resume()
    }

    /**
     * Stops playback.
     */
    fun stopPlayback() {
        playMacroUseCase.stop()
    }

    // ==========================================================================
    // List/Manage
    // ==========================================================================

    /**
     * Gets all macros.
     */
    suspend fun getAllMacros(): List<Macro> {
        return listMacrosUseCase.getAllMacros()
    }

    /**
     * Gets a macro by ID.
     */
    suspend fun getMacroById(id: String): Macro? {
        return listMacrosUseCase.getMacroById(id)
    }

    /**
     * Gets a macro by name.
     */
    suspend fun getMacroByName(name: String): Macro? {
        return listMacrosUseCase.getMacroByName(name)
    }

    /**
     * Searches macros.
     */
    suspend fun searchMacros(query: String): List<Macro> {
        return listMacrosUseCase.searchMacros(query)
    }

    /**
     * Deletes a macro by ID.
     */
    suspend fun deleteMacro(id: String): Boolean {
        val macro = listMacrosUseCase.getMacroById(id)
        val deleted = deleteMacroUseCase.deleteById(id)
        
        if (deleted && macro != null) {
            eventBus.emit(ChotuEvent.MacroDeleted(
                macroId = macro.id,
                name = macro.name
            ))
        }
        
        return deleted
    }

    /**
     * Deletes a macro by name.
     */
    suspend fun deleteMacroByName(name: String): Boolean {
        val macro = listMacrosUseCase.getMacroByName(name)
        val deleted = deleteMacroUseCase.deleteByName(name)
        
        if (deleted && macro != null) {
            eventBus.emit(ChotuEvent.MacroDeleted(
                macroId = macro.id,
                name = macro.name
            ))
        }
        
        return deleted
    }

    /**
     * Renames a macro.
     */
    suspend fun renameMacro(macroId: String, newName: String): Macro? {
        return updateMacroUseCase.rename(macroId, newName)
    }

    /**
     * Updates macro description.
     */
    suspend fun updateDescription(macroId: String, description: String): Macro? {
        return updateMacroUseCase.updateDescription(macroId, description)
    }

    /**
     * Duplicates a macro.
     */
    suspend fun duplicateMacro(macroId: String, newName: String): Macro? {
        return updateMacroUseCase.duplicate(macroId, newName)
    }

    // ==========================================================================
    // Private Helpers
    // ==========================================================================

    private suspend fun emitPlaybackEvents(result: PlaybackResult, speed: Float) {
        eventBus.emit(ChotuEvent.MacroPlaybackStarted(
            macroId = result.macro.id,
            name = result.macro.name,
            speed = speed
        ))
        
        if (result.success) {
            eventBus.emit(ChotuEvent.MacroPlaybackCompleted(
                macroId = result.macro.id,
                name = result.macro.name,
                completedSteps = result.completedSteps,
                totalSteps = result.totalSteps
            ))
        } else {
            eventBus.emit(ChotuEvent.MacroPlaybackFailed(
                macroId = result.macro.id,
                name = result.macro.name,
                failedStep = result.completedSteps,
                reason = result.error?.toString() ?: "Unknown error"
            ))
        }
    }
}
