package com.chotu.behavior

import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.domain.model.FilteredSignal
import com.chotu.behavior.service.SignalFilter
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant

/**
 * Unit tests for SignalFilter.
 * Tests noise filtering rules for raw events including deduplication,
 * confidence thresholds, system event handling, and batch processing.
 */
class SignalFilterTest {

    private lateinit var signalFilter: SignalFilter

    @Before
    fun setUp() {
        signalFilter = SignalFilter()
    }

    // ==========================================================================
    // User-Initiated Events Tests
    // ==========================================================================

    @Test
    fun `APP_LAUNCH events always pass the filter`() {
        val appLaunchEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        val result = signalFilter.filter(appLaunchEvent)

        assertTrue("APP_LAUNCH should always pass", result.isPassing)
        assertNull("No filter reason for user-initiated", result.filterReason)
    }

    @Test
    fun `VOICE_COMMAND events always pass the filter`() {
        val voiceCommandEvent = createEvent(
            packageName = "com.chotu.voice",
            eventType = Event.EventType.VOICE_COMMAND,
            confidence = 0.5f
        )

        val result = signalFilter.filter(voiceCommandEvent)

        assertTrue("VOICE_COMMAND should always pass", result.isPassing)
    }

    @Test
    fun `CALL_MADE events always pass the filter`() {
        val callMadeEvent = createEvent(
            packageName = "com.android.dialer",
            eventType = Event.EventType.CALL_MADE,
            confidence = 0.5f
        )

        val result = signalFilter.filter(callMadeEvent)

        assertTrue("CALL_MADE should always pass", result.isPassing)
    }

    @Test
    fun `MESSAGE_SENT events always pass the filter`() {
        val messageSentEvent = createEvent(
            packageName = "com.whatsapp",
            eventType = Event.EventType.MESSAGE_SENT,
            confidence = 0.5f
        )

        val result = signalFilter.filter(messageSentEvent)

        assertTrue("MESSAGE_SENT should always pass", result.isPassing)
    }

    @Test
    fun `non-user-initiated system events can be filtered`() {
        val systemEvent = createEvent(
            packageName = "com.android.systemui",
            eventType = Event.EventType.SCREEN_OFF,
            confidence = 0.5f
        )

        val result = signalFilter.filter(systemEvent)

        assertFalse("System events without user initiation should be filtered", result.isPassing)
    }

    // ==========================================================================
    // Duplicate Detection Tests (2000ms Window)
    // ==========================================================================

    @Test
    fun `events within 2000ms window are deduplicated`() {
        val firstEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        signalFilter.filter(firstEvent)

        val duplicateEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        val result = signalFilter.filter(duplicateEvent)

        assertFalse("Duplicate within window should be filtered", result.isPassing)
        assertEquals("DUPLICATE_WITHIN_WINDOW", result.filterReason?.name)
    }

    @Test
    fun `events outside 2000ms window pass through`() {
        val firstEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f,
            timestamp = Instant.now().minusSeconds(3)
        )

        signalFilter.filter(firstEvent)

        val outsideWindowEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        val result = signalFilter.filter(outsideWindowEvent)

        assertTrue("Event after window should pass", result.isPassing)
    }

    @Test
    fun `different event types are not deduplicated`() {
        val firstEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        signalFilter.filter(firstEvent)

        val differentTypeEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_CLOSE,
            confidence = 0.5f
        )

        val result = signalFilter.filter(differentTypeEvent)

        assertTrue("Different event types should not be deduplicated", result.isPassing)
    }

    @Test
    fun `different packages are not deduplicated`() {
        val firstEvent = createEvent(
            packageName = "com.example.app1",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        signalFilter.filter(firstEvent)

        val differentPackageEvent = createEvent(
            packageName = "com.example.app2",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        val result = signalFilter.filter(differentPackageEvent)

        assertTrue("Different packages should not be deduplicated", result.isPassing)
    }

    // ==========================================================================
    // Low Confidence Drop Tests
    // ==========================================================================

    @Test
    fun `events with confidence below 0_3 are dropped`() {
        val lowConfidenceEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.29f
        )

        val result = signalFilter.filter(lowConfidenceEvent)

        assertFalse("Low confidence events should be filtered", result.isPassing)
        assertEquals("LOW_CONFIDENCE", result.filterReason?.name)
    }

    @Test
    fun `events with confidence exactly 0_3 pass`() {
        val boundaryEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.3f
        )

        val result = signalFilter.filter(boundaryEvent)

        assertTrue("Events at threshold should pass", result.isPassing)
    }

    @Test
    fun `events with high confidence pass`() {
        val highConfidenceEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.9f
        )

        val result = signalFilter.filter(highConfidenceEvent)

        assertTrue("High confidence events should pass", result.isPassing)
    }

    @Test
    fun `confidence filter checked before other rules`() {
        val lowConfidenceUserEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.VOICE_COMMAND,
            confidence = 0.1f
        )

        val result = signalFilter.filter(lowConfidenceUserEvent)

        assertFalse("Should be filtered by confidence", result.isPassing)
        assertEquals("LOW_CONFIDENCE", result.filterReason?.name)
    }

    // ==========================================================================
    // System Events Gap Check Tests (3s Threshold)
    // ==========================================================================

    @Test
    fun `system events under 3s gap are dropped`() {
        val systemEvent = createEvent(
            packageName = "com.android.systemui",
            eventType = Event.EventType.SCREEN_ON,
            confidence = 0.5f
        )

        val result = signalFilter.filter(systemEvent)

        assertFalse("System events under 3s gap should be filtered", result.isPassing)
        assertEquals("SYSTEM_APP_FILTERED", result.filterReason?.name)
    }

    @Test
    fun `system events over 3s gap pass through`() {
        val firstEvent = createEvent(
            packageName = "com.android.systemui",
            eventType = Event.EventType.SCREEN_ON,
            confidence = 0.5f,
            timestamp = Instant.now().minusSeconds(5)
        )

        signalFilter.filter(firstEvent)

        val secondEvent = createEvent(
            packageName = "com.android.systemui",
            eventType = Event.EventType.SCREEN_ON,
            confidence = 0.5f,
            timestamp = Instant.now()
        )

        val result = signalFilter.filter(secondEvent)

        assertTrue("System events with 3s+ gap should pass", result.isPassing)
        assertNull(result.filterReason)
    }

    @Test
    fun `non-system app events bypass gap check`() {
        val appEvent = createEvent(
            packageName = "com.example.myapp",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        val result = signalFilter.filter(appEvent)

        assertTrue("User-initiated events bypass gap check", result.isPassing)
    }

    // ==========================================================================
    // Chotu-Involved Events Tests
    // ==========================================================================

    @Test
    fun `events from Chotu package always pass`() {
        val chotuEvent = createEvent(
            packageName = "com.chotu.behavior",
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        val result = signalFilter.filter(chotuEvent)

        assertTrue("Chotu package events should pass", result.isPassing)
    }

    @Test
    fun `events from Chotu subpackage always pass`() {
        val chotuSubpackageEvent = createEvent(
            packageName = "com.chotu.voice.assistant",
            eventType = Event.EventType.VOICE_COMMAND,
            confidence = 0.5f
        )

        val result = signalFilter.filter(chotuSubpackageEvent)

        assertTrue("Chotu subpackage events should pass", result.isPassing)
    }

    @Test
    fun `events with null package bypass Chotu check`() {
        val nullPackageEvent = createEvent(
            packageName = null,
            eventType = Event.EventType.APP_LAUNCH,
            confidence = 0.5f
        )

        val result = signalFilter.filter(nullPackageEvent)

        assertTrue("Null package events bypass Chotu check", result.isPassing)
    }

    // ==========================================================================
    // Batch Filtering Tests
    // ==========================================================================

    @Test
    fun `filterBatch returns filtered signals for all events`() {
        val events = listOf(
            createEvent(packageName = "com.example.app1", eventType = Event.EventType.APP_LAUNCH, confidence = 0.5f),
            createEvent(packageName = "com.android.systemui", eventType = Event.EventType.SCREEN_ON, confidence = 0.5f),
            createEvent(packageName = "com.example.app2", eventType = Event.EventType.APP_LAUNCH, confidence = 0.2f)
        )

        val results = signalFilter.filterBatch(events)

        assertEquals("Should return result for each event", 3, results.size)
        assertTrue("User-initiated should pass", results[0].isPassing)
        assertFalse("System app should be filtered", results[1].isPassing)
        assertFalse("Low confidence should be filtered", results[2].isPassing)
    }

    @Test
    fun `filterPassing returns only passing events`() {
        val events = listOf(
            createEvent(packageName = "com.example.app1", eventType = Event.EventType.APP_LAUNCH, confidence = 0.5f),
            createEvent(packageName = "com.android.systemui", eventType = Event.EventType.SCREEN_ON, confidence = 0.5f),
            createEvent(packageName = "com.example.app2", eventType = Event.EventType.APP_LAUNCH, confidence = 0.9f)
        )

        val passingEvents = signalFilter.filterPassing(events)

        assertEquals("Should return only passing events", 2, passingEvents.size)
        assertEquals("com.example.app1", passingEvents[0].sourcePackage)
        assertEquals("com.example.app2", passingEvents[1].sourcePackage)
    }

    // ==========================================================================
    // Cache Management Tests
    // ==========================================================================

    @Test
    fun `clearCache removes stale entries`() {
        signalFilter.filter(createEvent(packageName = "com.example.app1", eventType = Event.EventType.APP_LAUNCH, confidence = 0.5f))
        signalFilter.filter(createEvent(packageName = "com.example.app2", eventType = Event.EventType.APP_LAUNCH, confidence = 0.5f))

        signalFilter.clearCache()

        val result1 = signalFilter.filter(createEvent(packageName = "com.example.app1", eventType = Event.EventType.APP_LAUNCH, confidence = 0.5f))
        val result2 = signalFilter.filter(createEvent(packageName = "com.example.app2", eventType = Event.EventType.APP_LAUNCH, confidence = 0.5f))

        assertTrue("After cache clear, events should pass", result1.isPassing)
        assertTrue("After cache clear, events should pass", result2.isPassing)
    }

    // ==========================================================================
    // Helper Methods
    // ==========================================================================

    private fun createEvent(
        packageName: String?,
        eventType: Event.EventType,
        confidence: Float,
        timestamp: Instant = Instant.now()
    ): Event {
        return Event(
            id = "test-event-${System.nanoTime()}",
            eventType = eventType,
            timestamp = timestamp,
            sourcePackage = packageName,
            sourcePackageHash = packageName?.hashCode()?.toString(),
            sourceName = packageName?.replace(".", "_") ?: "Unknown",
            sourceNameHash = "hash_${packageName ?: "unknown"}",
            locationType = Event.LocationType.UNKNOWN,
            screenState = Event.ScreenState.ON,
            dayOfWeek = DayOfWeek.MONDAY,
            hourOfDay = 10,
            minuteOfHour = 30,
            previousAppPackageHash = null,
            voiceTranscript = null,
            confidence = confidence
        )
    }
}
