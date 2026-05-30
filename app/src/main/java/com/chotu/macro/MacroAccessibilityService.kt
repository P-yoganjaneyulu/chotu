package com.chotu.macro

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.macro.playback.MacroPlayer
import com.chotu.macro.service.MacroRecorder
import com.chotu.macro.voice.MacroVoiceCommandProcessor
import com.chotu.platform.AccessibilityController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Extension of the accessibility service that integrates macro recording and playback.
 * This service intercepts accessibility events and routes them to the macro system.
 */
class MacroAccessibilityService : AccessibilityService() {

    @Inject lateinit var accessibilityController: AccessibilityController
    @Inject lateinit var macroRecorder: MacroRecorder
    @Inject lateinit var macroPlayer: MacroPlayer
    @Inject lateinit var macroVoiceProcessor: MacroVoiceCommandProcessor
    @Inject lateinit var eventBus: EventBus

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    private var isInterceptingEvents = false

    companion object {
        private const val TAG = "MacroAccessibilityService"
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        
        // Attach to accessibility controller
        accessibilityController.attach(this)
        
        // Attach recorder and player to service
        macroRecorder.attach(this)
        macroPlayer.attach(this)
        
        // Configure service info for macro recording
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                        AccessibilityEvent.TYPE_VIEW_CLICKED or
                        AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
                        AccessibilityEvent.TYPE_VIEW_FOCUSED or
                        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or
                        AccessibilityEvent.TYPE_VIEW_SCROLLED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 50
        }
        
        // Start listening for voice commands
        macroVoiceProcessor.start()
        
        // Listen for playback events to emit to event bus
        scope.launch {
            macroPlayer.events.collect { event ->
                when (event) {
                    is com.chotu.macro.playback.PlaybackEvent.MacroCompleted -> {
                        eventBus.emit(ChotuEvent.MacroPlaybackCompleted(
                            macroId = event.macro.id,
                            name = event.macro.name,
                            completedSteps = event.macro.stepCount,
                            totalSteps = event.macro.stepCount
                        ))
                    }
                    is com.chotu.macro.playback.PlaybackEvent.MacroStopped -> {
                        val completedSteps = macroPlayer.state.value.currentStepIndex
                        eventBus.emit(ChotuEvent.MacroPlaybackFailed(
                            macroId = event.macro.id,
                            name = event.macro.name,
                            failedStep = completedSteps,
                            reason = "Stopped by user"
                        ))
                    }
                    is com.chotu.macro.playback.PlaybackEvent.Error -> {
                        val state = macroPlayer.state.value
                        state.currentMacro?.let { macro ->
                            eventBus.emit(ChotuEvent.MacroPlaybackFailed(
                                macroId = macro.id,
                                name = macro.name,
                                failedStep = state.currentStepIndex,
                                reason = event.error.toString()
                            ))
                        }
                    }
                    else -> {}
                }
            }
        }
        
        Log.d(TAG, "MacroAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Route events to the macro recorder if recording is active
        if (macroRecorder.isRecording()) {
            macroRecorder.onAccessibilityEvent(event)
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility service interrupted")
    }

    override fun onDestroy() {
        // Stop any active recording/playback
        if (macroRecorder.isRecording()) {
            macroRecorder.discardRecording()
        }
        macroPlayer.stop()
        
        // Detach from components
        macroRecorder.detach()
        macroPlayer.detach()
        accessibilityController.detach()
        
        super.onDestroy()
        Log.d(TAG, "MacroAccessibilityService destroyed")
    }

    /**
     * Enables or disables event interception for macro recording.
     * When disabled, events won't be recorded even during active recording.
     */
    fun setEventInterception(enabled: Boolean) {
        isInterceptingEvents = enabled
    }

    /**
     * Checks if event interception is currently enabled.
     */
    fun isInterceptingEvents(): Boolean = isInterceptingEvents
}
