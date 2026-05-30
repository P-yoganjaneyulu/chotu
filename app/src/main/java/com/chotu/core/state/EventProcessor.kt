package com.chotu.core.state

import com.chotu.core.Constants
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.SystemMode
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EventProcessor @Inject constructor() {

    fun process(state: AppState, event: ChotuEvent): AppState {
        return when (event) {
            // --- SCREEN EVENTS ---
            is ChotuEvent.ScreenChanged -> state.copy(
                screenContext = state.screenContext.copy(
                    packageName = event.packageName,
                    activityName = event.activityName,
                    isSensitive = false,
                    sensitiveType = null
                )
            )

            is ChotuEvent.SensitiveUIDetected -> state.copy(
                screenContext = state.screenContext.copy(
                    isSensitive = true,
                    sensitiveType = event.type
                ),
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = true,
                    blockReason = "Sensitive UI detected: ${event.type}"
                )
            )

            is ChotuEvent.AppOpened -> state.copy(
                screenContext = state.screenContext.copy(
                    packageName = event.packageName
                )
            )

            is ChotuEvent.AppClosed -> state

            is ChotuEvent.ElementFound -> state

            // --- VOICE EVENTS ---
            is ChotuEvent.CommandSpoken -> state.copy(
                mode = SystemMode.PLANNING,
                currentTask = Task(
                    taskId = generateTaskId(),
                    goal = event.text
                )
            )

            is ChotuEvent.VoiceInput -> state.copy(
                mode = SystemMode.LISTENING
            )

            is ChotuEvent.VoicePaused -> state.copy(
                mode = SystemMode.PAUSED,
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = true,
                    blockReason = event.reason
                )
            )

            is ChotuEvent.VoiceResumed -> state.copy(
                mode = SystemMode.IDLE,
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = false,
                    blockReason = null
                )
            )

            is ChotuEvent.OwnerVerified -> state

            is ChotuEvent.StrangerDetected -> state

            // --- SIGNAL EVENTS ---
            is ChotuEvent.NotificationReceived -> state

            is ChotuEvent.CallStarted -> state.copy(
                mode = if (state.mode == SystemMode.EXECUTING) 
                       SystemMode.PAUSED else state.mode,
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = state.mode == SystemMode.EXECUTING,
                    blockReason = if (state.mode == SystemMode.EXECUTING) 
                                  Constants.BLOCK_REASON_CALL_PAUSED else null
                )
            )

            is ChotuEvent.CallEnded -> state.copy(
                mode = if (state.safetyStatus.blockReason == Constants.BLOCK_REASON_CALL_PAUSED)
                       SystemMode.EXECUTING
                   else state.mode,
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = false,
                    blockReason = null
                )
            )

            // --- WORLD EVENTS ---
            is ChotuEvent.BatteryChanged -> state.copy(
                worldContext = state.worldContext.copy(
                    batteryLevel = event.level,
                    isCharging = event.isCharging
                )
            )

            is ChotuEvent.NetworkChanged -> state.copy(
                worldContext = state.worldContext.copy(
                    networkType = event.type
                )
            )

            is ChotuEvent.ThermalWarning -> state.copy(
                worldContext = state.worldContext.copy(
                    thermalOk = false
                ),
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = true,
                    blockReason = "Device overheating: ${event.temperature}°C"
                )
            )

            is ChotuEvent.StorageLow -> state.copy(
                worldContext = state.worldContext.copy(
                    storageOk = false
                ),
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = true,
                    blockReason = "Low storage: ${event.availableMB}MB"
                )
            )

            // --- TASK EVENTS ---
            is ChotuEvent.TaskStarted -> state.copy(
                mode = SystemMode.EXECUTING,
                currentTask = state.currentTask?.copy(
                    taskId = event.taskId
                ),
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = false,
                    blockReason = null
                )
            )

            is ChotuEvent.TaskCompleted -> state.copy(
                mode = SystemMode.SUCCESS,
                currentTask = null
            )

            is ChotuEvent.TaskFailed -> state.copy(
                mode = SystemMode.ERROR,
                currentTask = null,
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = false,
                    blockReason = event.reason
                )
            )

            is ChotuEvent.TaskAborted -> state.copy(
                mode = SystemMode.IDLE,
                currentTask = null,
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = false,
                    blockReason = if (event.byUser) "User aborted" else event.reason
                )
            )

            is ChotuEvent.StepCompleted -> state.copy(
                currentTask = state.currentTask?.copy(
                    currentStepIndex = event.stepNumber
                )
            )

            is ChotuEvent.StepFailed -> state.copy(
                currentTask = state.currentTask?.copy(
                    currentStepIndex = event.stepNumber
                )
            )

            // --- ASSISTANT EVENTS ---
            is ChotuEvent.AssistantInvoked -> state.copy(
                mode = SystemMode.LISTENING,
                screenContext = state.screenContext.copy(
                    packageName = event.screenPackage
                )
            )

            is ChotuEvent.PowerModeChanged -> state.copy(
                worldContext = state.worldContext.copy(
                    powerMode = event.new
                )
            )

            // --- SKILL & USER EVENTS ---
            is ChotuEvent.SkillPackUpdated -> state

            is ChotuEvent.UserConfirmationReceived -> state.copy(
                safetyStatus = state.safetyStatus.copy(
                    requiresConfirmation = false,
                    confirmationTaskId = null,
                    isBlocked = !event.confirmed,
                    blockReason = if (!event.confirmed) "User denied confirmation" else null
                )
            )

            is ChotuEvent.UserConfirmationTimeout -> state.copy(
                mode = SystemMode.ERROR,
                currentTask = null,
                safetyStatus = state.safetyStatus.copy(
                    isBlocked = true,
                    blockReason = "User confirmation timeout",
                    requiresConfirmation = false,
                    confirmationTaskId = null
                )
            )

            // --- HOTWORD EVENTS ---
            is ChotuEvent.HotwordDetected -> state

            is ChotuEvent.HotwordListeningStarted -> state

            is ChotuEvent.HotwordListeningStopped -> state

            // --- MACRO EVENTS ---
            is ChotuEvent.MacroRecordingStarted -> state

            is ChotuEvent.MacroRecordingStopped -> state

            is ChotuEvent.MacroSaved -> state

            is ChotuEvent.MacroDeleted -> state

            is ChotuEvent.MacroPlaybackStarted -> state

            is ChotuEvent.MacroPlaybackCompleted -> state

            is ChotuEvent.MacroPlaybackFailed -> state
        }
    }

    private fun generateTaskId(): String = UUID.randomUUID().toString()
}
