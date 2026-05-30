package com.chotu.behavior.data.local

import androidx.room.TypeConverter
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.Event
import com.chotu.behavior.domain.model.Pattern
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime

/**
 * Room TypeConverters for Behavior Engine.
 * Handles all enum types and custom objects.
 */
class Converters {
    
    // ==================== Time Types ====================
    
    @TypeConverter
    fun fromInstant(value: Long?): Instant? {
        return value?.let { Instant.ofEpochMilli(it) }
    }
    
    @TypeConverter
    fun toInstant(instant: Instant?): Long? {
        return instant?.toEpochMilli()
    }
    
    @TypeConverter
    fun fromLocalTime(time: LocalTime?): String? {
        return time?.toString()
    }
    
    @TypeConverter
    fun toLocalTime(value: String?): LocalTime? {
        return value?.let { LocalTime.parse(it) }
    }
    
    // ==================== DayOfWeek ====================
    
    @TypeConverter
    fun fromDayOfWeek(day: DayOfWeek?): Int? {
        return day?.value
    }
    
    @TypeConverter
    fun toDayOfWeek(value: Int?): DayOfWeek? {
        return value?.let { DayOfWeek.of(it) }
    }
    
    // ==================== Event Enums ====================
    
    @TypeConverter
    fun fromEventType(type: Event.EventType?): String? {
        return type?.name
    }
    
    @TypeConverter
    fun toEventType(value: String?): Event.EventType? {
        return value?.let { Event.EventType.valueOf(it) }
    }
    
    @TypeConverter
    fun fromScreenState(state: Event.ScreenState?): String? {
        return state?.name
    }
    
    @TypeConverter
    fun toScreenState(value: String?): Event.ScreenState? {
        return value?.let { Event.ScreenState.valueOf(it) }
    }
    
    @TypeConverter
    fun fromLocationType(type: Event.LocationType?): String? {
        return type?.name
    }
    
    @TypeConverter
    fun toLocationType(value: String?): Event.LocationType? {
        return value?.let { Event.LocationType.valueOf(it) }
    }
    
    // ==================== AbstractedEvent Enums ====================
    
    @TypeConverter
    fun fromTimeSlot(slot: AbstractedEvent.TimeSlot?): String? {
        return slot?.name
    }
    
    @TypeConverter
    fun toTimeSlot(value: String?): AbstractedEvent.TimeSlot? {
        return value?.let { AbstractedEvent.TimeSlot.valueOf(it) }
    }
    
    @TypeConverter
    fun fromAppCategory(category: AbstractedEvent.AppCategory?): String? {
        return category?.name
    }
    
    @TypeConverter
    fun toAppCategory(value: String?): AbstractedEvent.AppCategory? {
        return value?.let { AbstractedEvent.AppCategory.valueOf(it) }
    }
    
    // ==================== Pattern Enums ====================
    
    @TypeConverter
    fun fromPatternType(type: Pattern.PatternType?): String? {
        return type?.name
    }
    
    @TypeConverter
    fun toPatternType(value: String?): Pattern.PatternType? {
        return value?.let { Pattern.PatternType.valueOf(it) }
    }
    
    @TypeConverter
    fun fromPatternStatus(status: Pattern.PatternStatus?): String? {
        return status?.name
    }
    
    @TypeConverter
    fun toPatternStatus(value: String?): Pattern.PatternStatus? {
        return value?.let { Pattern.PatternStatus.valueOf(it) }
    }
    
    // ==================== Confidence Level ====================
    
    @TypeConverter
    fun fromConfidenceLevel(level: com.chotu.behavior.domain.model.ConfidenceScore.ConfidenceLevel?): String? {
        return level?.name
    }
    
    @TypeConverter
    fun toConfidenceLevel(value: String?): com.chotu.behavior.domain.model.ConfidenceScore.ConfidenceLevel? {
        return value?.let { com.chotu.behavior.domain.model.ConfidenceScore.ConfidenceLevel.valueOf(it) }
    }
    
    // ==================== String Sets ====================
    
    @TypeConverter
    fun fromStringSet(set: Set<String>?): String? {
        return set?.joinToString(",")
    }
    
    @TypeConverter
    fun toStringSet(value: String?): Set<String>? {
        return value?.split(",")?.filter { it.isNotEmpty() }?.toSet()
    }
    
    // ==================== String Lists ====================
    
    @TypeConverter
    fun fromStringList(list: List<String>?): String? {
        return list?.joinToString("|")
    }
    
    @TypeConverter
    fun toStringList(value: String?): List<String>? {
        return value?.split("|")?.filter { it.isNotEmpty() }
    }
    
    // ==================== Map Types ====================
    
    @TypeConverter
    fun fromFloatMap(map: Map<String, Float>?): String? {
        if (map == null) return null
        return map.entries.joinToString(";") { "${it.key}=${it.value}" }
    }
    
    @TypeConverter
    fun toFloatMap(value: String?): Map<String, Float>? {
        if (value == null) return null
        return value.split(";")
            .filter { it.contains("=") }
            .associate { 
                val parts = it.split("=")
                parts[0] to parts[1].toFloat()
            }
    }
    
    @TypeConverter
    fun fromStringStringMap(map: Map<String, String>?): String? {
        if (map == null) return null
        return map.entries.joinToString(";") { "${it.key}=${it.value}" }
    }
    
    @TypeConverter
    fun toStringStringMap(value: String?): Map<String, String>? {
        if (value == null) return null
        return value.split(";")
            .filter { it.contains("=") }
            .associate { 
                val parts = it.split("=")
                parts[0] to parts.getOrElse(1) { "" }
            }
    }
}
