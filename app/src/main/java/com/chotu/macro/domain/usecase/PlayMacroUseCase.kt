package com.chotu.macro.domain.usecase

import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.playback.MacroPlayer
import com.chotu.macro.playback.PlaybackOptions
import com.chotu.macro.playback.PlaybackResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Use case for playing back a macro.
 * Provides a clean interface for executing recorded macros.
 */
@Singleton
class PlayMacroUseCase @Inject constructor(
    private val macroRepository: MacroRepository,
    private val macroPlayer: MacroPlayer
) {
    /**
     * Current playback state.
     */
    val playbackState = macroPlayer.state

    /**
     * Playback events flow.
     */
    val playbackEvents = macroPlayer.events

    /**
     * Plays a macro by its ID.
     * @param macroId The ID of the macro to play
     * @param options Playback options
     * @return PlaybackResult indicating success/failure
     */
    suspend fun playById(
        macroId: String,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult? {
        val macro = macroRepository.getMacroById(macroId) ?: return null
        macroPlayer.play(macro, options)
        
        // Wait for playback to complete
        return waitForCompletion()
    }

    /**
     * Plays a macro by its name.
     * @param macroName The name of the macro to play
     * @param options Playback options
     * @return PlaybackResult indicating success/failure
     */
    suspend fun playByName(
        macroName: String,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult? {
        val macro = macroRepository.getMacroByName(macroName) 
            ?: macroRepository.searchMacros(macroName).firstOrNull()
            ?: return null
        
        macroPlayer.play(macro, options)
        return waitForCompletion()
    }

    /**
     * Plays a macro directly.
     * @param macro The macro to play
     * @param options Playback options
     */
    suspend fun play(
        macro: Macro,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult {
        macroPlayer.play(macro, options)
        return waitForCompletion() ?: PlaybackResult(
            success = false,
            macro = macro,
            completedSteps = 0,
            totalSteps = macro.stepCount,
            durationMs = 0,
            error = com.chotu.macro.playback.PlaybackError.Unexpected("Playback failed")
        )
    }

    /**
     * Pauses the current playback.
     */
    fun pause() {
        macroPlayer.pause()
    }

    /**
     * Resumes paused playback.
     */
    fun resume() {
        macroPlayer.resume()
    }

    /**
     * Stops the current playback.
     */
    fun stop() {
        macroPlayer.stop()
    }

    /**
     * Seeks to a specific step (when paused).
     */
    suspend fun seekTo(stepIndex: Int) {
        macroPlayer.seekTo(stepIndex)
    }

    /**
     * Adds a playback listener.
     */
    fun addListener(listener: com.chotu.macro.playback.PlaybackListener) {
        macroPlayer.addListener(listener)
    }

    /**
     * Removes a playback listener.
     */
    fun removeListener(listener: com.chotu.macro.playback.PlaybackListener) {
        macroPlayer.removeListener(listener)
    }

    private suspend fun waitForCompletion(): PlaybackResult? {
        val macro = macroPlayer.state.value.currentMacro ?: return null
        val startTime = System.currentTimeMillis()
        val totalSteps = macro.stepCount
        
        // Wait for playback to complete or fail
        while (macroPlayer.state.value.status in listOf(
            com.chotu.macro.playback.PlaybackState.Status.PLAYING,
            com.chotu.macro.playback.PlaybackState.Status.PAUSED
        )) {
            kotlinx.coroutines.delay(100)
        }
        
        val finalState = macroPlayer.state.value
        val duration = System.currentTimeMillis() - startTime
        
        return PlaybackResult(
            success = finalState.status == com.chotu.macro.playback.PlaybackState.Status.COMPLETED,
            macro = macro,
            completedSteps = finalState.currentStepIndex,
            totalSteps = totalSteps,
            durationMs = duration,
            error = finalState.error
        )
    }
}
