package com.chotu.behavior.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Raw signal from Shizuku/Accessibility Service — NEVER persisted.
 * Lives only in memory during pipeline processing.
 * Destroyed immediately after abstraction.
 * 
 * PRIVACY: sourcePackage and sourceName are NEVER stored.
 * Only their HMAC hashes are persisted.
 */
data class Event(
    val id: String,
    val eventType: EventType,
    val timestamp: Instant,
    
    // NEVER stored - raw identifiers
    val sourcePackage: String?,
    // HMAC-SHA256 hash - stored safely
    val sourcePackageHash: String?,
    
    // NEVER stored - display name
    val sourceName: String?,
    // SHA-256 hash with salt - stored safely
    val sourceNameHash: String?,
    
    val locationType: LocationType,
    val screenState: ScreenState,
    val dayOfWeek: DayOfWeek,
    val hourOfDay: Int,
    val minuteOfHour: Int,
    
    // For app switch chains - hashed
    val previousAppPackageHash: String?,
    
    // NEVER stored - voice content
    val voiceTranscript: String?,
    
    val confidence: Float = 1.0f,
    val metadata: Map<String, String> = emptyMap()
) {
    enum class EventType {
        APP_LAUNCH,
        APP_CLOSE,
        SCREEN_ON,
        SCREEN_OFF,
        NOTIFICATION_RECEIVED,
        NOTIFICATION_OPENED,
        VOICE_COMMAND,
        CALL_MADE,
        CALL_RECEIVED,
        MESSAGE_SENT,
        MESSAGE_RECEIVED
    }
    
    enum class ScreenState {
        ON,
        OFF,
        LOCKED
    }
    
    enum class LocationType {
        HOME,
        WORK,
        COMMUTE,
        OUTDOOR,
        UNKNOWN
    }
}
