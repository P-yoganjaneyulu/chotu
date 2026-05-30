package com.chotu.behavior.data.repository

import com.chotu.behavior.data.local.AbstractedEventEntity
import com.chotu.behavior.data.local.EventDao
import com.chotu.behavior.domain.model.AbstractedEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for Event data access.
 * Wraps EventDao with domain models.
 */
@Singleton
class EventRepository @Inject constructor(
    private val eventDao: EventDao
) {
    
    /**
     * Save abstracted event to database.
     */
    suspend fun saveAbstractedEvent(event: AbstractedEvent) {
        val entity = AbstractedEventEntity.fromAbstractedEvent(event)
        eventDao.insert(entity)
    }
    
    /**
     * Save multiple abstracted events.
     */
    suspend fun saveAbstractedEvents(events: List<AbstractedEvent>) {
        val entities = events.map { AbstractedEventEntity.fromAbstractedEvent(it) }
        eventDao.insertAll(entities)
    }
    
    /**
     * Get events since a time instant.
     */
    fun getEventsSince(since: Instant): Flow<List<AbstractedEvent>> {
        return eventDao.getByTimeRange(since.toEpochMilli())
            .map { entities -> entities.map { it.toAbstractedEvent() } }
    }
    
    /**
     * Get recent events (last N hours).
     */
    suspend fun getRecentEvents(hours: Int): List<AbstractedEvent> {
        val since = Instant.now().minusSeconds(hours * 3600L.toLong())
        return eventDao.getRecentEvents(since.toEpochMilli(), 1000)
            .map { it.toAbstractedEvent() }
    }
    
    /**
     * Get last N events.
     */
    suspend fun getLastNEvents(n: Int): List<AbstractedEvent> {
        return eventDao.getLastNEvents(n).map { it.toAbstractedEvent() }
    }
    
    /**
     * Delete expired events (past TTL).
     */
    suspend fun deleteExpiredEvents(): Int {
        val now = Instant.now().toEpochMilli()
        return eventDao.deleteExpired(now)
    }
    
    /**
     * Count events since a time instant.
     */
    suspend fun countSince(since: Instant): Int {
        return eventDao.countSince(since.toEpochMilli())
    }
    
    /**
     * Count today's events.
     */
    suspend fun countTodayEvents(): Int {
        val now = Instant.now()
        val zone = java.time.ZoneId.systemDefault()
        val localDate = now.atZone(zone).toLocalDate()
        val startOfDay = localDate.atStartOfDay(zone).toInstant()
        return eventDao.countSince(startOfDay.toEpochMilli())
    }
    
    /**
     * Get last event for a package.
     */
    suspend fun getLastByPackage(packageHash: String): AbstractedEvent? {
        return eventDao.getLastByPackage(packageHash)?.toAbstractedEvent()
    }
    
    /**
     * Delete all events.
     */
    suspend fun deleteAllEvents() {
        eventDao.deleteAll()
    }
}
