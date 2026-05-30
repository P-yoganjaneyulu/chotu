package com.chotu.macro.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.ActionType
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.domain.model.MacroStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Recording state for the macro recorder.
 */
data class RecordingState(
    val status: Status = Status.IDLE,
    val macroName: String? = null,
    val macroId: String? = null,
    val stepCount: Int = 0,
    val elapsedTimeMs: Long = 0,
    val currentPackage: String? = null,
    val error: RecordingError? = null
) {
    enum class Status {
        /** Not currently recording */
        IDLE,
        
        /** Actively recording user interactions */
        RECORDING,
        
        /** Recording is paused */
        PAUSED,
        
        /** Recording has stopped, macro can be saved */
        STOPPED,
        
        /** Recording encountered an error */
        ERROR
    }
}

/**
 * Events emitted during macro recording.
 */
sealed class RecordingEvent {
    data class StepAdded(val step: MacroStep) : RecordingEvent()
    data class ScreenChanged(val packageName: String) : RecordingEvent()
    data class SensitiveDataDetected(val description: String) : RecordingEvent()
    data class Error(val error: RecordingError) : RecordingEvent()
    data object RecordingStarted : RecordingEvent()
    data object RecordingStopped : RecordingEvent()
    data class RecordingSaved(val macro: Macro) : RecordingEvent()
}

/**
 * Errors that can occur during recording.
 */
sealed class RecordingError {
    data object ServiceNotAvailable : RecordingError()
    data object NoActivityDetected : RecordingError()
    data class SecurityBlocked(val packageName: String) : RecordingError()
    data class SaveFailed(val reason: String) : RecordingError()
    data object EmptyRecording : RecordingError()
}

/**
 * Manages macro recording by intercepting accessibility events.
 * Captures user interactions and stores them as macro steps.
 *
 * Usage:
 * 1. Call [startRecording] to begin recording
 * 2. Interact with the device normally
 * 3. Call [stopRecording] to finish recording
 * 4. Call [saveMacro] or [discardRecording]
 */
@Singleton
class MacroRecorder @Inject constructor(
    private val macroRepository: MacroRepository,
    private val sensitiveDataFilter: SensitiveDataFilter
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    private var accessibilityService: AccessibilityService? = null
    private var startTime: Long = 0
    private var lastStepTime: Long = 0
    private val recordedSteps = mutableListOf<MacroStep>()
    
    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()
    
    private val _events = MutableSharedFlow<RecordingEvent>()
    val events: SharedFlow<RecordingEvent> = _events.asSharedFlow()
    
    // Track the last known screen state to detect changes
    private var lastPackage: String? = null
    
    companion object {
        private const val TAG = "MacroRecorder"
        
        // Minimum delay between recording steps (ms) to avoid duplicates
        private const val MIN_STEP_DELAY_MS = 100
        
        // Event types to capture
        private val CAPTURE_EVENT_TYPES = 
            AccessibilityEvent.TYPE_VIEW_CLICKED or
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
            AccessibilityEvent.TYPE_VIEW_SCROLLED or
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
    }

    /**
     * Attaches the accessibility service for event interception.
     */
    fun attach(service: AccessibilityService) {
        accessibilityService = service
        Log.d(TAG, "MacroRecorder attached to service")
    }

    /**
     * Detaches the accessibility service.
     */
    fun detach() {
        accessibilityService = null
        Log.d(TAG, "MacroRecorder detached from service")
    }

    /**
     * Checks if recording is currently active.
     */
    fun isRecording(): Boolean = _state.value.status == RecordingState.Status.RECORDING

    /**
     * Starts a new macro recording session.
     * @param name Optional name for the macro (will be generated if not provided)
     */
    fun startRecording(name: String? = null) {
        if (accessibilityService == null) {
            handleError(RecordingError.ServiceNotAvailable)
            return
        }
        
        // Reset state
        recordedSteps.clear()
        startTime = System.currentTimeMillis()
        lastStepTime = startTime
        lastPackage = null
        
        val macroId = MacroRepository.generateMacroId()
        val macroName = name ?: "Macro ${System.currentTimeMillis()}"
        
        _state.value = RecordingState(
            status = RecordingState.Status.RECORDING,
            macroName = macroName,
            macroId = macroId,
            stepCount = 0,
            elapsedTimeMs = 0,
            currentPackage = lastPackage
        )
        
        scope.launch {
            _events.emit(RecordingEvent.RecordingStarted)
        }
        
        Log.d(TAG, "Started recording macro: $macroName (ID: $macroId)")
    }

    /**
     * Stops the current recording session.
     * The macro can still be saved or discarded.
     * @return The recorded steps, or empty list if nothing was recorded
     */
    fun stopRecording(): List<MacroStep> {
        if (_state.value.status != RecordingState.Status.RECORDING) {
            return emptyList()
        }
        
        val steps = recordedSteps.toList()
        
        _state.value = _state.value.copy(
            status = RecordingState.Status.STOPPED,
            stepCount = steps.size
        )
        
        scope.launch {
            _events.emit(RecordingEvent.RecordingStopped)
        }
        
        Log.d(TAG, "Stopped recording with ${steps.size} steps")
        
        return steps
    }

    /**
     * Saves the current recording as a macro.
     * @param name Optional name override
     * @param description Optional description
     * @return The saved macro, or null if recording is empty
     */
    suspend fun saveMacro(
        name: String? = null,
        description: String = ""
    ): Macro? {
        val currentState = _state.value
        
        if (recordedSteps.isEmpty()) {
            handleError(RecordingError.EmptyRecording)
            return null
        }
        
        val macroId = currentState.macroId ?: MacroRepository.generateMacroId()
        val macroName = name ?: currentState.macroName ?: "Macro"
        
        val macro = Macro(
            id = macroId,
            name = macroName,
            description = description,
            createdAt = startTime,
            updatedAt = System.currentTimeMillis(),
            steps = recordedSteps.toList()
        )
        
        return try {
            val savedMacro = macroRepository.saveMacro(macro)
            Log.d(TAG, "Saved macro: ${savedMacro.name} with ${savedMacro.stepCount} steps")
            
            scope.launch {
                _events.emit(RecordingEvent.RecordingSaved(savedMacro))
            }
            
            // Reset state
            resetState()
            
            savedMacro
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save macro: ${e.message}")
            handleError(RecordingError.SaveFailed(e.message ?: "Unknown error"))
            null
        }
    }

    /**
     * Discards the current recording without saving.
     */
    fun discardRecording() {
        Log.d(TAG, "Discarded recording with ${recordedSteps.size} steps")
        resetState()
    }

    /**
     * Pauses the current recording.
     */
    fun pauseRecording() {
        if (_state.value.status != RecordingState.Status.RECORDING) return
        
        _state.value = _state.value.copy(status = RecordingState.Status.PAUSED)
        Log.d(TAG, "Recording paused")
    }

    /**
     * Resumes a paused recording.
     */
    fun resumeRecording() {
        if (_state.value.status != RecordingState.Status.PAUSED) return
        
        lastStepTime = System.currentTimeMillis() // Reset timing
        _state.value = _state.value.copy(status = RecordingState.Status.RECORDING)
        Log.d(TAG, "Recording resumed")
    }

    /**
     * Handles an accessibility event during recording.
     * Called by the accessibility service interceptor.
     */
    fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (_state.value.status != RecordingState.Status.RECORDING) return
        
        val currentTime = System.currentTimeMillis()
        
        // Update elapsed time
        _state.value = _state.value.copy(
            elapsedTimeMs = currentTime - startTime
        )
        
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> handleClickEvent(event, currentTime)
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> handleLongClickEvent(event, currentTime)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> handleScrollEvent(event, currentTime)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindowChangeEvent(event, currentTime)
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> handleTextChangeEvent(event, currentTime)
        }
    }

    /**
     * Gets elapsed recording time in milliseconds.
     */
    fun getElapsedTime(): Long = System.currentTimeMillis() - startTime

    // ==========================================================================
    // Private Event Handlers
    // ==========================================================================

    private fun handleClickEvent(event: AccessibilityEvent, currentTime: Long) {
        // Throttle rapid clicks
        if (currentTime - lastStepTime < MIN_STEP_DELAY_MS) return
        
        val source = event.source ?: return
        
        try {
            // Check for sensitive fields
            if (sensitiveDataFilter.isSensitiveField(source)) {
                scope.launch {
                    _events.emit(RecordingEvent.SensitiveDataDetected(
                        source.contentDescription?.toString() ?: "password field"
                    ))
                }
                source.recycle()
                return
            }
            
            val bounds = Rect()
            source.getBoundsInScreen(bounds)
            
            val step = MacroStep(
                macroId = _state.value.macroId ?: "",
                stepIndex = recordedSteps.size,
                actionType = ActionType.TAP,
                targetDescription = buildTargetDescription(source),
                targetPackage = event.packageName?.toString(),
                x = bounds.centerX(),
                y = bounds.centerY(),
                delayBeforeMs = currentTime - lastStepTime
            )
            
            addRecordedStep(step)
            lastStepTime = currentTime
            
        } finally {
            source.recycle()
        }
    }

    private fun handleLongClickEvent(event: AccessibilityEvent, currentTime: Long) {
        if (currentTime - lastStepTime < MIN_STEP_DELAY_MS) return
        
        val source = event.source ?: return
        
        try {
            val bounds = Rect()
            source.getBoundsInScreen(bounds)
            
            val step = MacroStep(
                macroId = _state.value.macroId ?: "",
                stepIndex = recordedSteps.size,
                actionType = ActionType.LONG_PRESS,
                targetDescription = buildTargetDescription(source),
                targetPackage = event.packageName?.toString(),
                x = bounds.centerX(),
                y = bounds.centerY(),
                duration = 1000, // Default long press duration
                delayBeforeMs = currentTime - lastStepTime
            )
            
            addRecordedStep(step)
            lastStepTime = currentTime
            
        } finally {
            source.recycle()
        }
    }

    private fun handleScrollEvent(event: AccessibilityEvent, currentTime: Long) {
        if (currentTime - lastStepTime < MIN_STEP_DELAY_MS) return
        
        val source = event.source ?: return
        
        try {
            val step = MacroStep(
                macroId = _state.value.macroId ?: "",
                stepIndex = recordedSteps.size,
                actionType = ActionType.SCROLL,
                targetDescription = buildTargetDescription(source),
                targetPackage = event.packageName?.toString(),
                delayBeforeMs = currentTime - lastStepTime
            )
            
            addRecordedStep(step)
            lastStepTime = currentTime
            
        } finally {
            source.recycle()
        }
    }

    private fun handleWindowChangeEvent(event: AccessibilityEvent, currentTime: Long) {
        val newPackage = event.packageName?.toString() ?: return
        
        if (newPackage != lastPackage) {
            Log.d(TAG, "Screen changed from $lastPackage to $newPackage")
            lastPackage = newPackage
            
            _state.value = _state.value.copy(currentPackage = newPackage)
            
            scope.launch {
                _events.emit(RecordingEvent.ScreenChanged(newPackage))
            }
            
            // Add app launch step
            val step = MacroStep(
                macroId = _state.value.macroId ?: "",
                stepIndex = recordedSteps.size,
                actionType = ActionType.LAUNCH,
                targetDescription = newPackage,
                targetPackage = newPackage,
                delayBeforeMs = currentTime - lastStepTime
            )
            
            addRecordedStep(step)
            lastStepTime = currentTime
        }
    }

    private fun handleTextChangeEvent(event: AccessibilityEvent, currentTime: Long) {
        // Only capture text changes that might be user input
        // Filter out programmatic text changes
        if (currentTime - lastStepTime < MIN_STEP_DELAY_MS) return
        
        val text = event.text.joinToString("")
        if (text.isEmpty()) return
        
        val source = event.source ?: return
        
        try {
            // Skip if this is a sensitive field
            if (sensitiveDataFilter.isSensitiveField(source)) {
                scope.launch {
                    _events.emit(RecordingEvent.SensitiveDataDetected("text field"))
                }
                source.recycle()
                return
            }
            
            val step = MacroStep(
                macroId = _state.value.macroId ?: "",
                stepIndex = recordedSteps.size,
                actionType = ActionType.TYPE,
                targetDescription = buildTargetDescription(source),
                targetPackage = event.packageName?.toString(),
                text = text,
                delayBeforeMs = currentTime - lastStepTime
            )
            
            addRecordedStep(step)
            lastStepTime = currentTime
            
        } finally {
            source.recycle()
        }
    }

    private fun addRecordedStep(step: MacroStep) {
        recordedSteps.add(step)
        
        _state.value = _state.value.copy(stepCount = recordedSteps.size)
        
        scope.launch {
            _events.emit(RecordingEvent.StepAdded(step))
        }
        
        Log.d(TAG, "Added step ${step.stepIndex}: ${step.actionType}")
    }

    private fun buildTargetDescription(node: AccessibilityNodeInfo): String {
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        val viewId = node.viewIdResourceName
        
        return when {
            !text.isNullOrEmpty() -> text
            !desc.isNullOrEmpty() -> desc
            viewId != null -> viewId.substringAfterLast('.')
            else -> node.className?.toString()?.substringAfterLast('.') ?: "unknown"
        }
    }

    private fun resetState() {
        recordedSteps.clear()
        startTime = 0
        lastStepTime = 0
        lastPackage = null
        
        _state.value = RecordingState()
    }

    private fun handleError(error: RecordingError) {
        _state.value = _state.value.copy(
            status = RecordingState.Status.ERROR,
            error = error
        )
        
        scope.launch {
            _events.emit(RecordingEvent.Error(error))
        }
        
        Log.e(TAG, "Recording error: $error")
    }
}
