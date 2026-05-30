package com.chotu.behavior.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime

/**
 * Context sent to LLM for enrichment.
 * Contains ONLY hashed/anonymized data — no raw identifiers.
 */
data class BehaviorContext(
    val timestamp: Instant,
    val dayOfWeek: DayOfWeek,
    val currentTime: LocalTime,
    val timeSlot: AbstractedEvent.TimeSlot,
    
    // Current situation (anonymized)
    val currentLocationType: Event.LocationType,
    val previousAppPackageHash: String?,
    val recentNotifications: List<NotificationContext> = emptyList(),
    val recentCalls: List<CallContext> = emptyList(),
    
    // Top predictions for this context
    val topPredictions: List<PredictionResult>,
    
    // Profile summary
    val userBehaviorSummary: UserBehaviorSummary,
    
    // Privacy-safe identifiers
    val sourcePackageHash: String? = null,
    val sourceNameEncrypted: String? = null,
    val appCategory: AbstractedEvent.AppCategory? = null
) {
    data class NotificationContext(
        val notificationHash: String,
        val sourceAppHash: String,
        val category: AbstractedEvent.AppCategory,
        val isHighPriority: Boolean
    )
    
    data class CallContext(
        val callerHash: String,
        val isIncoming: Boolean,
        val durationMinutes: Int,
        val timeSinceCall: Long
    )
    
    data class UserBehaviorSummary(
        val top3Apps: List<String>,
        val peakUsageTime: LocalTime,
        val preferredTimeSlot: AbstractedEvent.TimeSlot,
        val habitCount: Int,
        val learningProgress: Float,
        val profileAgeDays: Int
    )
}
