package com.chotu.behavior.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import java.time.Instant
import java.time.LocalTime

/**
 * Room entity for AbstractedEvent.
 * Only hashed/encrypted identifiers are stored.
 */
@Entity(
    tableName = "abstracted_events",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["expiresAt"]),
        Index(value = ["sourcePackageHash"]),
        Index(value = ["timeSlot"])
    ]
)
data class AbstractedEventEntity(
    @PrimaryKey
    val id: String,
    val eventType: Event.EventType,
    val timestamp: Instant,
    
    // Hashed identifiers
    val sourcePackageHash: String,
    val sourceNameEncrypted: String,
    
    // Temporal features
    val dayOfWeek: Int,
    val timeSlot: AbstractedEvent.TimeSlot,
    val relativeDayIndex: Int,
    
    // Context
    val locationType: Event.LocationType,
    val previousSourcePackageHash: String?,
    
    // Metadata
    val appCategory: AbstractedEvent.AppCategory,
    val isUserInitiated: Boolean,
    
    // TTL
    val expiresAt: Instant,
    val createdAt: Instant = Instant.now()
) {
    fun toAbstractedEvent(): AbstractedEvent {
        return AbstractedEvent(
            id = id,
            eventType = eventType,
            timestamp = timestamp,
            sourcePackageHash = sourcePackageHash,
            sourceNameEncrypted = sourceNameEncrypted,
            dayOfWeek = java.time.DayOfWeek.of(dayOfWeek),
            timeSlot = timeSlot,
            relativeDayIndex = relativeDayIndex,
            locationType = locationType,
            previousSourcePackageHash = previousSourcePackageHash,
            appCategory = appCategory,
            isUserInitiated = isUserInitiated,
            expiresAt = expiresAt
        )
    }
    
    companion object {
        fun fromAbstractedEvent(event: AbstractedEvent): AbstractedEventEntity {
            return AbstractedEventEntity(
                id = event.id,
                eventType = event.eventType,
                timestamp = event.timestamp,
                sourcePackageHash = event.sourcePackageHash,
                sourceNameEncrypted = event.sourceNameEncrypted,
                dayOfWeek = event.dayOfWeek.value,
                timeSlot = event.timeSlot,
                relativeDayIndex = event.relativeDayIndex,
                locationType = event.locationType,
                previousSourcePackageHash = event.previousSourcePackageHash,
                appCategory = event.appCategory,
                isUserInitiated = event.isUserInitiated,
                expiresAt = event.expiresAt
            )
        }
    }
}
