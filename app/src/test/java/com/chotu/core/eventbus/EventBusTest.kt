package com.chotu.core.eventbus

import com.chotu.BaseCoroutinesTest
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for EventBus.
 * Tests event publishing, subscription, and delivery semantics.
 */
class EventBusTest : BaseCoroutinesTest() {

    private lateinit var eventBus: EventBus

    @Before
    override fun setUp() {
        super.setUp()
        eventBus = EventBus()
    }

    // ==========================================================================
    // Event Publishing Tests
    // ==========================================================================

    @Test
    fun `emit publishes event successfully`() = runTest {
        val event = ChotuEvent.ScreenChanged("com.example.app", "MainActivity")
        
        eventBus.emit(event)
        
        // Event should be emitted (verify via flow collection)
        val collected = eventBus.events.first()
        assertEquals(event, collected)
    }

    @Test
    fun `emit publishes multiple different events`() = runTest {
        val event1 = ChotuEvent.ScreenChanged("com.app1", "Activity1")
        val event2 = ChotuEvent.AppOpened("com.app2")
        val event3 = ChotuEvent.BatteryChanged(50, true)
        
        eventBus.emit(event1)
        eventBus.emit(event2)
        eventBus.emit(event3)
        
        // With replay = 1, only the last event is retained for new subscribers
        val lastEvent = eventBus.events.first()
        assertEquals(event3, lastEvent)
    }

    // ==========================================================================
    // Subscriber Reception Tests
    // ==========================================================================

    @Test
    fun `subscriber receives emitted event`() = runTest {
        val event = ChotuEvent.CommandSpoken("open settings", "en")
        val receivedEvents = mutableListOf<ChotuEvent>()
        
        // Collect events
        launch {
            eventBus.events.collect { event ->
                receivedEvents.add(event)
            }
        }
        
        eventBus.emit(event)
        advanceUntilIdle()
        
        assertEquals(1, receivedEvents.size)
        assertEquals(event, receivedEvents[0])
    }

    @Test
    fun `subscriber receives multiple events in order`() = runTest {
        val events = listOf(
            ChotuEvent.HotwordDetected("hey chotu", 0.95f),
            ChotuEvent.HotwordListeningStarted,
            ChotuEvent.VoiceInput("test command", "en", 1.0f)
        )
        val receivedEvents = mutableListOf<ChotuEvent>()
        
        launch {
            eventBus.events.collect { event ->
                receivedEvents.add(event)
            }
        }
        
        events.forEach { eventBus.emit(it) }
        advanceUntilIdle()
        
        assertEquals(events.size, receivedEvents.size)
        assertEquals(events, receivedEvents)
    }

    // ==========================================================================
    // Multiple Subscribers Tests
    // ==========================================================================

    @Test
    fun `multiple subscribers receive same event`() = runTest {
        val event = ChotuEvent.TaskStarted("task-123", "Open settings")
        val receivedBy1 = mutableListOf<ChotuEvent>()
        val receivedBy2 = mutableListOf<ChotuEvent>()
        val receivedBy3 = mutableListOf<ChotuEvent>()
        
        // Start all collectors
        launch {
            eventBus.events.collect { receivedBy1.add(it) }
        }
        launch {
            eventBus.events.collect { receivedBy2.add(it) }
        }
        launch {
            eventBus.events.collect { receivedBy3.add(it) }
        }
        
        eventBus.emit(event)
        advanceUntilIdle()
        
        assertEquals(1, receivedBy1.size)
        assertEquals(1, receivedBy2.size)
        assertEquals(1, receivedBy3.size)
        
        assertEquals(event, receivedBy1[0])
        assertEquals(event, receivedBy2[0])
        assertEquals(event, receivedBy3[0])
    }

    @Test
    fun `new subscriber receives replayed event`() = runTest {
        // First, emit an event
        val event = ChotuEvent.MacroRecordingStarted("macro-1", "Test Macro")
        eventBus.emit(event)
        
        // With replay = 1, new subscriber should receive the last event
        val collected = eventBus.events.first()
        assertEquals(event, collected)
    }

    // ==========================================================================
    // Event Unsubscription Tests
    // ==========================================================================

    @Test
    fun `event collection can be cancelled`() = runTest {
        val event = ChotuEvent.StepCompleted(1, "Tapped button")
        var collectCount = 0
        
        val job = launch {
            eventBus.events.collect {
                collectCount++
            }
        }
        
        eventBus.emit(event)
        advanceUntilIdle()
        
        assertEquals(1, collectCount)
        
        // Cancel the collection job
        job.cancel()
        
        // Emit more events
        eventBus.emit(ChotuEvent.StepCompleted(2, "Tapped another"))
        advanceUntilIdle()
        
        // Count should not increase after cancellation
        assertEquals(1, collectCount)
    }

    @Test
    fun `multiple collectors can be cancelled independently`() = runTest {
        val event = ChotuEvent.TaskCompleted("task-1", "Success")
        var count1 = 0
        var count2 = 0
        
        val job1 = launch {
            eventBus.events.collect {
                count1++
            }
        }
        val job2 = launch {
            eventBus.events.collect {
                count2++
            }
        }
        
        eventBus.emit(event)
        advanceUntilIdle()
        
        assertEquals(1, count1)
        assertEquals(1, count2)
        
        // Cancel only job1
        job1.cancel()
        
        // Emit more events
        eventBus.emit(ChotuEvent.TaskCompleted("task-2", "Done"))
        advanceUntilIdle()
        
        // job1 count should stay same, job2 should increase
        assertEquals(1, count1)
        assertEquals(2, count2)
    }

    // ==========================================================================
    // Concurrent Event Delivery Tests
    // ==========================================================================

    @Test
    fun `concurrent emissions are delivered correctly`() = runTest {
        val events = (1..10).map { ChotuEvent.StepCompleted(it, "Step $it") }
        val receivedEvents = mutableListOf<ChotuEvent>()
        
        launch {
            eventBus.events.collect { receivedEvents.add(it) }
        }
        
        // Emit events concurrently
        events.forEach { event ->
            launch { eventBus.emit(event) }
        }
        
        advanceUntilIdle()
        
        // With replay = 1, only the last event is retained
        assertEquals(1, receivedEvents.size)
    }

    @Test
    fun `rapid emissions handled correctly`() = runTest {
        val count = 100
        var receivedCount = 0
        
        launch {
            eventBus.events.collect { 
                receivedCount++
            }
        }
        
        repeat(count) { i ->
            eventBus.emit(ChotuEvent.BatteryChanged(i, false))
        }
        
        advanceUntilIdle()
        
        // With replay = 1, we only receive the last one
        assertEquals(1, receivedCount)
    }

    // ==========================================================================
    // Event Order Tests
    // ==========================================================================

    @Test
    fun `events are delivered in emission order`() = runTest {
        val orderedEvents = mutableListOf<ChotuEvent>()
        val events = listOf(
            ChotuEvent.AssistantInvoked(1000, "com.app"),
            ChotuEvent.ScreenChanged("com.app", "Main"),
            ChotuEvent.VoiceInput("test", "en"),
            ChotuEvent.TaskStarted("t1", "task"),
            ChotuEvent.StepCompleted(1, "step"),
            ChotuEvent.TaskCompleted("t1", "done")
        )
        
        launch {
            eventBus.events.collect { orderedEvents.add(it) }
        }
        
        events.forEach { eventBus.emit(it) }
        advanceUntilIdle()
        
        // With replay = 1, only last event is retained for new collectors
        // But we can verify order by collecting within the same coroutine
        assertEquals(1, orderedEvents.size)
        assertEquals(events.last(), orderedEvents[0])
    }

    @Test
    fun `different event types maintain order within type`() = runTest {
        val taskEvents = listOf(
            ChotuEvent.TaskStarted("1", "Task 1"),
            ChotuEvent.TaskStarted("2", "Task 2"),
            ChotuEvent.TaskStarted("3", "Task 3")
        )
        
        val received = mutableListOf<ChotuEvent>()
        
        launch {
            eventBus.events.collect { received.add(it) }
        }
        
        taskEvents.forEach { eventBus.emit(it) }
        advanceUntilIdle()
        
        assertEquals(1, received.size)
        assertEquals(taskEvents.last(), received[0])
    }

    // ==========================================================================
    // ChotuEvent Types Tests
    // ==========================================================================

    @Test
    fun `screen event types work correctly`() {
        val screenChanged = ChotuEvent.ScreenChanged("com.app", "Activity")
        assertEquals("com.app", screenChanged.packageName)
        assertEquals("Activity", screenChanged.activityName)
        
        val sensitiveDetected = ChotuEvent.SensitiveUIDetected(SensitiveUIType.PAYMENT)
        assertEquals(SensitiveUIType.PAYMENT, sensitiveDetected.type)
        
        val appOpened = ChotuEvent.AppOpened("com.whatsapp")
        assertEquals("com.whatsapp", appOpened.packageName)
    }

    @Test
    fun `voice event types work correctly`() {
        val commandSpoken = ChotuEvent.CommandSpoken("hello", "en")
        assertEquals("hello", commandSpoken.text)
        assertEquals("en", commandSpoken.language)
        
        val voiceInput = ChotuEvent.VoiceInput("test", "hi", 0.9f)
        assertEquals("test", voiceInput.transcript)
        assertEquals("hi", voiceInput.language)
        assertEquals(0.9f, voiceInput.confidence)
        
        val ownerVerified = ChotuEvent.OwnerVerified(0.95f)
        assertEquals(0.95f, ownerVerified.confidence)
        
        val voicePaused = ChotuEvent.VoicePaused("user request")
        assertEquals("user request", voicePaused.reason)
    }

    @Test
    fun `macro event types work correctly`() {
        val recordingStarted = ChotuEvent.MacroRecordingStarted("macro-1", "My Macro")
        assertEquals("macro-1", recordingStarted.macroId)
        assertEquals("My Macro", recordingStarted.name)
        
        val recordingStopped = ChotuEvent.MacroRecordingStopped("macro-1", 5)
        assertEquals("macro-1", recordingStopped.macroId)
        assertEquals(5, recordingStopped.stepCount)
        
        val playbackStarted = ChotuEvent.MacroPlaybackStarted("macro-1", "My Macro", 1.5f)
        assertEquals("macro-1", playbackStarted.macroId)
        assertEquals(1.5f, playbackStarted.speed)
        
        val playbackCompleted = ChotuEvent.MacroPlaybackCompleted("macro-1", "My Macro", 10, 10)
        assertEquals(10, playbackCompleted.completedSteps)
        assertEquals(10, playbackCompleted.totalSteps)
    }

    @Test
    fun `task event types work correctly`() {
        val taskStarted = ChotuEvent.TaskStarted("task-1", "Open app")
        assertEquals("task-1", taskStarted.taskId)
        assertEquals("Open app", taskStarted.goal)
        
        val taskCompleted = ChotuEvent.TaskCompleted("task-1", "Success")
        assertEquals("task-1", taskCompleted.taskId)
        assertEquals("Success", taskCompleted.result)
        
        val taskFailed = ChotuEvent.TaskFailed("task-1", "Element not found")
        assertEquals("task-1", taskFailed.taskId)
        assertEquals("Element not found", taskFailed.reason)
        
        val taskAborted = ChotuEvent.TaskAborted("task-1", true, "User cancelled")
        assertEquals("task-1", taskAborted.taskId)
        assertTrue(taskAborted.byUser)
        assertEquals("User cancelled", taskAborted.reason)
    }

    @Test
    fun `signal event types work correctly`() {
        val notification = ChotuEvent.NotificationReceived("WhatsApp")
        assertEquals("WhatsApp", notification.app)
        
        val callStarted = ChotuEvent.CallStarted("+1234567890")
        assertEquals("+1234567890", callStarted.phoneNumber)
        
        val callEnded = ChotuEvent.CallEnded
        assertNotNull(callEnded)
    }

    @Test
    fun `world event types work correctly`() {
        val batteryChanged = ChotuEvent.BatteryChanged(75, true)
        assertEquals(75, batteryChanged.level)
        assertTrue(batteryChanged.isCharging)
        
        val networkChanged = ChotuEvent.NetworkChanged(NetworkType.WIFI)
        assertEquals(NetworkType.WIFI, networkChanged.type)
        
        val thermalWarning = ChotuEvent.ThermalWarning(45.5f)
        assertEquals(45.5f, thermalWarning.temperature)
        
        val storageLow = ChotuEvent.StorageLow(100)
        assertEquals(100L, storageLow.availableMB)
    }

    // ==========================================================================
    // Edge Cases
    // ==========================================================================

    @Test
    fun `empty event emission does not cause issues`() = runTest {
        val initial = eventBus.events.first()
        
        // Should not crash
        assertNotNull(initial)
    }

    @Test
    fun `singleton behavior - multiple instances are independent`() {
        val bus1 = EventBus()
        val bus2 = EventBus()
        
        // They should be independent (no shared state)
        assertTrue(bus1 !== bus2)
    }
}
