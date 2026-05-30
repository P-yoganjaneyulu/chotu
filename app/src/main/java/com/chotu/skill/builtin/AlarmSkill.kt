package com.chotu.skill.builtin

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import com.chotu.skill.IntentHandler
import com.chotu.skill.api.HostCapability
import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillResult
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Alarm skill that handles setting and managing alarms.
 * Uses Android's AlarmClock to set alarms.
 * 
 * On Android 12+ (API 31+), requires SCHEDULE_EXACT_ALARM permission
 * and user must grant exact alarm permission in system settings.
 */
@Singleton
class AlarmSkill @Inject constructor(
    private val context: Context
) : IntentHandler {
    
    private val alarmManager: AlarmManager? by lazy {
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
    }
    
    override val manifest = SkillManifest(
        id = "com.chotu.alarm",
        name = "Alarm",
        version = "1.0.0",
        description = "Set and manage alarms",
        permissions = listOf(HostCapability.NOTIFICATIONS.name),
        intents = listOf("alarm", "wake", "timer", "reminder"),
        author = "Chotu Team"
    )
    
    override val intentKeywords = listOf(
        "alarm", "set alarm", "wake me", "timer", "set timer",
        "alarm clock", "wake up", "remind me", "countdown"
    )
    
    override suspend fun onInitialize(context: SkillContext) {
        // Initialize alarm manager
        verifyExactAlarmPermission()
    }
    
    override suspend fun onShutdown() {
        // Cleanup
    }
    
    /**
     * Checks if the app can schedule exact alarms on Android 12+.
     * On Android 12+, apps must:
     * 1. Hold SCHEDULE_EXACT_ALARM permission in manifest
     * 2. Be allowed by user in system settings (canScheduleExactAlarms)
     * 
     * @return true if exact alarms can be scheduled, false otherwise
     */
    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager?.canScheduleExactAlarms() ?: false
        } else {
            // Before Android 12, no special permission needed
            true
        }
    }
    
    /**
     * Checks if exact alarm permission is available.
     * Returns detailed status for debugging.
     */
    fun getExactAlarmPermissionStatus(): ExactAlarmStatus {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val canSchedule = alarmManager?.canScheduleExactAlarms() ?: false
            when {
                !canSchedule -> ExactAlarmStatus.DENIED_BY_USER
                else -> ExactAlarmStatus.GRANTED
            }
        } else {
            ExactAlarmStatus.NOT_REQUIRED
        }
    }
    
    /**
     * Opens system settings for the user to grant exact alarm permission.
     * Should be called when canScheduleExactAlarms() returns false.
     */
    fun requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val intent = Intent(
                    android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
                ).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                // Fallback to general app settings if specific intent fails
                val fallbackIntent = Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                ).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            }
        }
    }
    
    private fun verifyExactAlarmPermission() {
        if (!canScheduleExactAlarms()) {
            android.util.Log.w(TAG, "SCHEDULE_EXACT_ALARM permission not granted on Android 12+")
        }
    }
    
    override fun canHandle(input: String): Float {
        val lowerInput = input.lowercase()
        
        // High confidence for explicit alarm requests
        val alarmPatterns = listOf(
            "alarm", "set alarm", "wake me", "wake up", "timer",
            "set timer", "countdown", "remind me in", "notify me in"
        )
        
        if (alarmPatterns.any { lowerInput.contains(it) }) {
            return 0.9f
        }
        
        // Check for time patterns with alarm keywords
        val timePatterns = listOf("at", "in", "for")
        if (timePatterns.any { lowerInput.contains(it) }) {
            if (Regex("\\d").containsMatchIn(lowerInput)) {
                return 0.6f
            }
        }
        
        return 0f
    }
    
    override suspend fun handle(input: String, context: SkillContext): SkillResult {
        val lowerInput = input.lowercase()
        
        return when {
            lowerInput.contains("list") || lowerInput.contains("show") || lowerInput.contains("all") -> handleListAlarms()
            lowerInput.contains("cancel") || lowerInput.contains("delete") || lowerInput.contains("remove") -> handleCancelAlarm(lowerInput)
            lowerInput.contains("timer") || lowerInput.contains("countdown") -> handleTimer(lowerInput)
            else -> handleSetAlarm(lowerInput)
        }
    }
    
    private fun handleSetAlarm(input: String): SkillResult {
        val timeInfo = extractTime(input)
        
        if (timeInfo == null) {
            return SkillResult.speak("What time would you like to set an alarm for? For example, 'set alarm for 7 AM' or 'alarm at 8:30'.")
        }
        
        val hour = timeInfo.hour
        val minutes = timeInfo.minutes
        val message = extractAlarmMessage(input)
        val days = extractDays(input)
        
        // Open alarm clock with the time
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minutes)
            putExtra(AlarmClock.EXTRA_MESSAGE, message)
            if (days.isNotEmpty()) {
                putExtra(AlarmClock.EXTRA_DAYS, days.toIntArray())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        if (intent.resolveActivity(this.context.packageManager) != null) {
            this.context.startActivity(intent)
            
            val timeStr = formatTime(hour, minutes)
            val daysStr = if (days.isNotEmpty()) " for ${formatDays(days)}" else ""
            
            return SkillResult(
                text = "Setting alarm for $timeStr$daysStr: '$message'",
                data = mapOf(
                    "action" to "alarm_set",
                    "hour" to hour.toString(),
                    "minutes" to minutes.toString(),
                    "message" to message
                )
            )
        } else {
            return SkillResult.speak("I couldn't find an alarm app on your device.")
        }
    }
    
    private fun handleTimer(input: String): SkillResult {
        val duration = extractDuration(input)
        
        if (duration == null) {
            return SkillResult.speak("How long should the timer be? For example, 'set timer for 5 minutes' or 'timer 30 seconds'.")
        }
        
        val message = extractAlarmMessage(input).ifEmpty { "Timer" }
        
        // Calculate trigger time
        val triggerTime = System.currentTimeMillis() + duration
        val calendar = Calendar.getInstance().apply {
            timeInMillis = triggerTime
        }
        
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, calendar.get(Calendar.HOUR_OF_DAY))
            putExtra(AlarmClock.EXTRA_MINUTES, calendar.get(Calendar.MINUTE))
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        if (intent.resolveActivity(this.context.packageManager) != null) {
            this.context.startActivity(intent)
            
            return SkillResult(
                text = "Timer set for ${formatDuration(duration)}: '$message'",
                data = mapOf(
                    "action" to "timer_set",
                    "duration_ms" to duration.toString(),
                    "message" to message
                )
            )
        } else {
            return SkillResult.speak("I couldn't find an alarm app on your device.")
        }
    }
    
    private fun handleListAlarms(): SkillResult {
        val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        if (intent.resolveActivity(this.context.packageManager) != null) {
            this.context.startActivity(intent)
            return SkillResult.speak("Opening alarm app.")
        } else {
            return SkillResult.speak("I couldn't find an alarm app on your device.")
        }
    }
    
    private fun handleCancelAlarm(input: String): SkillResult {
        // Open alarm app where user can cancel
        val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        
        if (intent.resolveActivity(this.context.packageManager) != null) {
            this.context.startActivity(intent)
            return SkillResult.speak("Opening alarm app so you can cancel the alarm.")
        } else {
            return SkillResult.speak("I couldn't find an alarm app on your device.")
        }
    }
    
    // ========== Helper Methods ==========
    
    private data class TimeInfo(val hour: Int, val minutes: Int)
    
    private fun extractTime(input: String): TimeInfo? {
        // Pattern: "at HH", "at HH:MM", "at HH AM/PM", "HH o'clock"
        val patterns = listOf(
            Regex("(\\d{1,2})\\s*:?\\s*(\\d{2})?\\s*(am|pm)?", RegexOption.IGNORE_CASE),
            Regex("(\\d{1,2})\\s*o'clock", RegexOption.IGNORE_CASE)
        )
        
        for (pattern in patterns) {
            val match = pattern.find(input) ?: continue
            val hourStr = match.groupValues[1]
            val minStr = match.groupValues.getOrNull(2) ?: "0"
            val period = match.groupValues.getOrNull(3)?.lowercase() ?: ""
            
            var hour = hourStr.toIntOrNull() ?: continue
            val minutes = minStr.toIntOrNull() ?: 0
            
            // Convert to 24-hour format
            if (period == "pm" && hour < 12) hour += 12
            if (period == "am" && hour == 12) hour = 0
            
            return TimeInfo(hour.coerceIn(0, 23), minutes.coerceIn(0, 59))
        }
        
        // Check for "in X hours/minutes" patterns
        val inPattern = Regex("in\\s+(\\d+)\\s+(hours?|minutes?|mins?|seconds?|secs?)", RegexOption.IGNORE_CASE)
        val inMatch = inPattern.find(input)
        if (inMatch != null) {
            val value = inMatch.groupValues[1].toIntOrNull() ?: return null
            val unit = inMatch.groupValues[2].lowercase()
            
            val calendar = Calendar.getInstance()
            
            when {
                unit.startsWith("hour") -> calendar.add(Calendar.HOUR_OF_DAY, value)
                unit.startsWith("min") -> calendar.add(Calendar.MINUTE, value)
                unit.startsWith("sec") -> calendar.add(Calendar.SECOND, value)
            }
            
            return TimeInfo(
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE)
            )
        }
        
        return null
    }
    
    private fun extractDuration(input: String): Long? {
        // Pattern: "X minutes", "X mins", "X seconds", "X secs", "X hours"
        val pattern = Regex("(\\d+)\\s*(minutes?|mins?|seconds?|secs?|hours?|hours?)\\s*(?:long|for)?", RegexOption.IGNORE_CASE)
        val match = pattern.find(input) ?: return null
        
        val value = match.groupValues[1].toIntOrNull() ?: return null
        val unit = match.groupValues[2].lowercase()
        
        return when {
            unit.startsWith("sec") -> value * 1000L
            unit.startsWith("min") || unit.startsWith("hour") && value < 24 -> value * 60 * 1000L
            unit.startsWith("hour") -> value * 60 * 60 * 1000L
            else -> null
        }
    }
    
    private fun extractAlarmMessage(input: String): String {
        // Try to find quoted message
        val quotedMatch = Regex("[\"'](.*?)[\"']").find(input)
        if (quotedMatch != null) {
            return quotedMatch.groupValues[1]
        }
        
        // Remove time patterns and return remaining
        return input
            .replace(Regex("(alarm|set|for|at|wake|me)\\s*", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\d{1,2}\\s*:?\\s*\\d{0,2}\\s*(am|pm)?"), " ")
            .replace(Regex("\\d+\\s*(hours?|minutes?|mins?|seconds?|secs?)"), " ")
            .trim()
            .take(50)
            .ifEmpty { "Alarm" }
    }
    
    private fun extractDays(input: String): List<Int> {
        val days = mutableListOf<Int>()
        
        val dayMapping = mapOf(
            "sunday" to Calendar.SUNDAY,
            "monday" to Calendar.MONDAY,
            "tuesday" to Calendar.TUESDAY,
            "wednesday" to Calendar.WEDNESDAY,
            "thursday" to Calendar.THURSDAY,
            "friday" to Calendar.FRIDAY,
            "saturday" to Calendar.SATURDAY
        )
        
        for ((name, day) in dayMapping) {
            if (input.contains(name)) {
                days.add(day)
            }
        }
        
        return days
    }
    
    private fun formatTime(hour: Int, minutes: Int): String {
        val period = if (hour < 12) "AM" else "PM"
        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return String.format("%d:%02d %s", displayHour, minutes, period)
    }
    
    private fun formatDuration(millis: Long): String {
        val seconds = millis / 1000
        val minutes = seconds / 60
        val hours = minutes / 60
        
        return when {
            hours > 0 -> "${hours}h ${minutes % 60}m"
            minutes > 0 -> "${minutes}m ${seconds % 60}s"
            else -> "${seconds}s"
        }
    }
    
    private fun formatDays(days: List<Int>): String {
        val dayNames = days.map { day ->
            when (day) {
                Calendar.SUNDAY -> "Sunday"
                Calendar.MONDAY -> "Monday"
                Calendar.TUESDAY -> "Tuesday"
                Calendar.WEDNESDAY -> "Wednesday"
                Calendar.THURSDAY -> "Thursday"
                Calendar.FRIDAY -> "Friday"
                Calendar.SATURDAY -> "Saturday"
                else -> ""
            }
        }
        
        return dayNames.joinToString(", ")
    }
    
    /**
     * Status of exact alarm permission.
     * Used for debugging and user-facing permission guidance.
     */
    enum class ExactAlarmStatus {
        /** Permission is granted and exact alarms can be scheduled */
        GRANTED,
        
        /** Permission not required (Android < 12) */
        NOT_REQUIRED,
        
        /** Permission denied by user - must be granted in system settings */
        DENIED_BY_USER
    }
    
    companion object {
        private const val TAG = "AlarmSkill"
    }
}
