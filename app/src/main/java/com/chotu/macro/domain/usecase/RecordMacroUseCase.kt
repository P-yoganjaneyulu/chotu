package com.chotu.macro.domain.usecase

import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.service.MacroRecorder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Use case for recording a new macro.
 * Provides a clean interface for starting, stopping, and saving recordings.
 */
@Singleton
class RecordMacroUseCase @Inject constructor(
    private val macroRecorder: MacroRecorder,
    private val macroRepository: MacroRepository
) {
    /**
     * Current recording state.
     */
    val recordingState = macroRecorder.state

    /**
     * Recording events flow.
     */
    val recordingEvents = macroRecorder.events

    /**
     * Starts a new macro recording session.
     * @param name Optional name for the macro
     */
    fun start(name: String? = null) {
        macroRecorder.startRecording(name)
    }

    /**
     * Stops the current recording without saving.
     * @return List of recorded steps
     */
    fun stop(): List<com.chotu.macro.domain.model.MacroStep> {
        return macroRecorder.stopRecording()
    }

    /**
     * Saves the current recording as a macro.
     * @param name Optional name override
     * @param description Optional description
     * @return The saved macro, or null if recording is empty
     */
    suspend fun save(name: String? = null, description: String = ""): Macro? {
        return macroRecorder.saveMacro(name, description)
    }

    /**
     * Discards the current recording without saving.
     */
    fun discard() {
        macroRecorder.discardRecording()
    }

    /**
     * Pauses the current recording.
     */
    fun pause() {
        macroRecorder.pauseRecording()
    }

    /**
     * Resumes a paused recording.
     */
    fun resume() {
        macroRecorder.resumeRecording()
    }

    /**
     * Checks if currently recording.
     */
    fun isRecording(): Boolean = macroRecorder.isRecording()

    /**
     * Gets elapsed recording time.
     */
    fun getElapsedTime(): Long = macroRecorder.getElapsedTime()
}
