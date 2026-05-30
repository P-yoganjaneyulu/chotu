package com.chotu.behavior.domain.model

import java.time.Instant
import java.time.LocalTime
import java.util.UUID

/**
 * Raw detected pattern — before confidence scoring.
 * Lives in database until promoted to Habit or discarded.
 */
data class Pattern(
    val id: String = UUID.randomUUID().toString(),
    val patternType: PatternType,
    val confidenceRaw: Float = 0.0f,
    
    // Temporal pattern specifics
    val timeSlot: AbstractedEvent.TimeSlot? = null,
    val dayOfWeekMask: Int = 0,
    val averageTime: LocalTime? = null,
    val timeStdDevMinutes: Int? = null,
    val circularConfidence: Float? = null,
    
    // Sequence pattern specifics
    val eventSequence: List<String> = emptyList(),
    val sequenceLength: Int = 0,
    val support: Int = 0,
    val supportThreshold: Int = 3,
    
    // Cluster pattern specifics
    val clusterId: String? = null,
    val centroidHash: String? = null,
    val distanceToCentroid: Float? = null,
    
    // Feature importance (from KNN weights)
    val featureImportance: Map<String, Float> = emptyMap(),
    
    // Source data (hashed)
    val involvedPackageHashes: Set<String> = emptySet(),
    val involvedAppCategories: Set<AbstractedEvent.AppCategory> = emptySet(),
    
    // Temporal metadata
    val firstSeenAt: Instant,
    val lastSeenAt: Instant,
    val observationCount: Int = 1,
    val decayFactor: Float = 1.0f,
    
    // Status
    val status: PatternStatus = PatternStatus.DETECTED
) {
    enum class PatternType {
        TIME_OF_DAY,
        DAY_OF_WEEK,
        APP_SEQUENCE,
        APP_TRANSITION,
        USAGE_DURATION,
        LOCATION_CONTEXT,
        COMBINED
    }
    
    enum class PatternStatus {
        DETECTED,
        LEARNING,
        STABLE,
        DECAYING,
        DISCARDED
    }
}
