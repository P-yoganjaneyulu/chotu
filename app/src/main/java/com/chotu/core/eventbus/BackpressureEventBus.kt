package com.chotu.core.eventbus

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * Backpressure EventBus using SharedFlow.
 * Provides configurable backpressure handling for different event types.
 *
 * Memory Leak Fix: Previously emitWithCallback created unbounded CoroutineScope
 * that never got cancelled. Now uses shared EventBusScope with limited parallelism.
 *
 * Configuration per research §3:
 * - Voice commands: DROP_OLDEST, replay=0, buffer=10
 * - State updates: DROP_LATEST, replay=1, buffer=5
 * - Critical events: SUSPEND, replay=0, buffer=100
 *
 * @param scope Injected CoroutineScope with bounded parallelism (prevents memory leak)
 * @param name Identifier for this event bus
 * @param replay Number of events to replay to new subscribers
 * @param extraBufferCapacity Additional buffer capacity beyond replay
 * @param overflowStrategy Strategy for handling overflow
 */
class BackpressureEventBus<T> @Inject constructor(
    @JvmField val scope: CoroutineScope,
    val name: String,
    val replay: Int = 0,
    val extraBufferCapacity: Int = 64,
    val overflowStrategy: BufferOverflow = BufferOverflow.DROP_OLDEST
) {
    // Secondary constructor for backward compatibility and EventBuses object
    // Uses a shared static scope with limited parallelism to prevent leaks
    constructor(
        name: String,
        replay: Int = 0,
        extraBufferCapacity: Int = 64,
        overflowStrategy: BufferOverflow = BufferOverflow.DROP_OLDEST
    ) : this(
        scope = BackpressureEventBus.defaultScope,
        name = name,
        replay = replay,
        extraBufferCapacity = extraBufferCapacity,
        overflowStrategy = overflowStrategy
    )
    
    companion object {
        // Shared default scope with limited parallelism for backward compatibility
        // Prefer DI injection for production code
        private val defaultScope = CoroutineScope(
            SupervisorJob() + Dispatchers.Default.limitedParallelism(4)
        )
    }
    
    private val _events = MutableSharedFlow<T>(
        replay = replay,
        extraBufferCapacity = extraBufferCapacity,
        onBufferOverflow = overflowStrategy
    )

    val events: SharedFlow<T> = _events.asSharedFlow()

    private val emittedCount = AtomicLong(0)
    private val droppedCount = AtomicLong(0)
    private val overflowCount = AtomicLong(0)
    private val lastEmitTime = AtomicLong(0)

    /**
     * Emit event with suspend (backpressure-aware)
     * @return EmitResult indicating success or failure
     */
    suspend fun emit(event: T): EmitResult {
        return try {
            _events.emit(event)
            emittedCount.incrementAndGet()
            lastEmitTime.set(System.currentTimeMillis())
            EmitResult.Emitted
        } catch (e: Throwable) {
            // Check if it's a buffer overflow
            if (e.message?.contains("overflow", ignoreCase = true) == true) {
                overflowCount.incrementAndGet()
                droppedCount.incrementAndGet()
                EmitResult.Dropped
            } else {
                EmitResult.Failed(e.message)
            }
        }
    }

    /**
     * Try to emit without suspending.
     * Returns immediately with success/failure status.
     */
    fun tryEmit(event: T): Boolean {
        val result = _events.tryEmit(event)
        if (result) {
            emittedCount.incrementAndGet()
            lastEmitTime.set(System.currentTimeMillis())
        } else {
            overflowCount.incrementAndGet()
            droppedCount.incrementAndGet()
        }
        return result
    }

    /**
     * Emit with callback for result.
     * 
     * Memory Leak Fix: Uses injected EventBusScope instead of creating
     * unbounded CoroutineScope(Dispatchers.Default).launch on every call.
     * The injected scope has limited parallelism (4) and proper lifecycle management.
     * 
     * @return Job that can be used to track/cancel the emit operation
     */
    fun emitWithCallback(event: T, onComplete: (EmitResult) -> Unit): Job {
        return scope.launch {
            try {
                val result = emit(event)
                onComplete(result)
            } catch (e: CancellationException) {
                onComplete(EmitResult.Cancelled)
            } catch (e: Exception) {
                onComplete(EmitResult.Failed(e.message))
            }
        }
    }

    /**
     * Get current metrics for monitoring
     */
    fun getMetrics(): EventBusMetrics = EventBusMetrics(
        name = name,
        emitted = emittedCount.get(),
        dropped = droppedCount.get(),
        overflows = overflowCount.get(),
        replay = replay,
        bufferCapacity = extraBufferCapacity,
        dropRate = if (emittedCount.get() > 0)
            droppedCount.get().toFloat() / emittedCount.get()
        else 0f,
        lastEmitTime = lastEmitTime.get(),
        overflowStrategy = overflowStrategy.name
    )

    /**
     * Reset metrics counters
     */
    fun resetMetrics() {
        emittedCount.set(0)
        droppedCount.set(0)
        overflowCount.set(0)
    }

    /**
     * Get subscriber count
     */
    val subscriberCount: Int
        get() = _events.subscriptionCount.value
}

/**
 * Result of emit operation
 */
sealed class EmitResult {
    /** Event was successfully emitted */
    data object Emitted : EmitResult()
    
    /** Event was dropped due to backpressure */
    data object Dropped : EmitResult()
    
    /** Emit was cancelled (scope cancelled or job cancelled) */
    data object Cancelled : EmitResult()
    
    /** Emit failed due to error */
    data class Failed(val errorMessage: String? = null) : EmitResult()
}

/**
 * Event bus metrics for monitoring
 */
data class EventBusMetrics(
    val name: String,
    val emitted: Long,
    val dropped: Long,
    val overflows: Long,
    val replay: Int,
    val bufferCapacity: Int,
    val dropRate: Float,
    val lastEmitTime: Long,
    val overflowStrategy: String
) {
    val isHealthy: Boolean
        get() = dropRate < 0.1f

    val eventsPerSecond: Float
        get() {
            if (lastEmitTime == 0L) return 0f
            val elapsed = (System.currentTimeMillis() - lastEmitTime) / 1000f
            return if (elapsed > 0) emitted / elapsed else 0f
        }
}

// ============================================================================
// PRE-CONFIGURED EVENT BUSES
// ============================================================================

/**
 * Pre-configured event buses for Chotu system.
 * Provides type-safe access to shared event streams.
 */
object EventBuses {
    private val registeredBuses = mutableMapOf<String, BackpressureEventBus<*>>()

    /**
     * Voice commands - drop oldest, keep latest.
     * Commands come in bursts; we want to process the most recent.
     */
    val voiceCommands = createBus<VoiceCommand>(
        name = "voice_commands",
        replay = 0,
        extraBufferCapacity = 10,
        overflowStrategy = BufferOverflow.DROP_OLDEST
    )

    /**
     * State updates - replay latest for new subscribers.
     * New listeners should get current state immediately.
     */
    val stateUpdates = createBus<StateUpdate>(
        name = "state_updates",
        replay = 1,
        extraBufferCapacity = 5,
        overflowStrategy = BufferOverflow.DROP_LATEST
    )

    /**
     * Screen events - moderate buffering.
     * Captures screen state changes.
     */
    val screenEvents = createBus<ScreenEvent>(
        name = "screen_events",
        replay = 0,
        extraBufferCapacity = 50,
        overflowStrategy = BufferOverflow.DROP_OLDEST
    )

    /**
     * Behavior predictions - replay multiple for consistency.
     * Predictions are batched; keep last few for analysis.
     */
    val predictions = createBus<Prediction>(
        name = "predictions",
        replay = 3,
        extraBufferCapacity = 10,
        overflowStrategy = BufferOverflow.DROP_OLDEST
    )

    /**
     * Critical events - no dropping allowed.
     * These are important system events that must not be lost.
     */
    val criticalEvents = createBus<CriticalEvent>(
        name = "critical_events",
        replay = 0,
        extraBufferCapacity = 100,
        overflowStrategy = BufferOverflow.SUSPEND
    )

    /**
     * Intent events - for intent routing
     */
    val intentEvents = createBus<IntentEvent>(
        name = "intent_events",
        replay = 2,
        extraBufferCapacity = 20,
        overflowStrategy = BufferOverflow.DROP_OLDEST
    )

    /**
     * Execution events - for action tracking
     */
    val executionEvents = createBus<ExecutionEvent>(
        name = "execution_events",
        replay = 1,
        extraBufferCapacity = 30,
        overflowStrategy = BufferOverflow.DROP_LATEST
    )

    /**
     * Performance metrics events
     */
    val performanceMetrics = createBus<PerformanceMetric>(
        name = "performance_metrics",
        replay = 0,
        extraBufferCapacity = 1000,
        overflowStrategy = BufferOverflow.DROP_OLDEST
    )

    @Suppress("UNCHECKED_CAST")
    private fun <T> createBus(
        name: String,
        replay: Int,
        extraBufferCapacity: Int,
        overflowStrategy: BufferOverflow
    ): BackpressureEventBus<T> {
        val key = name
        return (registeredBuses.getOrPut(key) {
            BackpressureEventBus<T>(name, replay, extraBufferCapacity, overflowStrategy)
        } as BackpressureEventBus<T>)
    }

    /**
     * Get metrics for all registered buses
     */
    fun getAllMetrics(): List<EventBusMetrics> {
        return registeredBuses.values.map { it.getMetrics() }
    }

    /**
     * Get metrics for specific bus
     */
    fun getMetrics(name: String): EventBusMetrics? {
        return registeredBuses[name]?.getMetrics()
    }

    /**
     * Reset all bus metrics
     */
    fun resetAllMetrics() {
        registeredBuses.values.forEach { it.resetMetrics() }
    }
}

// ============================================================================
// EVENT TYPE DEFINITIONS
// ============================================================================

/**
 * Voice command event
 */
sealed class VoiceCommand {
    data class Captured(
        val audioData: ByteArray,
        val timestamp: Long,
        val confidence: Float
    ) : VoiceCommand()

    data class Recognized(
        val transcript: String,
        val language: String,
        val confidence: Float
    ) : VoiceCommand()

    data class Processed(
        val transcript: String,
        val intent: String,
        val parameters: Map<String, Any>
    ) : VoiceCommand()
}

/**
 * State update event
 */
sealed class StateUpdate {
    data class AppState(
        val state: AppStateType,
        val previousState: AppStateType?
    ) : StateUpdate()

    data class ConnectionState(
        val connected: Boolean,
        val networkType: String?
    ) : StateUpdate()

    data class UserPresence(
        val present: Boolean,
        val lastActivity: Long
    ) : StateUpdate()

    enum class AppStateType {
        INITIALIZING,
        READY,
        LISTENING,
        PROCESSING,
        EXECUTING,
        SLEEPING,
        ERROR
    }
}

/**
 * Screen event
 */
sealed class ScreenEvent {
    data class ScreenChanged(
        val packageName: String,
        val activityName: String,
        val timestamp: Long
    ) : ScreenEvent()

    data class ElementAppeared(
        val elementId: String,
        val elementType: String,
        val bounds: android.graphics.Rect
    ) : ScreenEvent()

    data class ElementDisappeared(
        val elementId: String
    ) : ScreenEvent()
}

/**
 * Prediction event
 */
sealed class Prediction {
    data class NextAction(
        val action: String,
        val confidence: Float,
        val reasoning: String
    ) : Prediction()

    data class UserIntent(
        val intent: String,
        val confidence: Float,
        val entities: Map<String, String>
    ) : Prediction()
}

/**
 * Critical system event
 */
sealed class CriticalEvent {
    data class PermissionLost(
        val permission: String,
        val impact: String
    ) : CriticalEvent()

    data class ServiceError(
        val service: String,
        val error: String,
        val recoverable: Boolean
    ) : CriticalEvent()

    data class SecurityEvent(
        val eventType: String,
        val details: Map<String, String>
    ) : CriticalEvent()
}

/**
 * Intent event for routing
 */
sealed class IntentEvent {
    data class IntentRecognized(
        val intent: String,
        val confidence: Float,
        val source: IntentSource
    ) : IntentEvent()

    data class IntentRouted(
        val intent: String,
        val handler: String,
        val routingTimeMs: Long
    ) : IntentEvent()

    enum class IntentSource {
        FAST_PATH,
        LOCAL_MODEL,
        VLM_ANALYSIS
    }
}

/**
 * Execution event for tracking
 */
sealed class ExecutionEvent {
    data class ExecutionStarted(
        val action: String,
        val parameters: Map<String, Any>
    ) : ExecutionEvent()

    data class ExecutionCompleted(
        val action: String,
        val success: Boolean,
        val durationMs: Long
    ) : ExecutionEvent()

    data class ExecutionFailed(
        val action: String,
        val error: String,
        val errorCode: String
    ) : ExecutionEvent()
}

/**
 * Performance metric event
 */
sealed class PerformanceMetric {
    data class Latency(
        val operation: String,
        val latencyMs: Long,
        val timestamp: Long
    ) : PerformanceMetric()

    data class MemoryUsage(
        val usedBytes: Long,
        val maxBytes: Long,
        val component: String
    ) : PerformanceMetric()

    data class NetworkMetric(
        val bytesSent: Long,
        val bytesReceived: Long,
        val latencyMs: Long
    ) : PerformanceMetric()
}
