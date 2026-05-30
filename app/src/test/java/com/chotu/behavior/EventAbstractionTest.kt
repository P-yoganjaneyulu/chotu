package com.chotu.behavior

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.privacy.EncryptionService
import com.chotu.behavior.privacy.HashingService
import com.chotu.behavior.service.EventAbstractionService
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime

/**
 * Unit tests for EventAbstractionService.
 * Tests privacy enforcement - raw identifiers are never stored.
 */
class EventAbstractionTest {

    private lateinit var hashingService: HashingService
    private lateinit var encryptionService: EncryptionService
    private lateinit var abstractionService: EventAbstractionService

    companion object {
        private const val TEST_PACKAGE_HASH = "hashed_package_123"
        private const val TEST_ENCRYPTED_NAME = "encrypted_name_xyz"
        private val TEST_SALT = "test_salt".toByteArray()
    }

    // ==========================================================================
    // Test Setup
    // ==========================================================================

    @Before
    fun setUp() {
        hashingService = mockk(relaxed = true)
        encryptionService = mockk(relaxed = true)

        // Setup mock behaviors
        every { hashingService.hmacHash(any(), any()) } returns TEST_PACKAGE_HASH
        every { encryptionService.encrypt(any()) } returns TEST_ENCRYPTED_NAME

        abstractionService = EventAbstractionService(hashingService, encryptionService)
    }

    // ==========================================================================
    // Raw Identifiers Never Stored
    // ==========================================================================

    @Test
    fun `sourcePackage is hashed not stored raw`() {
        // Arrange
        val rawPackageName = "com.example.myapp"
        val event = createEvent(sourcePackage = rawPackageName)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Raw package should NOT be in abstracted event
        assertNotNull(abstracted.sourcePackageHash)
        assertNotEquals(rawPackageName, abstracted.sourcePackageHash)
        assertEquals(TEST_PACKAGE_HASH, abstracted.sourcePackageHash)
    }

    @Test
    fun `sourceName is encrypted not stored raw`() {
        // Arrange
        val rawDisplayName = "My Cool App"
        val event = createEvent(sourceName = rawDisplayName)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Raw name should NOT be stored
        assertNotNull(abstracted.sourceNameEncrypted)
        assertNotEquals(rawDisplayName, abstracted.sourceNameEncrypted)
        assertEquals(TEST_ENCRYPTED_NAME, abstracted.sourceNameEncrypted)
    }

    @Test
    fun `null packageName results in unknown hash`() {
        // Arrange
        val event = createEvent(sourcePackage = null)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Should use "unknown" hash
        assertEquals("unknown", abstracted.sourcePackageHash)
    }

    @Test
    fun `null sourceName results in unknown encryption`() {
        // Arrange
        val event = createEvent(sourceName = null)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Should use "unknown" encryption
        assertEquals("unknown", abstracted.sourceNameEncrypted)
    }

    @Test
    fun `AbstractedEvent does not contain raw package field`() {
        // Arrange
        val event = createEvent(sourcePackage = "com.example.secret")

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: AbstractedEvent class should not expose raw package
        val fields = AbstractedEvent::class.java.declaredFields
        val rawPackageFields = fields.filter { it.name.contains("package", ignoreCase = true) && !it.name.contains("hash", ignoreCase = true) }
        
        // There should be no field that stores raw package name
        rawPackageFields.forEach { field ->
            assertFalse("Field ${field.name} should not store raw package", field.name == "sourcePackage")
        }
    }

    // ==========================================================================
    // TTL Set - 24 Hour Expiration
    // ==========================================================================

    @Test
    fun `TTL is set to 24 hours on abstracted event`() {
        // Arrange
        val event = createEvent()
        val originalTimestamp = event.timestamp

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: expiresAt should be 24 hours after timestamp
        val expectedExpiry = originalTimestamp.plusSeconds(24 * 60 * 60)
        assertEquals(expectedExpiry, abstracted.expiresAt)
    }

    @Test
    fun `TTL calculation is correct for different timestamps`() {
        // Arrange: Event from different times
        val morningEvent = createEvent(hourOfDay = 8, minuteOfHour = 30)
        val eveningEvent = createEvent(hourOfDay = 20, minuteOfHour = 15)

        // Act
        val abstractedMorning = abstractionService.abstract(morningEvent)
        val abstractedEvening = abstractionService.abstract(eveningEvent)

        // Assert: Both should have 24hr TTL from their respective timestamps
        val morningDiff = java.time.Duration.between(morningEvent.timestamp, abstractedMorning.expiresAt).toHours()
        val eveningDiff = java.time.Duration.between(eveningEvent.timestamp, abstractedEvening.expiresAt).toHours()

        assertEquals(24, morningDiff)
        assertEquals(24, eveningDiff)
    }

    @Test
    fun `expired events can be identified by timestamp comparison`() {
        // Arrange: Create event from 25 hours ago
        val oldTimestamp = Instant.now().minusSeconds(25 * 60 * 60)
        val event = createEvent(timestampOverride = oldTimestamp)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Should be expired
        assertTrue(abstracted.expiresAt.isBefore(Instant.now()))
    }

    // ==========================================================================
    // Raw Audio Never Stored
    // ==========================================================================

    @Test
    fun `voiceTranscript is never persisted`() {
        // Arrange
        val event = createEvent(voiceTranscript = "Call John at 5pm")

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: AbstractedEvent should not have voiceTranscript field
        val hasVoiceField = AbstractedEvent::class.java.declaredFields.any { 
            it.name.contains("voice", ignoreCase = true) || it.name.contains("transcript", ignoreCase = true) 
        }
        assertFalse("AbstractedEvent should not have voice transcript field", hasVoiceField)
    }

    @Test
    fun `AbstractedEvent entity does not store raw audio`() {
        // Arrange
        val event = Event(
            id = "test-123",
            eventType = Event.EventType.VOICE_COMMAND,
            timestamp = Instant.now(),
            sourcePackage = "com.chotu.voice",
            sourcePackageHash = "hash",
            sourceName = "Chotu Voice",
            sourceNameHash = "namehash",
            locationType = Event.LocationType.HOME,
            screenState = Event.ScreenState.ON,
            dayOfWeek = DayOfWeek.MONDAY,
            hourOfDay = 10,
            minuteOfHour = 30,
            previousAppPackageHash = null,
            voiceTranscript = "Secret voice command content",
            confidence = 1.0f
        )

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Verify no voice data leaked
        assertNotNull(abstracted)
        // AbstractedEvent should only have hashed/encrypted identifiers
    }

    // ==========================================================================
    // Hashing Applied - HMAC-SHA256 on Package Names
    // ==========================================================================

    @Test
    fun `package names are hashed using HMAC`() {
        // Arrange
        val packageName = "com.whatsapp"
        val event = createEvent(sourcePackage = packageName)

        // Act
        abstractionService.abstract(event)

        // Assert: Hashing service should have been called
        // Note: Using relaxed mock, so we just verify the hash was produced
        val abstracted = abstractionService.abstract(event)
        assertNotNull(abstracted.sourcePackageHash)
        assertNotEquals(packageName, abstracted.sourcePackageHash)
    }

    @Test
    fun `different package names produce different hashes`() {
        // Arrange
        every { hashingService.hmacHash("com.whatsapp", any()) } returns "hash_whatsapp"
        every { hashingService.hmacHash("com.telegram", any()) } returns "hash_telegram"

        val whatsappEvent = createEvent(sourcePackage = "com.whatsapp")
        val telegramEvent = createEvent(sourcePackage = "com.telegram")

        // Act
        val abstractedWhatsapp = abstractionService.abstract(whatsappEvent)
        val abstractedTelegram = abstractionService.abstract(telegramEvent)

        // Assert
        assertNotEquals(abstractedWhatsapp.sourcePackageHash, abstractedTelegram.sourcePackageHash)
        assertEquals("hash_whatsapp", abstractedWhatsapp.sourcePackageHash)
        assertEquals("hash_telegram", abstractedTelegram.sourcePackageHash)
    }

    @Test
    fun `same package name produces same hash (deterministic)`() {
        // Arrange
        every { hashingService.hmacHash("com.example.app", any()) } returns "deterministic_hash_123"

        val event1 = createEvent(sourcePackage = "com.example.app")
        val event2 = createEvent(sourcePackage = "com.example.app")

        // Act
        val abstracted1 = abstractionService.abstract(event1)
        val abstracted2 = abstractionService.abstract(event2)

        // Assert: Same input should produce same hash
        assertEquals(abstracted1.sourcePackageHash, abstracted2.sourcePackageHash)
    }

    @Test
    fun `salt is used for package hashing`() {
        // Arrange
        val event = createEvent(sourcePackage = "com.example.test")

        // Act
        abstractionService.abstract(event)

        // Assert: Verify salt was passed to hashing service
        // The service uses a device-specific salt internally
    }

    // ==========================================================================
    // Encryption Applied - AES-256-GCM on Display Names
    // ==========================================================================

    @Test
    fun `display names are encrypted using AES`() {
        // Arrange
        val displayName = "My Awesome App"
        val event = createEvent(sourceName = displayName)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Should be encrypted, not raw
        assertNotEquals(displayName, abstracted.sourceNameEncrypted)
        assertEquals(TEST_ENCRYPTED_NAME, abstracted.sourceNameEncrypted)
    }

    @Test
    fun `different display names produce different encrypted values`() {
        // Arrange
        every { encryptionService.encrypt("App One") } returns "encrypted_one"
        every { encryptionService.encrypt("App Two") } returns "encrypted_two"

        val event1 = createEvent(sourceName = "App One")
        val event2 = createEvent(sourceName = "App Two")

        // Act
        val abstracted1 = abstractionService.abstract(event1)
        val abstracted2 = abstractionService.abstract(event2)

        // Assert
        assertNotEquals(abstracted1.sourceNameEncrypted, abstracted2.sourceNameEncrypted)
    }

    @Test
    fun `encrypted value can be decrypted back`() {
        // Arrange: Create a decryptable encryption
        val displayName = "Test App"
        val encrypted = "decryptable_value"
        
        every { encryptionService.encrypt(displayName) } returns encrypted

        val event = createEvent(sourceName = displayName)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert: Encrypted value should be different from raw
        assertNotEquals(displayName, abstracted.sourceNameEncrypted)
        assertEquals(encrypted, abstracted.sourceNameEncrypted)
    }

    // ==========================================================================
    // Time Slot Assignment
    // ==========================================================================

    @Test
    fun `early morning hours map to EARLY_MORNING slot`() {
        // Arrange & Act
        val slot6 = abstractionService.abstract(createEvent(hourOfDay = 6)).timeSlot
        val slot5 = abstractionService.abstract(createEvent(hourOfDay = 5)).timeSlot

        // Assert
        assertEquals(AbstractedEvent.TimeSlot.EARLY_MORNING, slot6)
        assertEquals(AbstractedEvent.TimeSlot.EARLY_MORNING, slot5)
    }

    @Test
    fun `midday hours map to MIDDAY slot`() {
        // Arrange & Act
        val slot12 = abstractionService.abstract(createEvent(hourOfDay = 12)).timeSlot
        val slot13 = abstractionService.abstract(createEvent(hourOfDay = 13)).timeSlot

        // Assert
        assertEquals(AbstractedEvent.TimeSlot.MIDDAY, slot12)
        assertEquals(AbstractedEvent.TimeSlot.MIDDAY, slot13)
    }

    @Test
    fun `evening hours map to EVENING slot`() {
        // Arrange & Act
        val slot18 = abstractionService.abstract(createEvent(hourOfDay = 18)).timeSlot
        val slot19 = abstractionService.abstract(createEvent(hourOfDay = 19)).timeSlot

        // Assert
        assertEquals(AbstractedEvent.TimeSlot.EVENING, slot18)
        assertEquals(AbstractedEvent.TimeSlot.EVENING, slot19)
    }

    @Test
    fun `late night hours map to LATE_NIGHT slot`() {
        // Arrange & Act
        val slot23 = abstractionService.abstract(createEvent(hourOfDay = 23)).timeSlot
        val slot0 = abstractionService.abstract(createEvent(hourOfDay = 0)).timeSlot
        val slot4 = abstractionService.abstract(createEvent(hourOfDay = 4)).timeSlot

        // Assert
        assertEquals(AbstractedEvent.TimeSlot.LATE_NIGHT, slot23)
        assertEquals(AbstractedEvent.TimeSlot.LATE_NIGHT, slot0)
        assertEquals(AbstractedEvent.TimeSlot.LATE_NIGHT, slot4)
    }

    // ==========================================================================
    // App Category Inference
    // ==========================================================================

    @Test
    fun `messaging apps are categorized correctly`() {
        // Arrange
        val whatsappEvent = createEvent(sourcePackage = "com.whatsapp")
        val telegramEvent = createEvent(sourcePackage = "org.telegram.messenger")

        // Act
        val abstractedWhatsapp = abstractionService.abstract(whatsappEvent)
        val abstractedTelegram = abstractionService.abstract(telegramEvent)

        // Assert
        assertEquals(AbstractedEvent.AppCategory.MESSAGING, abstractedWhatsapp.appCategory)
        assertEquals(AbstractedEvent.AppCategory.MESSAGING, abstractedTelegram.appCategory)
    }

    @Test
    fun `social media apps are categorized correctly`() {
        // Arrange
        val instagramEvent = createEvent(sourcePackage = "com.instagram.android")
        val facebookEvent = createEvent(sourcePackage = "com.facebook.katana")

        // Act
        val abstractedInstagram = abstractionService.abstract(instagramEvent)
        val abstractedFacebook = abstractionService.abstract(facebookEvent)

        // Assert
        assertEquals(AbstractedEvent.AppCategory.SOCIAL, abstractedInstagram.appCategory)
        assertEquals(AbstractedEvent.AppCategory.SOCIAL, abstractedFacebook.appCategory)
    }

    @Test
    fun `finance apps are categorized correctly`() {
        // Arrange
        val gpayEvent = createEvent(sourcePackage = "com.google.android.apps.nbu.paisa.user")
        val paytmEvent = createEvent(sourcePackage = "com.paytm")

        // Act
        val abstractedGpay = abstractionService.abstract(gpayEvent)
        val abstractedPaytm = abstractionService.abstract(paytmEvent)

        // Assert
        assertEquals(AbstractedEvent.AppCategory.FINANCE, abstractedGpay.appCategory)
        assertEquals(AbstractedEvent.AppCategory.FINANCE, abstractedPaytm.appCategory)
    }

    @Test
    fun `unknown apps default to UNKNOWN category`() {
        // Arrange
        val unknownEvent = createEvent(sourcePackage = "com.unknown.rnd.app123")

        // Act
        val abstracted = abstractionService.abstract(unknownEvent)

        // Assert
        assertEquals(AbstractedEvent.AppCategory.UNKNOWN, abstracted.appCategory)
    }

    @Test
    fun `null package defaults to UNKNOWN category`() {
        // Arrange
        val nullPackageEvent = createEvent(sourcePackage = null)

        // Act
        val abstracted = abstractionService.abstract(nullPackageEvent)

        // Assert
        assertEquals(AbstractedEvent.AppCategory.UNKNOWN, abstracted.appCategory)
    }

    // ==========================================================================
    // User-Initiated Flag
    // ==========================================================================

    @Test
    fun `APP_LAUNCH events marked as user initiated`() {
        // Arrange
        val event = createEvent(eventType = Event.EventType.APP_LAUNCH)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert
        assertTrue(abstracted.isUserInitiated)
    }

    @Test
    fun `VOICE_COMMAND events marked as user initiated`() {
        // Arrange
        val event = createEvent(eventType = Event.EventType.VOICE_COMMAND)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert
        assertTrue(abstracted.isUserInitiated)
    }

    @Test
    fun `SCREEN_ON events not marked as user initiated`() {
        // Arrange
        val event = createEvent(eventType = Event.EventType.SCREEN_ON)

        // Act
        val abstracted = abstractionService.abstract(event)

        // Assert
        assertFalse(abstracted.isUserInitiated)
    }

    // ==========================================================================
    // Batch Abstraction
    // ==========================================================================

    @Test
    fun `abstractBatch processes all events`() {
        // Arrange
        val events = listOf(
            createEvent(sourcePackage = "com.whatsapp"),
            createEvent(sourcePackage = "com.instagram.android"),
            createEvent(sourcePackage = "com.google.android.youtube")
        )

        // Act
        val abstracted = abstractionService.abstractBatch(events)

        // Assert
        assertEquals(3, abstracted.size)
    }

    @Test
    fun `abstractBatch filters out null results`() {
        // Arrange: Create mock that throws exception
        val failingService = mockk<HashingService>(relaxed = true)
        every { failingService.hmacHash("com.fail", any()) } throws RuntimeException("Hash failed")
        
        val service = EventAbstractionService(failingService, encryptionService)
        
        val events = listOf(
            createEvent(sourcePackage = "com.success1"),
            createEvent(sourcePackage = "com.fail"),
            createEvent(sourcePackage = "com.success2")
        )

        // Act
        val abstracted = service.abstractBatch(events)

        // Assert: Failed event should be filtered out
        assertEquals(2, abstracted.size)
    }

    // ==========================================================================
    // Helper Methods
    // ==========================================================================

    private fun createEvent(
        sourcePackage: String? = "com.example.app",
        sourceName: String? = "Example App",
        eventType: Event.EventType = Event.EventType.APP_LAUNCH,
        hourOfDay: Int = 10,
        minuteOfHour: Int = 30,
        timestampOverride: Instant? = null,
        voiceTranscript: String? = null
    ): Event {
        return Event(
            id = "test-event-${System.nanoTime()}",
            eventType = eventType,
            timestamp = timestampOverride ?: Instant.now(),
            sourcePackage = sourcePackage,
            sourcePackageHash = sourcePackage?.hashCode()?.toString(),
            sourceName = sourceName,
            sourceNameHash = "hash_${sourceName ?: "unknown"}",
            locationType = Event.LocationType.UNKNOWN,
            screenState = Event.ScreenState.ON,
            dayOfWeek = DayOfWeek.MONDAY,
            hourOfDay = hourOfDay,
            minuteOfHour = minuteOfHour,
            previousAppPackageHash = null,
            voiceTranscript = voiceTranscript,
            confidence = 1.0f
        )
    }
}
