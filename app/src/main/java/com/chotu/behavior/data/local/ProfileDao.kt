package com.chotu.behavior.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * DAO for Profile operations.
 * Single profile per database.
 */
@Dao
interface ProfileDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: ProfileEntity)
    
    @Update
    suspend fun update(profile: ProfileEntity)
    
    @Query("SELECT * FROM profiles LIMIT 1")
    suspend fun get(): ProfileEntity?
    
    @Query("SELECT * FROM profiles LIMIT 1")
    fun getFlow(): Flow<ProfileEntity?>
    
    @Query("SELECT * FROM profiles LIMIT 1")
    fun getSync(): ProfileEntity?
    
    @Query("DELETE FROM profiles")
    suspend fun delete()
    
    @Query("UPDATE profiles SET observationDays = observationDays + 1, lastUpdated = :timestamp WHERE id = :id")
    suspend fun incrementObservationDay(id: String, timestamp: Long)
    
    @Query("UPDATE profiles SET totalEventsProcessed = totalEventsProcessed + :count, lastUpdated = :timestamp WHERE id = :id")
    suspend fun incrementEventCount(id: String, count: Int, timestamp: Long)
    
    @Query("UPDATE profiles SET habitCount = :count, lastUpdated = :timestamp WHERE id = :id")
    suspend fun updateHabitCount(id: String, count: Int, timestamp: Long)
    
    @Query("UPDATE profiles SET explorationRate = :rate, lastUpdated = :timestamp WHERE id = :id")
    suspend fun updateExplorationRate(id: String, rate: Float, timestamp: Long)
    
    @Query("UPDATE profiles SET contextWeightsJson = :weightsJson, lastUpdated = :timestamp WHERE id = :id")
    suspend fun updateContextWeights(id: String, weightsJson: String, timestamp: Long)
    
    @Query("UPDATE profiles SET consentBehaviorTracking = :consent, consentLocationPredictions = :locationConsent, lastConsentUpdate = :timestamp, consentVersion = consentVersion + 1 WHERE id = :id")
    suspend fun updateConsent(id: String, consent: Boolean, locationConsent: Boolean, timestamp: Long)
    
    @Query("SELECT COUNT(*) FROM profiles")
    fun countAllSync(): Long
}
