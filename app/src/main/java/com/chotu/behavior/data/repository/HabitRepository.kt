package com.chotu.behavior.data.repository

import com.chotu.behavior.data.local.HabitDao
import com.chotu.behavior.data.local.HabitEntity
import com.chotu.behavior.domain.model.AbstractedEvent
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for Habit data access.
 * Wraps HabitDao with domain models.
 */
@Singleton
class HabitRepository @Inject constructor(
    private val habitDao: HabitDao
) {
    
    /**
     * Save a habit.
     */
    suspend fun saveHabit(habit: Habit) {
        val entity = HabitEntity.fromHabit(habit)
        habitDao.insert(entity)
    }
    
    /**
     * Save multiple habits.
     */
    suspend fun saveHabits(habits: List<Habit>) {
        val entities = habits.map { HabitEntity.fromHabit(it) }
        habitDao.insertAll(entities)
    }
    
    /**
     * Update a habit.
     */
    suspend fun updateHabit(habit: Habit) {
        val entity = HabitEntity.fromHabit(habit)
        habitDao.update(entity)
    }
    
    /**
     * Update multiple habits.
     */
    suspend fun updateHabits(habits: List<Habit>) {
        val entities = habits.map { HabitEntity.fromHabit(it) }
        habitDao.updateAll(entities)
    }
    
    /**
     * Get habit by ID.
     */
    suspend fun getHabitById(id: String): Habit? {
        return habitDao.getById(id)?.toHabit()
    }
    
    /**
     * Get top habits by confidence.
     */
    fun getTopHabitsFlow(limit: Int = 20): Flow<List<Habit>> {
        return habitDao.getTopByConfidence(limit)
            .map { entities -> entities.map { it.toHabit() } }
    }
    
    /**
     * Get top 20 habits by confidence.
     */
    suspend fun getTop20Habits(): List<Habit> {
        return habitDao.getTop20ByConfidence().map { it.toHabit() }
    }
    
    /**
     * Get habits by time slot.
     */
    suspend fun getHabitsByTimeSlot(slot: AbstractedEvent.TimeSlot): List<Habit> {
        val (startHour, endHour) = when (slot) {
            AbstractedEvent.TimeSlot.EARLY_MORNING -> 5 to 7
            AbstractedEvent.TimeSlot.MORNING -> 7 to 9
            AbstractedEvent.TimeSlot.LATE_MORNING -> 9 to 12
            AbstractedEvent.TimeSlot.MIDDAY -> 12 to 14
            AbstractedEvent.TimeSlot.AFTERNOON -> 14 to 17
            AbstractedEvent.TimeSlot.EVENING -> 17 to 20
            AbstractedEvent.TimeSlot.NIGHT -> 20 to 23
            AbstractedEvent.TimeSlot.LATE_NIGHT -> 23 to 5
        }
        
        val startTime = String.format("%02d:00", startHour)
        val endTime = String.format("%02d:00", endHour)
        
        // Handle LATE_NIGHT (23:00-05:00) wrap-around case
        if (slot == AbstractedEvent.TimeSlot.LATE_NIGHT) {
            // For LATE_NIGHT, query for hours >= 23 OR hours < 5
            val lateNightHabits = habitDao.getByTimeSlot("23:00", "23:59")
            val earlyMorningHabits = habitDao.getByTimeSlot("00:00", "05:00")
            return (lateNightHabits + earlyMorningHabits).map { it.toHabit() }
        }
        
        return habitDao.getByTimeSlot(startTime, endTime).map { it.toHabit() }
    }
    
    /**
     * Get habits by day of week.
     */
    suspend fun getHabitsByDayOfWeek(dayIndex: Int): List<Habit> {
        val mask = 1 shl (dayIndex - 1)  // 1-indexed day
        return habitDao.getByDayOfWeek(mask).map { it.toHabit() }
    }
    
    /**
     * Get habit by trigger (source pattern).
     */
    suspend fun getHabitsByTrigger(patternId: String): Habit? {
        return habitDao.getByTrigger(patternId)?.toHabit()
    }
    
    /**
     * Update habit confidence.
     */
    suspend fun updateHabitConfidence(
        id: String,
        confidence: ConfidenceScore
    ) {
        habitDao.updateConfidence(
            id = id,
            bayesian = confidence.bayesian,
            alpha = confidence.alpha,
            beta = confidence.beta,
            sampleSize = confidence.effectiveSampleSize
        )
    }
    
    /**
     * Record habit trigger.
     */
    suspend fun recordHabitTrigger(id: String) {
        habitDao.recordTrigger(id, Instant.now().toEpochMilli())
    }
    
    /**
     * Record habit acceptance.
     */
    suspend fun recordHabitAcceptance(id: String) {
        habitDao.recordAcceptance(id)
    }
    
    /**
     * Record habit rejection.
     */
    suspend fun recordHabitRejection(id: String) {
        habitDao.recordRejection(id)
    }
    
    /**
     * Update habit weight.
     */
    suspend fun updateHabitWeight(id: String, weight: Float) {
        habitDao.updateWeight(id, weight, Instant.now().toEpochMilli())
    }
    
    /**
     * Update habit decay factor.
     */
    suspend fun updateHabitDecay(id: String, decay: Float) {
        habitDao.updateDecay(id, decay)
    }
    
    /**
     * Delete a habit.
     */
    suspend fun deleteHabit(id: String) {
        habitDao.delete(id)
    }
    
    /**
     * Delete all habits.
     */
    suspend fun deleteAllHabits() {
        habitDao.deleteAll()
    }
    
    /**
     * Get habit count.
     */
    suspend fun getHabitCount(): Int {
        return habitDao.getHabitCount()
    }
}
