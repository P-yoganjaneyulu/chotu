package com.chotu.behavior.domain.model

import java.time.Instant
import java.time.LocalTime
import java.util.UUID

/**
 * User's complete behavior profile.
 * Stored encrypted in Room via SQLCipher.
 */
data class BehaviorProfile(
    val id: String = UUID.randomUUID().toString(),
    val userId: String,
    
    // User identity (all encrypted)
    val encryptedDisplayName: String? = null,
    val primaryLanguage: Language = Language.ENGLISH,
    val wakeTime: LocalTime = LocalTime.of(6, 30),
    val sleepTime: LocalTime = LocalTime.of(23, 0),
    
    // Learned behavioral data
    val habits: Map<String, Habit> = emptyMap(),
    val sequences: Map<String, Sequence> = emptyMap(),
    val appUsageRankings: Map<AbstractedEvent.AppCategory, Float> = emptyMap(),
    val timeSlotPreferences: Map<AbstractedEvent.TimeSlot, Float> = emptyMap(),
    
    // Weight system state
    val contextWeights: Map<ContextType, ContextWeightSet> = emptyMap(),
    val explorationRate: Float = 0.30f,
    val lastWeightUpdate: Instant,
    
    // Statistical model paths
    val clusterModelPath: String? = null,
    val knnModelPath: String? = null,
    
    // Privacy consent
    val consentLedger: ConsentLedger,
    
    // Metadata
    val profileCreatedAt: Instant,
    val lastUpdated: Instant,
    val observationDays: Int = 0,
    val totalEventsProcessed: Long = 0
) {
    enum class Language(val code: String, val defaultGreeting: String) {
        ENGLISH("en", "Hello! I'm Chotu"),
        HINDI("hi", "Namaste! Main Chotu hoon"),
        TAMIL("ta", "Vanakkam! Enna Chotu"),
        TELUGU("te", "Namasthe! Nenu Chotu"),
        KANNADA("kn", "Namaskara! Naanu Chotu"),
        MARATHI("mr", "Namaskar! Mi Chotu"),
        BENGALI("bn", "Namaskar! Ami Chotu"),
        GUJARATI("gu", "Namaskar! Hu Chotu")
    }
    
    enum class ContextType {
        TIME_OF_DAY,
        DAY_OF_WEEK,
        LOCATION,
        PREVIOUS_APP,
        RECENT_NOTIFICATIONS,
        CALL_STATE,
        TIME_SINCE_LAST_USE
    }
    
    data class ContextWeightSet(
        val weights: Map<String, Float>,
        val lastUpdated: Instant,
        val observationCount: Int = 0,
        val explorationRate: Float = 0.30f
    )
    
    data class ConsentLedger(
        val behaviorTrackingConsent: Boolean = false,
        val learningFromAcceptances: Boolean = true,
        val learningFromRejections: Boolean = true,
        val locationBasedPredictions: Boolean = false,
        val appUsagePatterns: Boolean = true,
        val notificationPatterns: Boolean = true,
        
        val consentGivenAt: Instant? = null,
        val lastConsentUpdate: Instant? = null,
        val consentVersion: Int = 1,
        
        val dataExportRequestedAt: Instant? = null,
        val dataDeletionRequestedAt: Instant? = null,
        val pendingDeletionAt: Instant? = null
    )
}
