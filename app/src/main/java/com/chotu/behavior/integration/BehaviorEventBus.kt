package com.chotu.behavior.integration

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.PredictionResult
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SharedFlow bridge between Chotu's EventBus and Behavior Engine.
 * 
 * Subscribes to existing Chotu events and converts them to Behavior Engine pipeline.
 * Publishes: predictions, suggestions, context enrichment requests.
 */
@Singleton
class BehaviorEventBus @Inject constructor(
    private val coreEventBus: EventBus
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    
    // Behavior Engine internal event bus
    private val _behaviorEvents = MutableSharedFlow<BehaviorEvent>(
        replay = 0,
        extraBufferCapacity = 64
    )
    val behaviorEvents: SharedFlow<BehaviorEvent> = _behaviorEvents.asSharedFlow()
    
    // Published predictions for external consumers
    private val _predictions = MutableSharedFlow<PredictionResult>(
        replay = 1,
        extraBufferCapacity = 10
    )
    val predictions: SharedFlow<PredictionResult> = _predictions.asSharedFlow()
    
    // Published suggestions for external consumers
    private val _suggestions = MutableSharedFlow<Suggestion>(
        replay = 1,
        extraBufferCapacity = 10
    )
    val suggestions: SharedFlow<Suggestion> = _suggestions.asSharedFlow()
    
    init {
        // Subscribe to core Chotu events
        scope.launch {
            coreEventBus.events.collect { chotuEvent ->
                handleChotuEvent(chotuEvent)
            }
        }
    }
    
    /**
     * Handle incoming ChotuEvent and convert to BehaviorEvent.
     */
    private suspend fun handleChotuEvent(event: ChotuEvent) {
        when (event) {
            // App events
            is ChotuEvent.AppOpened -> {
                emitBehaviorEvent(
                    BehaviorEvent.AppLaunched(
                        packageHash = hashPackage(event.packageName),
                        timestamp = Instant.now(),
                        isForeground = true
                    )
                )
            }
            
            is ChotuEvent.AppClosed -> {
                emitBehaviorEvent(
                    BehaviorEvent.AppClosed(
                        packageHash = hashPackage(event.packageName),
                        timestamp = Instant.now()
                    )
                )
            }
            
            is ChotuEvent.ScreenChanged -> {
                emitBehaviorEvent(
                    BehaviorEvent.AppChanged(
                        packageHash = hashPackage(event.packageName),
                        activityHash = hashActivity(event.activityName),
                        timestamp = Instant.now()
                    )
                )
            }
            
            // Voice events
            is ChotuEvent.VoiceInput -> {
                emitBehaviorEvent(
                    BehaviorEvent.VoiceCommand(
                        transcript = event.transcript,
                        language = event.language,
                        confidence = event.confidence,
                        timestamp = Instant.now()
                    )
                )
            }
            
            is ChotuEvent.CommandSpoken -> {
                emitBehaviorEvent(
                    BehaviorEvent.VoiceCommand(
                        transcript = event.text,
                        language = event.language,
                        confidence = 1.0f,
                        timestamp = Instant.now()
                    )
                )
            }
            
            // Task events
            is ChotuEvent.TaskCompleted -> {
                emitBehaviorEvent(
                    BehaviorEvent.TaskExecuted(
                        taskId = event.taskId,
                        goal = event.result,
                        result = event.result,
                        success = true,
                        timestamp = Instant.now()
                    )
                )
            }
            
            is ChotuEvent.TaskFailed -> {
                emitBehaviorEvent(
                    BehaviorEvent.TaskExecuted(
                        taskId = event.taskId,
                        goal = "",
                        result = event.reason,
                        success = false,
                        timestamp = Instant.now()
                    )
                )
            }
            
            // Notification events
            is ChotuEvent.NotificationReceived -> {
                emitBehaviorEvent(
                    BehaviorEvent.NotificationReceived(
                        appHash = hashPackage(event.app),
                        timestamp = Instant.now()
                    )
                )
            }
            
            // Battery/power events
            is ChotuEvent.BatteryChanged -> {
                emitBehaviorEvent(
                    BehaviorEvent.SystemStateChanged(
                        batteryLevel = event.level,
                        isCharging = event.isCharging,
                        timestamp = Instant.now()
                    )
                )
            }
            
            // Other events - emit as generic
            else -> {
                // Silently ignore unhandled event types
            }
        }
    }
    
    /**
     * Emit a BehaviorEvent and publish related outputs.
     */
    private suspend fun emitBehaviorEvent(event: BehaviorEvent) {
        _behaviorEvents.emit(event)
        
        // For prediction events, also emit to predictions flow
        if (event is BehaviorEvent.PredictionReady) {
            _predictions.emit(event.prediction)
        }
    }
    
    /**
     * Publish a prediction result.
     */
    suspend fun publishPrediction(prediction: PredictionResult) {
        _predictions.emit(prediction)
    }
    
    /**
     * Publish a suggestion.
     */
    suspend fun publishSuggestion(suggestion: Suggestion) {
        _suggestions.emit(suggestion)
    }
    
    /**
     * Request context enrichment.
     */
    suspend fun requestContextEnrichment(context: EnrichmentContext) {
        emitBehaviorEvent(
            BehaviorEvent.ContextEnrichmentRequested(
                currentAppHash = context.currentAppHash,
                timeSlot = context.timeSlot,
                dayOfWeek = context.dayOfWeek,
                timestamp = Instant.now()
            )
        )
    }
    
    /**
     * Simple hash function for package names.
     * Uses hashCode() for simplicity - replace with HMAC-SHA256 in production.
     */
    private fun hashPackage(packageName: String): String {
        return "pkg_${packageName.hashCode().toString(16)}"
    }
    
    /**
     * Simple hash function for activity names.
     */
    private fun hashActivity(activityName: String): String {
        return "act_${activityName.hashCode().toString(16)}"
    }
}

/**
 * Behavior Engine internal events.
 */
sealed class BehaviorEvent {
    
    /**
     * App was launched.
     */
    data class AppLaunched(
        val packageHash: String,
        val timestamp: Instant,
        val isForeground: Boolean
    ) : BehaviorEvent()
    
    /**
     * App was closed.
     */
    data class AppClosed(
        val packageHash: String,
        val timestamp: Instant
    ) : BehaviorEvent()
    
    /**
     * App changed (screen changed to different app).
     */
    data class AppChanged(
        val packageHash: String,
        val activityHash: String,
        val timestamp: Instant
    ) : BehaviorEvent()
    
    /**
     * Voice command received.
     */
    data class VoiceCommand(
        val transcript: String,
        val language: String,
        val confidence: Float,
        val timestamp: Instant
    ) : BehaviorEvent()
    
    /**
     * Task execution completed.
     */
    data class TaskExecuted(
        val taskId: String,
        val goal: String,
        val result: String,
        val success: Boolean,
        val timestamp: Instant
    ) : BehaviorEvent()
    
    /**
     * Notification received.
     */
    data class NotificationReceived(
        val appHash: String,
        val timestamp: Instant
    ) : BehaviorEvent()
    
    /**
     * System state changed (battery, charging, etc).
     */
    data class SystemStateChanged(
        val batteryLevel: Int,
        val isCharging: Boolean,
        val timestamp: Instant
    ) : BehaviorEvent()
    
    /**
     * Prediction is ready.
     */
    data class PredictionReady(
        val prediction: PredictionResult,
        val timestamp: Instant
    ) : BehaviorEvent()
    
    /**
     * Context enrichment requested.
     */
    data class ContextEnrichmentRequested(
        val currentAppHash: String?,
        val timeSlot: AbstractedEvent.TimeSlot,
        val dayOfWeek: DayOfWeek,
        val timestamp: Instant
    ) : BehaviorEvent()
}

/**
 * Suggestion to show to user.
 */
data class Suggestion(
    val id: String,
    val type: SuggestionType,
    val title: String,
    val description: String,
    val confidence: Float,
    val actionLabel: String?,
    val timestamp: Instant
) {
    enum class SuggestionType {
        APP_LAUNCH,
        VOICE_COMMAND,
        AUTOMATION,
        CONTEXTUAL_CARD,
        NOTIFICATION
    }
}

/**
 * Context for enrichment requests.
 */
data class EnrichmentContext(
    val currentAppHash: String?,
    val timeSlot: AbstractedEvent.TimeSlot,
    val dayOfWeek: DayOfWeek
)
