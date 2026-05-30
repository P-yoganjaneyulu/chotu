package com.chotu.macro.playback

import android.accessibilityservice.AccessibilityService
import android.util.Log
import com.chotu.analytics.AnalyticsTracker
import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.domain.model.MacroStep
import com.chotu.platform.AccessibilityController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Main engine for macro playback.
 * Orchestrates step execution, state management, and event emission.
 *
 * Usage:
 * 1. Call [play] to start playing a macro
 * 2. Use [pause], [resume], [stop] for playback control
 * 3. Add listeners via [addListener] for progress updates
 */
@Singleton
class MacroPlayer @Inject constructor(
    private val macroRepository: MacroRepository,
    private val gestureExecutor: GestureExecutor,
    private val analyticsTracker: AnalyticsTracker
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    private var accessibilityService: AccessibilityService? = null
    private var playbackJob: Job? = null
    
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()
    
    private val _events = MutableSharedFlow<PlaybackEvent>()
    val events: SharedFlow<PlaybackEvent> = _events.asSharedFlow()
    
    private val listeners = mutableListOf<PlaybackListener>()
    
    private var currentMacro: Macro? = null
    private var currentOptions: PlaybackOptions = PlaybackOptions.DEFAULT
    private var currentStepIndex: Int = 0
    private var startTime: Long = 0
    
    companion object {
        private const val TAG = "MacroPlayer"
    }

    /**
     * Attaches the accessibility service.
     */
    fun attach(service: AccessibilityService) {
        accessibilityService = service
        gestureExecutor.attach(service)
    }

    /**
     * Detaches the accessibility service.
     */
    fun detach() {
        gestureExecutor.detach()
        accessibilityService = null
    }

    /**
     * Starts playing a macro.
     * @param macro The macro to play
     * @param options Playback configuration options
     */
    suspend fun play(
        macro: Macro,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult = withContext(Dispatchers.Main) {
        // Cancel any existing playback
        stopPlayback()
        
        if (macro.isEmpty()) {
            val error = PlaybackError.Unexpected("Macro has no steps")
            emitError(error)
            return@withContext PlaybackResult(
                success = false,
                macro = macro,
                completedSteps = 0,
                totalSteps = 0,
                durationMs = 0,
                error = error
            )
        }
        
        currentMacro = macro
        currentOptions = options
        currentStepIndex = 0
        startTime = System.currentTimeMillis()
        
        _state.value = PlaybackState(
            status = PlaybackState.Status.PLAYING,
            currentMacro = macro,
            currentStepIndex = 0,
            totalSteps = macro.stepCount,
            elapsedMs = 0,
            estimatedRemainingMs = estimateRemainingTime(macro, 0, options)
        )
        
        Log.d(TAG, "Starting playback: ${macro.name} (${macro.stepCount} steps)")
        
        // Log macro start
        analyticsTracker.logMacroStarted(
            macroId = macro.id.toString(),
            macroName = macro.name,
            totalSteps = macro.stepCount
        )
        
        playbackJob = scope.launch {
            try {
                executePlayback(macro, options)
            } catch (e: CancellationException) {
                Log.d(TAG, "Playback cancelled")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Playback error: ${e.message}")
                handlePlaybackError(PlaybackError.Unexpected(e.message ?: "Unknown error"))
            }
        }
        
        // Return initial result (will be updated as playback progresses)
        PlaybackResult(
            success = false,
            macro = macro,
            completedSteps = 0,
            totalSteps = macro.stepCount,
            durationMs = 0
        )
    }

    /**
     * Plays a macro by name.
     * @param macroName Name of the macro to play
     * @param options Playback options
     * @return PlaybackResult or null if macro not found
     */
    suspend fun play(
        macroName: String,
        options: PlaybackOptions = PlaybackOptions.DEFAULT
    ): PlaybackResult? {
        val macro = macroRepository.getMacroByName(macroName)
            ?: macroRepository.getAllMacros().find { 
                it.name.equals(macroName, ignoreCase = true) 
            }
        
        return macro?.let { play(it, options) }
    }

    /**
     * Pauses playback. Can be resumed with [resume].
     */
    fun pause() {
        if (_state.value.status != PlaybackState.Status.PLAYING) return
        
        playbackJob?.cancel()
        _state.value = _state.value.copy(status = PlaybackState.Status.PAUSED)
        
        scope.launch {
            _events.emit(PlaybackEvent.Paused)
        }
        
        Log.d(TAG, "Playback paused at step $currentStepIndex")
    }

    /**
     * Resumes paused playback.
     */
    fun resume() {
        if (_state.value.status != PlaybackState.Status.PAUSED) return
        if (currentMacro == null) return
        
        _state.value = _state.value.copy(status = PlaybackState.Status.PLAYING)
        
        playbackJob = scope.launch {
            try {
                // Resume from current step
                executePlayback(currentMacro!!, currentOptions, startOver = false)
            } catch (e: CancellationException) {
                Log.d(TAG, "Playback cancelled")
                throw e
            } catch (e: Exception) {
                handlePlaybackError(PlaybackError.Unexpected(e.message ?: "Unknown error"))
            }
        }
        
        scope.launch {
            _events.emit(PlaybackEvent.Resumed)
        }
        
        Log.d(TAG, "Playback resumed from step $currentStepIndex")
    }

    /**
     * Stops playback completely. Cannot be resumed.
     */
    fun stop() {
        stopPlayback()
        
        currentMacro?.let { macro ->
            scope.launch {
                _events.emit(PlaybackEvent.MacroStopped(macro, currentStepIndex))
            }
        }
        
        Log.d(TAG, "Playback stopped at step $currentStepIndex")
        
        resetState()
    }

    /**
     * Seeks to a specific step in the macro.
     * Only works when paused.
     */
    suspend fun seekTo(stepIndex: Int) {
        if (_state.value.status != PlaybackState.Status.PAUSED) return
        if (currentMacro == null) return
        
        val targetIndex = stepIndex.coerceIn(0, currentMacro!!.stepCount - 1)
        currentStepIndex = targetIndex
        
        _state.value = _state.value.copy(
            currentStepIndex = targetIndex,
            currentStep = currentMacro!!.getStep(targetIndex)
        )
        
        Log.d(TAG, "Seeked to step $stepIndex")
    }

    /**
     * Adds a listener for playback events.
     */
    fun addListener(listener: PlaybackListener) {
        listeners.add(listener)
    }

    /**
     * Removes a playback listener.
     */
    fun removeListener(listener: PlaybackListener) {
        listeners.remove(listener)
    }

    // ==========================================================================
    // Private Implementation
    // ==========================================================================

    private suspend fun executePlayback(
        macro: Macro,
        options: PlaybackOptions,
        startOver: Boolean = true
    ) {
        val startIndex = if (startOver) 0 else currentStepIndex
        
        for (index in startIndex until macro.stepCount) {
            // Check for cancellation
            if (playbackJob?.isCancelled == true) break
            
            val step = macro.getStep(index) ?: continue
            
            // Update state
            currentStepIndex = index
            _state.value = _state.value.copy(
                currentStepIndex = index,
                currentStep = step,
                elapsedMs = System.currentTimeMillis() - startTime,
                estimatedRemainingMs = estimateRemainingTime(macro, index, options)
            )
            
            // Emit step started
            scope.launch {
                _events.emit(PlaybackEvent.StepStarted(step, index))
                notifyListeners { it.onStepStart(step, index) }
            }
            
            // Execute step
            val result = gestureExecutor.executeStep(step, options)
            
            when (result) {
                is GestureExecutor.StepExecutionResult.Success -> {
                    scope.launch {
                        _events.emit(PlaybackEvent.StepCompleted(step, index))
                        notifyListeners { it.onStepComplete(step, index, true) }
                    }
                }
                is GestureExecutor.StepExecutionResult.NotFound -> {
                    if (options.continueOnError) {
                        Log.w(TAG, "Step $index element not found, continuing...")
                        scope.launch {
                            _events.emit(PlaybackEvent.StepFailed(
                                step, index, PlaybackError.ElementNotFound
                            ))
                            notifyListeners { 
                                it.onStepComplete(step, index, false) 
                            }
                        }
                    } else {
                        handlePlaybackError(PlaybackError.ElementNotFound, step, index)
                        return
                    }
                }
                is GestureExecutor.StepExecutionResult.Error -> {
                    if (options.continueOnError) {
                        Log.w(TAG, "Step $index failed: ${result.error}, continuing...")
                        scope.launch {
                            _events.emit(PlaybackEvent.StepFailed(step, index, result.error))
                            notifyListeners { it.onStepComplete(step, index, false) }
                        }
                    } else {
                        handlePlaybackError(result.error, step, index)
                        return
                    }
                }
            }
            
            // Small delay between steps
            if (!options.skipWaits) {
                delay(50)
            }
        }
        
        // Playback completed
        val duration = System.currentTimeMillis() - startTime
        
        _state.value = _state.value.copy(
            status = PlaybackState.Status.COMPLETED,
            elapsedMs = duration,
            estimatedRemainingMs = 0
        )
        
        // Log macro completion
        analyticsTracker.logMacroCompleted(
            macroId = macro.id.toString(),
            stepsCompleted = macro.stepCount,
            totalSteps = macro.stepCount
        )
        
        scope.launch {
            _events.emit(PlaybackEvent.MacroCompleted(macro))
            notifyListeners { it.onMacroComplete(macro) }
        }
        
        Log.d(TAG, "Playback completed in ${duration}ms")
        
        resetState()
    }

    private fun handlePlaybackError(error: PlaybackError, step: MacroStep? = null, index: Int? = null) {
        _state.value = _state.value.copy(
            status = PlaybackState.Status.ERROR,
            error = error
        )
        
        scope.launch {
            _events.emit(PlaybackEvent.Error(error))
            if (step != null && index != null) {
                notifyListeners { it.onError(error, step, index) }
            }
        }
        
        resetState()
    }

    private fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
    }

    private fun resetState() {
        currentMacro = null
        currentStepIndex = 0
        startTime = 0
        
        _state.value = PlaybackState()
    }

    private fun emitError(error: PlaybackError) {
        scope.launch {
            _events.emit(PlaybackEvent.Error(error))
        }
    }

    private fun estimateRemainingTime(macro: Macro, currentIndex: Int, options: PlaybackOptions): Long {
        val remainingSteps = macro.steps.drop(currentIndex)
        val totalDuration = remainingSteps.sumOf { 
            ((it.duration ?: 0) + it.delayBeforeMs).toLong() 
        }
        return (totalDuration / options.speed.toDouble()).toLong()
    }

    private inline fun notifyListeners(action: (PlaybackListener) -> Unit) {
        listeners.forEach { listener ->
            try {
                action(listener)
            } catch (e: Exception) {
                Log.e(TAG, "Listener error: ${e.message}")
            }
        }
    }
}

/**
 * Listener interface for playback events.
 */
interface PlaybackListener {
    fun onStepStart(step: MacroStep, stepIndex: Int)
    fun onStepComplete(step: MacroStep, stepIndex: Int, success: Boolean)
    fun onMacroComplete(macro: Macro)
    fun onError(error: PlaybackError, step: MacroStep, stepIndex: Int)
}
