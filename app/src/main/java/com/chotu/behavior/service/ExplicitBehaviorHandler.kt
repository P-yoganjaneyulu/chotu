package com.chotu.behavior.service

import com.chotu.behavior.data.repository.HabitRepository
import com.chotu.behavior.domain.model.ConfidenceScore
import com.chotu.behavior.domain.model.Habit
import com.chotu.behavior.domain.model.Pattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles explicit behavioral instructions from voice commands.
 * Tier 1 instant learning - bypasses all thresholds.
 * 
 * Recognized patterns:
 * - "always do X when Y"
 * - "remember that I..."
 * - "every time I open X"
 * - "set X to Y when Z"
 * - "stop doing X"
 * - "change X to Y"
 * - "forget about X"
 */
@Singleton
class ExplicitBehaviorHandler @Inject constructor(
    private val habitRepository: HabitRepository
) {
    
    companion object {
        private val ALWAYS_PATTERN = Regex(
            """always\s+(do|open|launch|show|notify)\s+(.+?)(?:\s+when\s+|\s+if\s+|\s+before\s+|\s+after\s+)(.+)""",
            RegexOption.IGNORE_CASE
        )
        private val REMEMBER_PATTERN = Regex(
            """remember\s+that\s+(?:I\s+)?(.+)""",
            RegexOption.IGNORE_CASE
        )
        private val EVERY_TIME_PATTERN = Regex(
            """every\s+time\s+(?:I\s+)?(?:open|launch|use)\s+(.+)""",
            RegexOption.IGNORE_CASE
        )
        private val SET_PATTERN = Regex(
            """set\s+(.+?)\s+to\s+(.+?)(?:\s+when\s+|\s+if\s+|$)""",
            RegexOption.IGNORE_CASE
        )
        private val STOP_PATTERN = Regex(
            """stop\s+(?:doing\s+)?(.+)""",
            RegexOption.IGNORE_CASE
        )
        private val CHANGE_PATTERN = Regex(
            """change\s+(.+?)\s+to\s+(.+)""",
            RegexOption.IGNORE_CASE
        )
        private val FORGET_PATTERN = Regex(
            """forget\s+(?:about\s+)?(?:the\s+)?(.+)""",
            RegexOption.IGNORE_CASE
        )
    }
    
    /**
     * Handle an explicit behavioral instruction.
     * @param command The voice command to process
     * @return true if this was a behavioral instruction and was handled, false otherwise
     */
    suspend fun handleExplicitInstruction(command: String): Boolean = withContext(Dispatchers.IO) {
        val lowerCommand = command.lowercase().trim()
        
        when {
            // "always do X when Y" - create new habit
            ALWAYS_PATTERN.containsMatchIn(lowerCommand) -> {
                parseAlwaysCommand(command)?.let { habit ->
                    habitRepository.saveHabit(habit)
                    return@withContext true
                }
            }
            
            // "remember that I..." - create memory-based habit
            REMEMBER_PATTERN.containsMatchIn(lowerCommand) -> {
                parseRememberCommand(command)?.let { habit ->
                    habitRepository.saveHabit(habit)
                    return@withContext true
                }
            }
            
            // "every time I open X" - create trigger-based habit
            EVERY_TIME_PATTERN.containsMatchIn(lowerCommand) -> {
                parseEveryTimeCommand(command)?.let { habit ->
                    habitRepository.saveHabit(habit)
                    return@withContext true
                }
            }
            
            // "set X to Y when Z" - create conditional habit
            SET_PATTERN.containsMatchIn(lowerCommand) -> {
                parseSetCommand(command)?.let { habit ->
                    habitRepository.saveHabit(habit)
                    return@withContext true
                }
            }
            
            // "stop doing X" - deactivate existing habit
            STOP_PATTERN.containsMatchIn(lowerCommand) -> {
                handleStopCommand(lowerCommand)
                return@withContext true
            }
            
            // "change X to Y" - update existing habit
            CHANGE_PATTERN.containsMatchIn(lowerCommand) -> {
                handleChangeCommand(command)
                return@withContext true
            }
            
            // "forget about X" - delete habit
            FORGET_PATTERN.containsMatchIn(lowerCommand) -> {
                handleForgetCommand(lowerCommand)
                return@withContext true
            }
        }
        
        false
    }
    
    /**
     * Parse "always do X when Y" pattern.
     */
    private fun parseAlwaysCommand(command: String): Habit? {
        val match = ALWAYS_PATTERN.find(command) ?: return null
        val action = match.groupValues[1].lowercase()
        val actionTarget = match.groupValues[2].trim()
        val trigger = match.groupValues[3].trim()
        
        return createHabitFromParts(
            trigger = trigger,
            actionType = mapActionVerb(action),
            actionTarget = actionTarget,
            source = "always_command"
        )
    }
    
    /**
     * Parse "remember that I..." pattern.
     */
    private fun parseRememberCommand(command: String): Habit? {
        val match = REMEMBER_PATTERN.find(command) ?: return null
        val content = match.groupValues[1].trim()
        
        // Parse "remember that I [action]" format
        val actionMatch = Regex("""(.+?)\s+(?:at|in|during)\s+(.+)""").find(content)
        return if (actionMatch != null) {
            createHabitFromParts(
                trigger = actionMatch.groupValues[2].trim(),
                actionType = Habit.PredictedAction.ActionType.PROVIDE_CONTEXTUAL_CARD,
                actionTarget = actionMatch.groupValues[1].trim(),
                source = "remember_command"
            )
        } else {
            createHabitFromParts(
                trigger = "any",
                actionType = Habit.PredictedAction.ActionType.SUGGEST_VOICE_COMMAND,
                actionTarget = content,
                source = "remember_command"
            )
        }
    }
    
    /**
     * Parse "every time I open X" pattern.
     */
    private fun parseEveryTimeCommand(command: String): Habit? {
        val match = EVERY_TIME_PATTERN.find(command) ?: return null
        val appName = match.groupValues[1].trim()
        
        return createHabitFromParts(
            trigger = "app_launch:$appName",
            actionType = Habit.PredictedAction.ActionType.OPEN_APP,
            actionTarget = appName,
            source = "every_time_command"
        )
    }
    
    /**
     * Parse "set X to Y when Z" pattern.
     */
    private fun parseSetCommand(command: String): Habit? {
        val match = SET_PATTERN.find(command) ?: return null
        val item = match.groupValues[1].trim()
        val value = match.groupValues[2].trim()
        val condition = match.groupValues.getOrNull(3)?.trim() ?: "any"
        
        return createHabitFromParts(
            trigger = condition,
            actionType = Habit.PredictedAction.ActionType.SUGGEST_VOICE_COMMAND,
            actionTarget = "$item = $value",
            source = "set_command"
        )
    }
    
    /**
     * Handle "stop doing X" - find and deactivate related habits.
     */
    private suspend fun handleStopCommand(command: String): Boolean {
        val match = STOP_PATTERN.find(command) ?: return false
        val target = match.groupValues[1].trim()
        
        // Find habits matching this target
        val allHabits = habitRepository.getTop20Habits()
        val matchingHabits = allHabits.filter { habit ->
            habit.predictedAction.targetAppName?.contains(target, ignoreCase = true) == true ||
            habit.predictedAction.voiceCommand?.contains(target, ignoreCase = true) == true
        }
        
        // Deactivate matching habits (we don't delete, just mark as not explicitly learned)
        matchingHabits.forEach { habit ->
            habitRepository.updateHabit(
                habit.copy(
                    isExplicitlyLearned = false,
                    userAnnotations = habit.userAnnotations + mapOf("deactivated_by" to "stop_command")
                )
            )
        }
        
        return matchingHabits.isNotEmpty()
    }
    
    /**
     * Handle "change X to Y" - update existing habit.
     */
    private suspend fun handleChangeCommand(command: String): Boolean {
        val match = CHANGE_PATTERN.find(command) ?: return false
        val oldValue = match.groupValues[1].trim()
        val newValue = match.groupValues[2].trim()
        
        // Find habits matching the old value
        val allHabits = habitRepository.getTop20Habits()
        val matchingHabits = allHabits.filter { habit ->
            habit.predictedAction.targetAppName?.contains(oldValue, ignoreCase = true) == true ||
            habit.predictedAction.voiceCommand?.contains(oldValue, ignoreCase = true) == true
        }
        
        // Update matching habits with new value
        matchingHabits.forEach { habit ->
            habitRepository.updateHabit(
                habit.copy(
                    predictedAction = habit.predictedAction.copy(
                        targetAppName = habit.predictedAction.targetAppName?.replace(oldValue, newValue, ignoreCase = true)
                            ?: newValue,
                        voiceCommand = habit.predictedAction.voiceCommand?.replace(oldValue, newValue, ignoreCase = true)
                    ),
                    userAnnotations = habit.userAnnotations + mapOf(
                        "modified_by" to "change_command",
                        "previous_value" to oldValue
                    )
                )
            )
        }
        
        return matchingHabits.isNotEmpty()
    }
    
    /**
     * Handle "forget about X" - delete habit.
     */
    private suspend fun handleForgetCommand(command: String): Boolean {
        val match = FORGET_PATTERN.find(command) ?: return false
        val target = match.groupValues[1].trim()
        
        // Find habits matching this target
        val allHabits = habitRepository.getTop20Habits()
        val matchingHabits = allHabits.filter { habit ->
            habit.predictedAction.targetAppName?.contains(target, ignoreCase = true) == true ||
            habit.predictedAction.voiceCommand?.contains(target, ignoreCase = true) == true ||
            habit.userAnnotations.values.any { it.contains(target, ignoreCase = true) }
        }
        
        // Delete matching habits
        matchingHabits.forEach { habit ->
            habitRepository.deleteHabit(habit.id)
        }
        
        return matchingHabits.isNotEmpty()
    }
    
    /**
     * Create a habit from parsed parts.
     * Bypasses all thresholds - confidence is 1.0, source is EXPLICIT.
     */
    private fun createHabitFromParts(
        trigger: String,
        actionType: Habit.PredictedAction.ActionType,
        actionTarget: String,
        source: String
    ): Habit {
        val now = Instant.now()
        val currentTime = LocalTime.now()
        
        // Parse trigger into pattern components
        val (patternType, triggerContext) = parseTrigger(trigger)
        
        // Create day of week mask for all days
        val dayMask = (1..7).fold(0) { acc, day -> acc or (1 shl (day - 1)) }
        
        return Habit(
            id = UUID.randomUUID().toString(),
            sourcePatternId = "explicit_${now.toEpochMilli()}",
            patternType = patternType,
            typicalTime = currentTime,
            timeConfidence = 1.0f,
            dayOfWeekMask = dayMask,
            predictedAction = Habit.PredictedAction(
                actionType = actionType,
                targetAppName = actionTarget,
                voiceCommand = "$actionTarget (explicitly set)"
            ),
            confidenceScore = ConfidenceScore(
                raw = 1.0f,
                bayesian = 1.0f,
                prior = 1.0f,
                alpha = 100,
                beta = 0,
                effectiveSampleSize = 100,
                confidenceLevel = ConfidenceScore.ConfidenceLevel.HIGH
            ),
            promotionTimestamp = now,
            lastTriggeredAt = null,
            triggerCount = 0,
            acceptanceCount = 0,
            rejectionCount = 0,
            weight = 1.0f,
            weightLastUpdated = now,
            currentDecayFactor = 1.0f,
            decayHalfLifeDays = 30, // Longer half-life for explicit habits
            isExplicitlyLearned = true,
            userAnnotations = mapOf(
                "source" to source,
                "trigger" to trigger,
                "created_at" to now.toString()
            )
        )
    }
    
    /**
     * Parse trigger string into pattern type and context.
     */
    private fun parseTrigger(trigger: String): Pair<Pattern.PatternType, String> {
        return when {
            trigger.startsWith("app_launch:") -> 
                Pattern.PatternType.APP_SEQUENCE to trigger.removePrefix("app_launch:")
            trigger.startsWith("when ") || trigger.startsWith("if ") ->
                Pattern.PatternType.COMBINED to trigger
            trigger.contains("morning") || trigger.contains("evening") || 
            trigger.contains("afternoon") || trigger.contains("night") ->
                Pattern.PatternType.TIME_OF_DAY to trigger
            trigger.contains("monday") || trigger.contains("tuesday") ||
            trigger.contains("wednesday") || trigger.contains("thursday") ||
            trigger.contains("friday") || trigger.contains("saturday") ||
            trigger.contains("sunday") ->
                Pattern.PatternType.DAY_OF_WEEK to trigger
            trigger == "any" ->
                Pattern.PatternType.TIME_OF_DAY to "any_time"
            else ->
                Pattern.PatternType.COMBINED to trigger
        }
    }
    
    /**
     * Map action verb to action type.
     */
    private fun mapActionVerb(verb: String): Habit.PredictedAction.ActionType {
        return when (verb.lowercase()) {
            "do", "open", "launch" -> Habit.PredictedAction.ActionType.OPEN_APP
            "show", "display" -> Habit.PredictedAction.ActionType.PROVIDE_CONTEXTUAL_CARD
            "notify", "tell", "remind" -> Habit.PredictedAction.ActionType.SHOW_NOTIFICATION
            "run", "execute", "automate" -> Habit.PredictedAction.ActionType.AUTOMATE_SEQUENCE
            "suggest", "recommend" -> Habit.PredictedAction.ActionType.SUGGEST_VOICE_COMMAND
            else -> Habit.PredictedAction.ActionType.SUGGEST_VOICE_COMMAND
        }
    }
}
