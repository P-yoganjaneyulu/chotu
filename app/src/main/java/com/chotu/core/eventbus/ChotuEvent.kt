package com.chotu.core.eventbus

sealed class ChotuEvent {

    // --- SCREEN EVENTS (ScreenSensor) ---
    data class ScreenChanged(
        val packageName: String,
        val activityName: String
    ) : ChotuEvent()

    data class SensitiveUIDetected(
        val type: SensitiveUIType
    ) : ChotuEvent()

    data class AppOpened(
        val packageName: String
    ) : ChotuEvent()

    data class AppClosed(
        val packageName: String
    ) : ChotuEvent()

    data class ElementFound(
        val elementId: String?,
        val text: String?,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int
    ) : ChotuEvent()

    // --- VOICE EVENTS (VoiceSensor) ---
    data class CommandSpoken(
        val text: String,
        val language: String
    ) : ChotuEvent()
    
    /**
     * Voice input transcribed text - used for macro voice commands and skill routing.
     * This is a general-purpose voice input event that can be processed by any listener.
     */
    data class VoiceInput(
        val transcript: String,
        val language: String = "en",
        val confidence: Float = 1.0f
    ) : ChotuEvent()

    data class VoicePaused(
        val reason: String
    ) : ChotuEvent()

    data object VoiceResumed : ChotuEvent()

    data class OwnerVerified(
        val confidence: Float
    ) : ChotuEvent()

    data object StrangerDetected : ChotuEvent()

    // --- SIGNAL EVENTS (SignalSensor) ---
    data class NotificationReceived(
        val app: String
    ) : ChotuEvent()

    data class CallStarted(
        val phoneNumber: String?
    ) : ChotuEvent()

    data object CallEnded : ChotuEvent()

    // --- WORLD EVENTS (WorldSensor) ---
    data class BatteryChanged(
        val level: Int,
        val isCharging: Boolean
    ) : ChotuEvent()

    data class NetworkChanged(
        val type: NetworkType
    ) : ChotuEvent()

    data class ThermalWarning(
        val temperature: Float
    ) : ChotuEvent()

    data class StorageLow(
        val availableMB: Long
    ) : ChotuEvent()

    // --- TASK EVENTS (Execution Engine) ---
    data class TaskStarted(
        val taskId: String,
        val goal: String
    ) : ChotuEvent()

    data class TaskCompleted(
        val taskId: String,
        val result: String
    ) : ChotuEvent()

    data class TaskFailed(
        val taskId: String,
        val reason: String
    ) : ChotuEvent()

    data class TaskAborted(
        val taskId: String,
        val byUser: Boolean,
        val reason: String
    ) : ChotuEvent()

    data class StepCompleted(
        val stepNumber: Int,
        val description: String
    ) : ChotuEvent()

    data class StepFailed(
        val stepNumber: Int,
        val reason: String,
        val retryCount: Int
    ) : ChotuEvent()

    // --- ASSISTANT EVENTS (VoiceInteractionService) ---
    data class AssistantInvoked(
        val timestamp: Long,
        val screenPackage: String
    ) : ChotuEvent()

    data class PowerModeChanged(
        val previous: PowerMode,
        val new: PowerMode
    ) : ChotuEvent()

    // --- HOTWORD EVENTS (WakeWordService) ---
    data class HotwordDetected(
        val keyword: String,
        val confidence: Float
    ) : ChotuEvent()

    data object HotwordListeningStarted : ChotuEvent()

    data object HotwordListeningStopped : ChotuEvent()

    // --- SKILL & USER EVENTS ---
    data class SkillPackUpdated(
        val locale: String,
        val version: String
    ) : ChotuEvent()

    data class UserConfirmationReceived(
        val taskId: String,
        val confirmed: Boolean
    ) : ChotuEvent()

    data class UserConfirmationTimeout(
        val taskId: String
    ) : ChotuEvent()

    // --- MACRO EVENTS (MacroRecorder/MacroPlayer) ---
    data class MacroRecordingStarted(
        val macroId: String,
        val name: String?
    ) : ChotuEvent()

    data class MacroRecordingStopped(
        val macroId: String,
        val stepCount: Int
    ) : ChotuEvent()

    data class MacroSaved(
        val macroId: String,
        val name: String,
        val stepCount: Int
    ) : ChotuEvent()

    data class MacroDeleted(
        val macroId: String,
        val name: String
    ) : ChotuEvent()

    data class MacroPlaybackStarted(
        val macroId: String,
        val name: String,
        val speed: Float
    ) : ChotuEvent()

    data class MacroPlaybackCompleted(
        val macroId: String,
        val name: String,
        val completedSteps: Int,
        val totalSteps: Int
    ) : ChotuEvent()

    data class MacroPlaybackFailed(
        val macroId: String,
        val name: String,
        val failedStep: Int,
        val reason: String
    ) : ChotuEvent()
}

enum class SystemMode {
    IDLE,
    LISTENING,
    PLANNING,
    EXECUTING,
    PAUSED,
    BLOCKED,
    SUCCESS,
    ERROR
}

enum class SensitiveUIType {
    PAYMENT,
    PIN,
    BANKING,
    DELETE_CONFIRMATION,
    UNKNOWN
}

enum class NetworkType {
    WIFI,
    G4,
    G3,
    G2,
    NONE
}

enum class PowerMode {
    ACTIVE,
    WATCH,
    SLEEP
}
