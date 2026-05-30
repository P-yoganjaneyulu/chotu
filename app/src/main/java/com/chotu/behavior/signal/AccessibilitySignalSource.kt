package com.chotu.behavior.signal

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.service.EventAbstractionService
import com.chotu.behavior.service.SignalFilter
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Signal Source — Subscribes to Chotu EventBus and feeds Behavior Engine pipeline.
 * 
 * Responsibilities:
 * - Subscribe to Chotu EventBus (AppOpened, AppClosed, CommandSpoken, TaskCompleted, NotificationReceived)
 * - Convert ChotuEvent to Behavior Engine Event
 * - Pass through SignalFilter → EventAbstractionService
 * - Buffer AbstractedEvents in-memory for SyncWorker
 * 
 * Privacy: Raw events exist only in memory, never persisted.
 * Only abstracted (hashed/encrypted) events are buffered.
 */
@Singleton
class AccessibilitySignalSource @Inject constructor(
    private val eventBus: EventBus,
    private val signalFilter: SignalFilter,
    private val abstractionService: EventAbstractionService
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    
    // In-memory buffer for abstracted events
    private val _bufferedEvents = MutableStateFlow<List<AbstractedEvent>>(emptyList())
    val bufferedEvents: StateFlow<List<AbstractedEvent>> = _bufferedEvents.asStateFlow()
    
    // Buffer configuration
    private val eventBuffer = mutableListOf<AbstractedEvent>()
    @Volatile private var isListening = false
    
    companion object {
        private const val MAX_BUFFER_SIZE = 1000
        private const val BUFFER_FLUSH_THRESHOLD = 100
    }
    
    /**
     * Start listening to Chotu EventBus.
     */
    fun startListening() {
        if (isListening) return
        
        isListening = true
        scope.launch {
            eventBus.events.collect { event ->
                processChotuEvent(event)
            }
        }
    }
    
    /**
     * Stop listening to Chotu EventBus.
     */
    fun stopListening() {
        isListening = false
    }
    
    /**
     * Process incoming ChotuEvent through the Behavior Engine pipeline.
     * 
     * Pipeline:
     * ChotuEvent → Behavior Event → SignalFilter → EventAbstractionService → Buffered AbstractedEvent
     */
    private suspend fun processChotuEvent(event: ChotuEvent) {
        val behaviorEvent = convertToBehaviorEvent(event) ?: return
        
        // Step 1: Filter noise
        val filtered = signalFilter.filter(behaviorEvent)
        if (!filtered.isPassing) return
        
        // Step 2: Abstract (hash/encrypt identifiers)
        val abstracted = abstractionService.abstract(behaviorEvent)
        
        // Step 3: Buffer for SyncWorker
        addToBuffer(abstracted)
    }
    
    /**
     * Convert ChotuEvent to Behavior Engine Event.
     */
    private fun convertToBehaviorEvent(event: ChotuEvent): Event? {
        val now = Instant.now()
        // FIX: Use LocalDateTime instead of LocalTime to get dayOfWeek
        // LocalTime doesn't have day information, causing DateTimeException
        val localNow = LocalDateTime.now()
        val dayOfWeek = localNow.dayOfWeek
        
        return when (event) {
            is ChotuEvent.AppOpened -> {
                Event(
                    id = UUID.randomUUID().toString(),
                    eventType = Event.EventType.APP_LAUNCH,
                    timestamp = now,
                    sourcePackage = event.packageName,
                    sourcePackageHash = null,
                    sourceName = null,
                    sourceNameHash = null,
                    locationType = Event.LocationType.UNKNOWN,
                    screenState = Event.ScreenState.ON,
                    dayOfWeek = dayOfWeek,
                    hourOfDay = localNow.hour,
                    minuteOfHour = localNow.minute,
                    previousAppPackageHash = null,
                    voiceTranscript = null,
                    confidence = 1.0f
                )
            }
            
            is ChotuEvent.AppClosed -> {
                Event(
                    id = UUID.randomUUID().toString(),
                    eventType = Event.EventType.APP_CLOSE,
                    timestamp = now,
                    sourcePackage = event.packageName,
                    sourcePackageHash = null,
                    sourceName = null,
                    sourceNameHash = null,
                    locationType = Event.LocationType.UNKNOWN,
                    screenState = Event.ScreenState.ON,
                    dayOfWeek = dayOfWeek,
                    hourOfDay = localNow.hour,
                    minuteOfHour = localNow.minute,
                    previousAppPackageHash = null,
                    voiceTranscript = null,
                    confidence = 1.0f
                )
            }
            
            is ChotuEvent.CommandSpoken -> {
                Event(
                    id = UUID.randomUUID().toString(),
                    eventType = Event.EventType.VOICE_COMMAND,
                    timestamp = now,
                    sourcePackage = "com.chotu", // Chotu is the source
                    sourcePackageHash = null,
                    sourceName = "Chotu Voice",
                    sourceNameHash = null,
                    locationType = Event.LocationType.UNKNOWN,
                    screenState = Event.ScreenState.ON,
                    dayOfWeek = dayOfWeek,
                    hourOfDay = localNow.hour,
                    minuteOfHour = localNow.minute,
                    previousAppPackageHash = null,
                    voiceTranscript = event.text, // Voice transcript kept only in memory
                    confidence = 1.0f
                )
            }
            
            is ChotuEvent.TaskCompleted -> {
                Event(
                    id = UUID.randomUUID().toString(),
                    eventType = Event.EventType.APP_LAUNCH, // Treat task completion as an event
                    timestamp = now,
                    sourcePackage = "com.chotu",
                    sourcePackageHash = null,
                    sourceName = "Chotu Task",
                    sourceNameHash = null,
                    locationType = Event.LocationType.UNKNOWN,
                    screenState = Event.ScreenState.ON,
                    dayOfWeek = dayOfWeek,
                    hourOfDay = localNow.hour,
                    minuteOfHour = localNow.minute,
                    previousAppPackageHash = null,
                    voiceTranscript = null,
                    confidence = 1.0f,
                    metadata = mapOf(
                        "task_id" to event.taskId,
                        "result" to event.result
                    )
                )
            }
            
            is ChotuEvent.NotificationReceived -> {
                Event(
                    id = UUID.randomUUID().toString(),
                    eventType = Event.EventType.NOTIFICATION_RECEIVED,
                    timestamp = now,
                    sourcePackage = event.app,
                    sourcePackageHash = null,
                    sourceName = null,
                    sourceNameHash = null,
                    locationType = Event.LocationType.UNKNOWN,
                    screenState = Event.ScreenState.ON,
                    dayOfWeek = dayOfWeek,
                    hourOfDay = localNow.hour,
                    minuteOfHour = localNow.minute,
                    previousAppPackageHash = null,
                    voiceTranscript = null,
                    confidence = 0.8f // Lower confidence for notifications
                )
            }
            
            // Other event types not handled by this source
            else -> null
        }
    }
    
    /**
     * Add abstracted event to buffer.
     * Buffer is thread-safe via synchronized access.
     */
    private fun addToBuffer(event: AbstractedEvent) {
        synchronized(eventBuffer) {
            eventBuffer.add(event)
            
            // Trim buffer if over max size
            if (eventBuffer.size > MAX_BUFFER_SIZE) {
                val overflow = eventBuffer.size - MAX_BUFFER_SIZE
                repeat(overflow) { eventBuffer.removeAt(0) }
            }
        }
        
        // Update StateFlow
        _bufferedEvents.value = eventBuffer.toList()
    }
    
    /**
     * Flush buffer and return all buffered events.
     * Called by SyncWorker when it processes events.
     * 
     * @return List of all buffered AbstractedEvents
     */
    fun flushBuffer(): List<AbstractedEvent> {
        val flushed: List<AbstractedEvent>
        synchronized(eventBuffer) {
            flushed = eventBuffer.toList()
            eventBuffer.clear()
        }
        
        // Update StateFlow
        _bufferedEvents.value = emptyList()
        
        return flushed
    }
    
    /**
     * Get current buffer size without flushing.
     */
    fun getBufferSize(): Int {
        synchronized(eventBuffer) {
            return eventBuffer.size
        }
    }
    
    /**
     * Check if listening is active.
     */
    fun isActive(): Boolean = isListening
}
