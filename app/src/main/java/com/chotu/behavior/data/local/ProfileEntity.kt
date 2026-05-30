package com.chotu.behavior.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.chotu.behavior.domain.model.BehaviorProfile
import java.time.Instant
import java.time.LocalTime

/**
 * Room entity for BehaviorProfile.
 * Single profile per database - user identity and behavior model.
 */
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey
    val id: String,
    val userId: String,
    
    // User identity
    val encryptedDisplayName: String?,
    val primaryLanguage: BehaviorProfile.Language,
    val wakeTime: LocalTime,
    val sleepTime: LocalTime,
    
    // Behavior data (stored as JSON strings)
    val habitsJson: String,
    val sequencesJson: String,
    val appUsageRankingsJson: String,
    val timeSlotPreferencesJson: String,
    
    // Weight system
    val contextWeightsJson: String,
    val explorationRate: Float,
    val lastWeightUpdate: Long,  // Epoch millis
    
    // Model paths
    val clusterModelPath: String?,
    val knnModelPath: String?,
    
    // Consent
    val consentBehaviorTracking: Boolean,
    val consentLearningAcceptances: Boolean,
    val consentLearningRejections: Boolean,
    val consentLocationPredictions: Boolean,
    val consentAppUsage: Boolean,
    val consentNotificationPatterns: Boolean,
    val consentGivenAt: Instant?,
    val lastConsentUpdate: Instant?,
    val consentVersion: Int,
    val dataExportRequestedAt: Instant?,
    val dataDeletionRequestedAt: Instant?,
    val pendingDeletionAt: Instant?,
    
    // Metadata
    val profileCreatedAt: Instant,
    val lastUpdated: Instant,
    val observationDays: Int,
    val totalEventsProcessed: Long,
    val habitCount: Int
)
