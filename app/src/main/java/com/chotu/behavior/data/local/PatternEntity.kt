package com.chotu.behavior.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Pattern
import java.time.Instant
import java.time.LocalTime

/**
 * Room entity for Pattern.
 * Pre-confidence scoring pattern entity.
 */
@Entity(
    tableName = "patterns",
    indices = [
        Index(value = ["patternType"]),
        Index(value = ["status"]),
        Index(value = ["confidenceRaw"]),
        Index(value = ["lastSeenAt"])
    ]
)
data class PatternEntity(
    @PrimaryKey
    val id: String,
    val patternType: Pattern.PatternType,
    val confidenceRaw: Float,
    
    // Temporal specifics
    val timeSlot: AbstractedEvent.TimeSlot?,
    val dayOfWeekMask: Int,
    val averageTime: LocalTime?,
    val timeStdDevMinutes: Int?,
    val circularConfidence: Float?,
    
    // Sequence specifics
    val eventSequence: String,  // JSON array of hashes
    val sequenceLength: Int,
    val support: Int,
    val supportThreshold: Int,
    
    // Cluster specifics
    val clusterId: String?,
    val centroidHash: String?,
    val distanceToCentroid: Float?,
    
    // Feature importance
    val featureImportance: String,  // JSON map
    
    // Source data
    val involvedPackageHashes: String,  // Comma-separated
    val involvedAppCategories: String,   // Comma-separated
    
    // Temporal metadata
    val firstSeenAt: Instant,
    val lastSeenAt: Instant,
    val observationCount: Int,
    val decayFactor: Float,
    
    // Status
    val status: Pattern.PatternStatus
) {
    fun toPattern(): Pattern {
        return Pattern(
            id = id,
            patternType = patternType,
            confidenceRaw = confidenceRaw,
            timeSlot = timeSlot,
            dayOfWeekMask = dayOfWeekMask,
            averageTime = averageTime,
            timeStdDevMinutes = timeStdDevMinutes,
            circularConfidence = circularConfidence,
            eventSequence = eventSequence.split("|").filter { it.isNotEmpty() },
            sequenceLength = sequenceLength,
            support = support,
            supportThreshold = supportThreshold,
            clusterId = clusterId,
            centroidHash = centroidHash,
            distanceToCentroid = distanceToCentroid,
            featureImportance = parseFeatureImportance(featureImportance),
            involvedPackageHashes = involvedPackageHashes.split(",").filter { it.isNotEmpty() }.toSet(),
            involvedAppCategories = involvedAppCategories.split(",")
                .filter { it.isNotEmpty() }
                .mapNotNull { 
                    try { AbstractedEvent.AppCategory.valueOf(it) } 
                    catch (e: Exception) { null }
                }.toSet(),
            firstSeenAt = firstSeenAt,
            lastSeenAt = lastSeenAt,
            observationCount = observationCount,
            decayFactor = decayFactor,
            status = status
        )
    }
    
    companion object {
        fun fromPattern(pattern: Pattern): PatternEntity {
            return PatternEntity(
                id = pattern.id,
                patternType = pattern.patternType,
                confidenceRaw = pattern.confidenceRaw,
                timeSlot = pattern.timeSlot,
                dayOfWeekMask = pattern.dayOfWeekMask,
                averageTime = pattern.averageTime,
                timeStdDevMinutes = pattern.timeStdDevMinutes,
                circularConfidence = pattern.circularConfidence,
                eventSequence = pattern.eventSequence.joinToString("|"),
                sequenceLength = pattern.sequenceLength,
                support = pattern.support,
                supportThreshold = pattern.supportThreshold,
                clusterId = pattern.clusterId,
                centroidHash = pattern.centroidHash,
                distanceToCentroid = pattern.distanceToCentroid,
                featureImportance = serializeFeatureImportance(pattern.featureImportance),
                involvedPackageHashes = pattern.involvedPackageHashes.joinToString(","),
                involvedAppCategories = pattern.involvedAppCategories.joinToString(",") { it.name },
                firstSeenAt = pattern.firstSeenAt,
                lastSeenAt = pattern.lastSeenAt,
                observationCount = pattern.observationCount,
                decayFactor = pattern.decayFactor,
                status = pattern.status
            )
        }
        
        private fun parseFeatureImportance(json: String): Map<String, Float> {
            if (json.isEmpty()) return emptyMap()
            return json.split(";")
                .filter { it.contains("=") }
                .associate { 
                    val parts = it.split("=", limit = 2)
                    parts[0] to parts.getOrElse(1) { "0" }.toFloat()
                }
        }
        
        private fun serializeFeatureImportance(map: Map<String, Float>): String {
            return map.entries.joinToString(";") { "${it.key}=${it.value}" }
        }
    }
}
