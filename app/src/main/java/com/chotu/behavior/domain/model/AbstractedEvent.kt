package com.chotu.behavior.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.util.UUID

/**
 * Abstraction layer — what actually gets stored in Room.
 * All raw identifiers are hashed/encrypted at this point.
 * 
 * NEVER stores: raw audio, exact location, keystrokes, raw contact names.
 */
data class AbstractedEvent(
    val id: String = UUID.randomUUID().toString(),
    val eventType: Event.EventType,
    val timestamp: Instant,
    
    // Hashed identifiers — safe to persist
    val sourcePackageHash: String,
    val sourceNameEncrypted: String,
    
    // Aggregated temporal features
    val dayOfWeek: DayOfWeek,
    val timeSlot: TimeSlot,
    val relativeDayIndex: Int,
    
    // Context features (not raw location)
    val locationType: Event.LocationType,
    
    // Optional: for app switch chains
    val previousSourcePackageHash: String? = null,
    
    // Aggregated metadata (no raw text)
    val appCategory: AppCategory,
    val isUserInitiated: Boolean,
    
    // TTL: Auto-delete after 24 hours
    val expiresAt: Instant = timestamp.plusSeconds(24 * 60 * 60)
) {
    enum class TimeSlot {
        EARLY_MORNING,    // 5:00 - 7:00
        MORNING,          // 7:00 - 9:00
        LATE_MORNING,     // 9:00 - 12:00
        MIDDAY,           // 12:00 - 14:00
        AFTERNOON,        // 14:00 - 17:00
        EVENING,          // 17:00 - 20:00
        NIGHT,            // 20:00 - 23:00
        LATE_NIGHT        // 23:00 - 5:00
    }
    
    enum class AppCategory {
        SOCIAL,
        MESSAGING,
        PRODUCTIVITY,
        ENTERTAINMENT,
        NEWS,
        SHOPPING,
        FINANCE,
        HEALTH,
        NAVIGATION,
        UTILITY,
        UNKNOWN
    }
    
    companion object {
        fun getTimeSlot(hour: Int): TimeSlot = when (hour) {
            in 5..6 -> TimeSlot.EARLY_MORNING
            in 7..8 -> TimeSlot.MORNING
            in 9..11 -> TimeSlot.LATE_MORNING
            in 12..13 -> TimeSlot.MIDDAY
            in 14..16 -> TimeSlot.AFTERNOON
            in 17..19 -> TimeSlot.EVENING
            in 20..22 -> TimeSlot.NIGHT
            else -> TimeSlot.LATE_NIGHT
        }
    }
}
