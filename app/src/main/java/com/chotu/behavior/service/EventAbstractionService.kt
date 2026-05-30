package com.chotu.behavior.service

import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.privacy.EncryptionService
import com.chotu.behavior.privacy.HashingService
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Event Abstraction Service — Converts raw Event to AbstractedEvent.
 * 
 * Privacy enforcement:
 * - NEVER stores: raw audio, exact coordinates, keystrokes, contact names, raw package names
 * - ALWAYS hashes/encrypts identifiers before storage
 * - Sets 24hr TTL on all abstracted events
 */
@Singleton
class EventAbstractionService @Inject constructor(
    private val hashingService: HashingService,
    private val encryptionService: EncryptionService
) {
    
    companion object {
        private const val TTL_SECONDS = 24 * 60 * 60L
        private const val RELATIVE_DAY_INDEX_START = 0L
    }
    
    /**
     * Abstract a raw event into storable format.
     * All identifiers are hashed/encrypted.
     */
    fun abstract(event: Event): AbstractedEvent {
        val profileCreatedAt = Instant.now() // Would be injected in real implementation
        
        return AbstractedEvent(
            id = event.id,
            eventType = event.eventType,
            timestamp = event.timestamp,
            
            // Hash the package name - NEVER store raw
            sourcePackageHash = hashPackageName(event.sourcePackage),
            
            // Encrypt the display name - NEVER store raw
            sourceNameEncrypted = encryptDisplayName(event.sourceName),
            
            // Temporal features
            dayOfWeek = event.dayOfWeek,
            timeSlot = getTimeSlot(event.hourOfDay),
            relativeDayIndex = calculateRelativeDayIndex(event.timestamp, profileCreatedAt),
            
            // Location type only - NEVER store coordinates
            locationType = event.locationType,
            
            // Previous app hash if available
            previousSourcePackageHash = event.previousAppPackageHash,
            
            // App category derived from package (not stored)
            appCategory = inferAppCategory(event.sourcePackage),
            
            // User initiated flag
            isUserInitiated = isUserInitiated(event),
            
            // TTL
            expiresAt = event.timestamp.plusSeconds(TTL_SECONDS)
        )
    }
    
    /**
     * Batch abstract multiple events.
     */
    fun abstractBatch(events: List<Event>): List<AbstractedEvent> {
        return events.mapNotNull { event ->
            try {
                abstract(event)
            } catch (e: Exception) {
                null
            }
        }
    }
    
    /**
     * Hash app package name using HMAC-SHA256.
     */
    private fun hashPackageName(packageName: String?): String {
        if (packageName == null) return "unknown"
        return hashingService.hmacHash(packageName, getPackageHashSalt())
    }
    
    /**
     * Encrypt display name using AES-256-GCM.
     */
    private fun encryptDisplayName(name: String?): String {
        if (name == null) return "unknown"
        return encryptionService.encrypt(name)
    }
    
    /**
     * Get time slot from hour of day.
     */
    private fun getTimeSlot(hour: Int): AbstractedEvent.TimeSlot {
        return when (hour) {
            in 5..6 -> AbstractedEvent.TimeSlot.EARLY_MORNING
            in 7..8 -> AbstractedEvent.TimeSlot.MORNING
            in 9..11 -> AbstractedEvent.TimeSlot.LATE_MORNING
            in 12..13 -> AbstractedEvent.TimeSlot.MIDDAY
            in 14..16 -> AbstractedEvent.TimeSlot.AFTERNOON
            in 17..19 -> AbstractedEvent.TimeSlot.EVENING
            in 20..22 -> AbstractedEvent.TimeSlot.NIGHT
            else -> AbstractedEvent.TimeSlot.LATE_NIGHT
        }
    }
    
    /**
     * Calculate relative day index from profile creation.
     */
    private fun calculateRelativeDayIndex(timestamp: Instant, profileCreatedAt: Instant): Int {
        val daysSince = java.time.Duration.between(profileCreatedAt, timestamp).toDays()
        return daysSince.toInt().coerceAtLeast(0)
    }
    
    /**
     * Infer app category from package name.
     * Category is stored, not the actual app.
     */
    private fun inferAppCategory(packageName: String?): AbstractedEvent.AppCategory {
        if (packageName == null) return AbstractedEvent.AppCategory.UNKNOWN
        
        val lower = packageName.lowercase()
        
        return when {
            lower.contains("whatsapp") || lower.contains("telegram") || 
            lower.contains("signal") || lower.contains("messenger") -> AbstractedEvent.AppCategory.MESSAGING
            
            lower.contains("instagram") || lower.contains("facebook") || 
            lower.contains("twitter") || lower.contains("snapchat") -> AbstractedEvent.AppCategory.SOCIAL
            
            lower.contains("youtube") || lower.contains("netflix") || 
            lower.contains("prime") || lower.contains("hotstar") -> AbstractedEvent.AppCategory.ENTERTAINMENT
            
            lower.contains("gmail") || lower.contains("docs") || 
            lower.contains("sheets") || lower.contains("drive") -> AbstractedEvent.AppCategory.PRODUCTIVITY
            
            lower.contains("paytm") || lower.contains("phonepe") || 
            lower.contains("gpay") || lower.contains("bank") -> AbstractedEvent.AppCategory.FINANCE
            
            lower.contains("amazon") || lower.contains("flipkart") || 
            lower.contains("myntra") -> AbstractedEvent.AppCategory.SHOPPING
            
            lower.contains("google") && (lower.contains("maps") || lower.contains("navigation")) -> 
                AbstractedEvent.AppCategory.NAVIGATION
            
            lower.contains("fit") || lower.contains("health") || 
            lower.contains("samsung.health") -> AbstractedEvent.AppCategory.HEALTH
            
            lower.contains("news") || lower.contains("times") || 
            lower.contains("hindu") || lower.contains("ndtv") -> AbstractedEvent.AppCategory.NEWS
            
            lower.contains("settings") || lower.contains("calculator") || 
            lower.contains("calendar") -> AbstractedEvent.AppCategory.UTILITY
            
            else -> AbstractedEvent.AppCategory.UNKNOWN
        }
    }
    
    /**
     * Check if event was user-initiated.
     */
    private fun isUserInitiated(event: Event): Boolean {
        return when (event.eventType) {
            Event.EventType.APP_LAUNCH,
            Event.EventType.VOICE_COMMAND,
            Event.EventType.CALL_MADE,
            Event.EventType.MESSAGE_SENT -> true
            else -> false
        }
    }
    
    /**
     * Get salt for package hashing.
     * SECURITY: Salt is combined with Android Keystore-backed key for device-specific hashing.
     * The constant prefix prevents rainbow table attacks while Keystore ensures uniqueness.
     */
    private fun getPackageHashSalt(): ByteArray {
        // Salt for hashing package names - uses versioned prefix
        // Combined with Android Keystore key in HashingService for device-specific protection
        return "chotu_behavior_salt_v1".toByteArray()
    }
}
