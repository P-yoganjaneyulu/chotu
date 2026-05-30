package com.chotu.behavior.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.chotu.behavior.domain.model.Event
import kotlinx.coroutines.flow.Flow

/**
 * DAO for AbstractedEvent operations.
 */
@Dao
interface EventDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: AbstractedEventEntity)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<AbstractedEventEntity>)
    
    @Query("SELECT * FROM abstracted_events WHERE timestamp >= :startTime ORDER BY timestamp DESC")
    fun getByTimeRange(startTime: Long): Flow<List<AbstractedEventEntity>>
    
    @Query("SELECT * FROM abstracted_events WHERE timestamp >= :startTime ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentEvents(startTime: Long, limit: Int): List<AbstractedEventEntity>
    
    @Query("SELECT * FROM abstracted_events ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getLastNEvents(limit: Int): List<AbstractedEventEntity>
    
    @Query("DELETE FROM abstracted_events WHERE expiresAt < :now")
    suspend fun deleteExpired(now: Long): Int
    
    @Query("DELETE FROM abstracted_events WHERE expiresAt < :now")
    fun deleteExpiredSync(now: Long): Int
    
    @Query("SELECT COUNT(*) FROM abstracted_events WHERE eventType = :eventType AND timestamp >= :since")
    suspend fun countByType(eventType: Event.EventType, since: Long): Int
    
    @Query("SELECT COUNT(*) FROM abstracted_events")
    fun countAllSync(): Long
    
    @Query("SELECT COUNT(*) FROM abstracted_events WHERE timestamp >= :since")
    suspend fun countSince(since: Long): Int
    
    @Query("SELECT * FROM abstracted_events WHERE sourcePackageHash = :packageHash ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLastByPackage(packageHash: String): AbstractedEventEntity?
    
    @Query("DELETE FROM abstracted_events")
    suspend fun deleteAll()
}
