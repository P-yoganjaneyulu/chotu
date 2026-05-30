package com.chotu.behavior.data.repository

import com.chotu.behavior.data.local.ProfileDao
import com.chotu.behavior.data.local.ProfileEntity
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.BehaviorProfile
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.Pattern
import com.chotu.behavior.domain.model.Sequence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for BehaviorProfile data access.
 * Singleton profile per database.
 */
@Singleton
class ProfileRepository @Inject constructor(
    private val profileDao: ProfileDao
) {
    
    /**
     * Get current profile.
     */
    suspend fun getProfile(): BehaviorProfile? {
        return profileDao.get()?.toBehaviorProfile()
    }
    
    /**
     * Get profile as Flow for reactive updates.
     */
    fun getProfileFlow(): Flow<BehaviorProfile?> {
        return profileDao.getFlow().map { it?.toBehaviorProfile() }
    }
    
    /**
     * Get current profile synchronously (for DPDP operations).
     */
    fun getProfileSync(): BehaviorProfile? {
        return profileDao.getSync()?.toBehaviorProfile()
    }
    
    /**
     * Upsert profile (insert or update).
     */
    suspend fun upsertProfile(profile: BehaviorProfile) {
        val entity = fromBehaviorProfile(profile)
        profileDao.insert(entity)
    }
    
    /**
     * Update profile.
     */
    suspend fun updateProfile(profile: BehaviorProfile) {
        val entity = fromBehaviorProfile(profile)
        profileDao.update(entity)
    }
    
    /**
     * Delete profile.
     */
    suspend fun deleteProfile() {
        profileDao.delete()
    }
    
    /**
     * Increment observation day.
     */
    suspend fun incrementObservationDay() {
        val profile = profileDao.get() ?: return
        profileDao.incrementObservationDay(
            profile.id,
            Instant.now().toEpochMilli()
        )
    }
    
    /**
     * Increment event count.
     */
    suspend fun incrementEventCount(count: Int) {
        val profile = profileDao.get() ?: return
        profileDao.incrementEventCount(
            profile.id,
            count,
            Instant.now().toEpochMilli()
        )
    }
    
    /**
     * Update habit count.
     */
    suspend fun updateHabitCount(count: Int) {
        val profile = profileDao.get() ?: return
        profileDao.updateHabitCount(
            profile.id,
            count,
            Instant.now().toEpochMilli()
        )
    }
    
    /**
     * Update exploration rate.
     */
    suspend fun updateExplorationRate(rate: Float) {
        val profile = profileDao.get() ?: return
        profileDao.updateExplorationRate(
            profile.id,
            rate,
            Instant.now().toEpochMilli()
        )
    }
    
    /**
     * Update context weights.
     */
    suspend fun updateContextWeights(weights: Map<BehaviorProfile.ContextType, BehaviorProfile.ContextWeightSet>) {
        val profile = profileDao.get() ?: return
        val weightsJson = serializeContextWeights(weights)
        profileDao.updateContextWeights(
            profile.id,
            weightsJson,
            Instant.now().toEpochMilli()
        )
    }
    
    /**
     * Update consent.
     */
    suspend fun updateConsent(behaviorTracking: Boolean, locationBased: Boolean) {
        val profile = profileDao.get() ?: return
        profileDao.updateConsent(
            profile.id,
            behaviorTracking,
            locationBased,
            Instant.now().toEpochMilli()
        )
    }
    
    private fun ProfileEntity.toBehaviorProfile(): BehaviorProfile {
        return BehaviorProfile(
            id = id,
            userId = userId,
            encryptedDisplayName = encryptedDisplayName,
            primaryLanguage = primaryLanguage,
            wakeTime = wakeTime,
            sleepTime = sleepTime,
            habits = deserializeHabits(habitsJson),
            sequences = deserializeSequences(sequencesJson),
            appUsageRankings = deserializeAppRankings(appUsageRankingsJson),
            timeSlotPreferences = deserializeTimeSlotPreferences(timeSlotPreferencesJson),
            contextWeights = deserializeContextWeights(contextWeightsJson),
            explorationRate = explorationRate,
            lastWeightUpdate = Instant.ofEpochMilli(lastWeightUpdate),
            clusterModelPath = clusterModelPath,
            knnModelPath = knnModelPath,
            consentLedger = BehaviorProfile.ConsentLedger(
                behaviorTrackingConsent = consentBehaviorTracking,
                learningFromAcceptances = consentLearningAcceptances,
                learningFromRejections = consentLearningRejections,
                locationBasedPredictions = consentLocationPredictions,
                appUsagePatterns = consentAppUsage,
                notificationPatterns = consentNotificationPatterns,
                consentGivenAt = consentGivenAt,
                lastConsentUpdate = lastConsentUpdate,
                consentVersion = consentVersion,
                dataExportRequestedAt = dataExportRequestedAt,
                dataDeletionRequestedAt = dataDeletionRequestedAt,
                pendingDeletionAt = pendingDeletionAt
            ),
            profileCreatedAt = profileCreatedAt,
            lastUpdated = lastUpdated,
            observationDays = observationDays,
            totalEventsProcessed = totalEventsProcessed
        )
    }
    
    private fun fromBehaviorProfile(profile: BehaviorProfile): ProfileEntity {
        return ProfileEntity(
            id = profile.id,
            userId = profile.userId,
            encryptedDisplayName = profile.encryptedDisplayName,
            primaryLanguage = profile.primaryLanguage,
            wakeTime = profile.wakeTime,
            sleepTime = profile.sleepTime,
            habitsJson = serializeHabits(profile.habits),
            sequencesJson = serializeSequences(profile.sequences),
            appUsageRankingsJson = serializeAppRankings(profile.appUsageRankings),
            timeSlotPreferencesJson = serializeTimeSlotPreferences(profile.timeSlotPreferences),
            contextWeightsJson = serializeContextWeights(profile.contextWeights),
            explorationRate = profile.explorationRate,
            lastWeightUpdate = profile.lastWeightUpdate.toEpochMilli(),
            clusterModelPath = profile.clusterModelPath,
            knnModelPath = profile.knnModelPath,
            consentBehaviorTracking = profile.consentLedger.behaviorTrackingConsent,
            consentLearningAcceptances = profile.consentLedger.learningFromAcceptances,
            consentLearningRejections = profile.consentLedger.learningFromRejections,
            consentLocationPredictions = profile.consentLedger.locationBasedPredictions,
            consentAppUsage = profile.consentLedger.appUsagePatterns,
            consentNotificationPatterns = profile.consentLedger.notificationPatterns,
            consentGivenAt = profile.consentLedger.consentGivenAt,
            lastConsentUpdate = profile.consentLedger.lastConsentUpdate,
            consentVersion = profile.consentLedger.consentVersion,
            dataExportRequestedAt = profile.consentLedger.dataExportRequestedAt,
            dataDeletionRequestedAt = profile.consentLedger.dataDeletionRequestedAt,
            pendingDeletionAt = profile.consentLedger.pendingDeletionAt,
            profileCreatedAt = profile.profileCreatedAt,
            lastUpdated = profile.lastUpdated,
            observationDays = profile.observationDays,
            totalEventsProcessed = profile.totalEventsProcessed,
            habitCount = profile.habits.size
        )
    }
    
    private fun serializeHabits(habits: Map<String, Habit>): String {
        return JSONObject().apply {
            habits.forEach { (id, habit) ->
                put(id, JSONObject().apply {
                    put("id", habit.id)
                    put("patternType", habit.patternType.name)
                    put("typicalTime", habit.typicalTime.toString())
                    put("weight", habit.weight)
                })
            }
        }.toString()
    }
    
    private fun deserializeHabits(json: String): Map<String, Habit> {
        if (json.isEmpty()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val result = mutableMapOf<String, Habit>()
            obj.keys().forEach { key ->
                val habitObj = obj.getJSONObject(key)
                result[key] = Habit(
                    id = habitObj.getString("id"),
                    sourcePatternId = habitObj.optString("sourcePatternId", ""),
                    patternType = try { 
                        Pattern.PatternType.valueOf(habitObj.getString("patternType")) 
                    } catch (e: Exception) { 
                        Pattern.PatternType.TIME_OF_DAY 
                    },
                    typicalTime = try { 
                        LocalTime.parse(habitObj.getString("typicalTime")) 
                    } catch (e: Exception) { 
                        LocalTime.NOON 
                    },
                    timeConfidence = habitObj.optDouble("timeConfidence", 0.5).toFloat(),
                    dayOfWeekMask = habitObj.optInt("dayOfWeekMask", 127),
                    predictedAction = Habit.PredictedAction(
                        actionType = Habit.PredictedAction.ActionType.NONE
                    ),
                    confidenceScore = ConfidenceScore(
                        raw = 0.5f, bayesian = 0.5f,
                        confidenceLevel = ConfidenceScore.ConfidenceLevel.MEDIUM
                    ),
                    promotionTimestamp = Instant.now(),
                    weight = habitObj.optDouble("weight", 0.5).toFloat(),
                    weightLastUpdated = Instant.now(),
                    currentDecayFactor = 1.0f
                )
            }
            result
        } catch (e: Exception) {
            emptyMap()
        }
    }
    
    private fun serializeSequences(sequences: Map<String, Sequence>): String = "{}"
    private fun deserializeSequences(json: String): Map<String, Sequence> = emptyMap()
    
    private fun serializeAppRankings(rankings: Map<AbstractedEvent.AppCategory, Float>): String {
        return JSONObject().apply {
            rankings.forEach { (cat, score) ->
                put(cat.name, score.toDouble())
            }
        }.toString()
    }
    
    private fun deserializeAppRankings(json: String): Map<AbstractedEvent.AppCategory, Float> {
        if (json.isEmpty()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val result = mutableMapOf<AbstractedEvent.AppCategory, Float>()
            obj.keys().forEach { key ->
                try {
                    val cat = AbstractedEvent.AppCategory.valueOf(key)
                    result[cat] = obj.getDouble(key).toFloat()
                } catch (e: Exception) { /* Skip invalid */ }
            }
            result
        } catch (e: Exception) {
            emptyMap()
        }
    }
    
    private fun serializeTimeSlotPreferences(prefs: Map<AbstractedEvent.TimeSlot, Float>): String {
        return JSONObject().apply {
            prefs.forEach { (slot, pref) ->
                put(slot.name, pref.toDouble())
            }
        }.toString()
    }
    
    private fun deserializeTimeSlotPreferences(json: String): Map<AbstractedEvent.TimeSlot, Float> {
        if (json.isEmpty()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val result = mutableMapOf<AbstractedEvent.TimeSlot, Float>()
            obj.keys().forEach { key ->
                try {
                    val slot = AbstractedEvent.TimeSlot.valueOf(key)
                    result[slot] = obj.getDouble(key).toFloat()
                } catch (e: Exception) { /* Skip invalid */ }
            }
            result
        } catch (e: Exception) {
            emptyMap()
        }
    }
    
    private fun serializeContextWeights(weights: Map<BehaviorProfile.ContextType, BehaviorProfile.ContextWeightSet>): String {
        return JSONObject().apply {
            weights.forEach { (type, set) ->
                put(type.name, JSONObject().apply {
                    put("observationCount", set.observationCount)
                    put("explorationRate", set.explorationRate.toDouble())
                    put("lastUpdated", set.lastUpdated.toString())
                    put("weights", JSONObject().apply {
                        set.weights.forEach { (k, v) -> put(k, v.toDouble()) }
                    })
                })
            }
        }.toString()
    }
    
    private fun deserializeContextWeights(json: String): Map<BehaviorProfile.ContextType, BehaviorProfile.ContextWeightSet> {
        if (json.isEmpty()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val result = mutableMapOf<BehaviorProfile.ContextType, BehaviorProfile.ContextWeightSet>()
            obj.keys().forEach { key ->
                try {
                    val type = BehaviorProfile.ContextType.valueOf(key)
                    val typeObj = obj.getJSONObject(key)
                    val weightsObj = typeObj.getJSONObject("weights")
                    val weights = mutableMapOf<String, Float>()
                    weightsObj.keys().forEach { wKey ->
                        weights[wKey] = weightsObj.getDouble(wKey).toFloat()
                    }
                    result[type] = BehaviorProfile.ContextWeightSet(
                        weights = weights,
                        lastUpdated = try { 
                            Instant.parse(typeObj.getString("lastUpdated")) 
                        } catch (e: Exception) { 
                            Instant.now() 
                        },
                        observationCount = typeObj.optInt("observationCount", 0),
                        explorationRate = typeObj.optDouble("explorationRate", 0.3).toFloat()
                    )
                } catch (e: Exception) { /* Skip invalid */ }
            }
            result
        } catch (e: Exception) {
            emptyMap()
        }
    }
}
