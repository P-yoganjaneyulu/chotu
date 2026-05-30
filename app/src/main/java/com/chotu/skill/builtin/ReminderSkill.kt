package com.chotu.skill.builtin

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.chotu.skill.IntentHandler
import com.chotu.skill.api.HostCapability
import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillDataStore
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reminder skill that creates and manages reminders with natural language.
 * Supports notifications, recurring reminders, and reminder listing.
 */
@Singleton
class ReminderSkill @Inject constructor() : IntentHandler {
    
    private val json = Json { ignoreUnknownKeys = true }
    private val timeParser = NaturalLanguageTimeParser()
    
    override val manifest = SkillManifest(
        id = "com.chotu.reminder",
        name = "Reminders",
        version = "1.0.0",
        description = "Set and manage reminders",
        permissions = listOf(HostCapability.NOTIFICATIONS.name),
        intents = listOf("remind", "reminder", "set reminder", "remember to", "don't forget"),
        author = "Chotu Team"
    )
    
    override val intentKeywords = listOf(
        "remind", "reminder", "set reminder", "remember to", "don't forget",
        "list reminders", "show reminders", "cancel reminder", "delete reminder", "snooze"
    )
    
    override suspend fun onInitialize(context: SkillContext) {
        // Load persisted reminders
    }
    
    override suspend fun onShutdown() {
        // Reminders persist in storage
    }
    
    override fun canHandle(input: String): Float {
        val lowerInput = input.lowercase()
        
        // High confidence for explicit reminder requests
        val reminderPatterns = listOf(
            "remind me", "reminder", "set a reminder", "remember to",
            "don't forget", "remind me to", "notify me", "alert me",
            "list reminders", "show reminders", "my reminders",
            "cancel reminder", "delete reminder", "snooze reminder"
        )
        
        if (reminderPatterns.any { lowerInput.contains(it) }) {
            return 0.9f
        }
        
        // Lower confidence for time-based requests that might be reminders
        val timePatterns = listOf("tomorrow", "in an hour", "at 9", "later", "next week")
        if (timePatterns.any { lowerInput.contains(it) } && lowerInput.length < 50) {
            return 0.4f
        }
        
        return 0f
    }
    
    override suspend fun handle(input: String, context: SkillContext): SkillResult {
        val lowerInput = input.lowercase()
        
        return when {
            lowerInput.contains("list") || lowerInput.contains("show") || 
            lowerInput.contains("what are") && lowerInput.contains("reminder") -> handleListReminders(context)
            
            lowerInput.contains("cancel") || lowerInput.contains("delete") || 
            lowerInput.contains("remove") -> handleCancelReminder(lowerInput, context)
            
            lowerInput.contains("snooze") -> handleSnoozeReminder(lowerInput, context)
            
            lowerInput.contains("help") -> handleHelp()
            
            else -> handleCreateReminder(lowerInput, context)
        }
    }
    
    private suspend fun handleCreateReminder(input: String, context: SkillContext): SkillResult {
        // Extract time from input
        val timeEntity = timeParser.extractDateTime(input)
        if (timeEntity == null) {
            return SkillResult.speak("When would you like to be reminded? Try saying 'remind me tomorrow at 9am to call mom'")
        }
        
        // Extract message (remove time-related words)
        val message = extractReminderMessage(input)
        
        if (message.isBlank()) {
            return SkillResult.speak("What would you like to be reminded about?")
        }
        
        // Check for recurrence
        val recurrence = extractRecurrence(input)
        
        val reminder = Reminder(
            id = UUID.randomUUID().toString(),
            userId = context.userId,
            message = sanitizeMessage(message),
            scheduledTime = timeEntity.timestamp,
            isRecurring = recurrence != null,
            recurrencePattern = recurrence,
            createdAt = System.currentTimeMillis(),
            status = "active"
        )
        
        // Save reminder
        saveReminder(reminder, context)
        
        // Show notification
        showReminderNotification(reminder, context)
        
        val timeStr = formatReminderTime(timeEntity.timestamp)
        val recurrenceStr = if (recurrence != null) " It will repeat $recurrence." else ""
        
        return SkillResult(
            text = "I've set a reminder for $timeStr: \"${reminder.message}\".$recurrenceStr",
            data = mapOf("reminderId" to reminder.id)
        )
    }
    
    private suspend fun handleListReminders(context: SkillContext): SkillResult {
        val reminders = loadReminders(context)
            .filter { it.status == "active" }
            .sortedBy { it.scheduledTime }
        
        if (reminders.isEmpty()) {
            return SkillResult.speak("You don't have any active reminders.")
        }
        
        val upcoming = reminders.take(5)
        val listText = upcoming.mapIndexed { i, r ->
            "${i + 1}. ${r.message} at ${formatReminderTime(r.scheduledTime)}"
        }.joinToString(". ")
        
        val totalText = if (reminders.size > 5) " You have ${reminders.size} reminders total." else ""
        
        return SkillResult(
            text = "You have ${reminders.size} active reminders.$totalText $listText",
            data = mapOf("reminders" to reminders.map { it.id }.joinToString(","))
        )
    }
    
    private suspend fun handleCancelReminder(input: String, context: SkillContext): SkillResult {
        val reminderId = extractReminderId(input, context)
        val reminders = loadReminders(context).filter { it.status == "active" }
        
        if (reminderId != null) {
            cancelReminder(reminderId, context)
            return SkillResult.speak("Reminder has been cancelled.")
        }
        
        if (reminders.isEmpty()) {
            return SkillResult.speak("You don't have any reminders to cancel.")
        }
        
        // Try to match by message content
        val messageKeywords = reminders.firstOrNull { r ->
            input.contains(r.message.take(10).lowercase())
        }
        
        if (messageKeywords != null) {
            cancelReminder(messageKeywords.id, context)
            return SkillResult.speak("Cancelled reminder: '${messageKeywords.message}'")
        }
        
        // Ask for clarification
        val options = reminders.take(3).mapIndexed { i, r -> "${i + 1}: ${r.message}" }.joinToString(", ")
        return SkillResult.speak("Which reminder would you like to cancel? Options: $options")
    }
    
    private suspend fun handleSnoozeReminder(input: String, context: SkillContext): SkillResult {
        val reminderId = extractReminderId(input, context)
        
        if (reminderId == null) {
            return SkillResult.speak("Which reminder would you like to snooze?")
        }
        
        val snoozeMinutes = timeParser.extractDuration(input) ?: 10
        val newTime = System.currentTimeMillis() + (snoozeMinutes * 60 * 1000)
        
        updateReminderTime(reminderId, newTime, context)
        
        return SkillResult.speak("I've snoozed that reminder for $snoozeMinutes minutes.")
    }
    
    private fun handleHelp(): SkillResult {
        return SkillResult.speak(
            "I can help you with reminders. Try saying: " +
            "'Remind me tomorrow at 9am to call mom', " +
            "'Set a reminder in 2 hours to take medicine', " +
            "'List my reminders', or " +
            "'Cancel my 2pm reminder'."
        )
    }
    
    private fun extractReminderMessage(input: String): String {
        return input
            .replace(Regex("(remind me|to|at|on|tomorrow|today)\\s*", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\d{1,2}:?\\d{0,2}\\s*(am|pm)?", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("in\\s*\\d+\\s*(minute|hour|day|week)s?", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("tomorrow|today|next week", RegexOption.IGNORE_CASE), " ")
            .trim()
    }
    
    private suspend fun extractReminderId(input: String, context: SkillContext): String? {
        // Look for numbered references
        val ordinals = mapOf(
            "first" to 0, "1st" to 0,
            "second" to 1, "2nd" to 1,
            "third" to 2, "3rd" to 2
        )
        
        val reminders = loadReminders(context).filter { it.status == "active" }
        
        for ((word, index) in ordinals) {
            if (input.contains(word) && index < reminders.size) {
                return reminders[index].id
            }
        }
        
        // Look for time references like "2pm reminder"
        val timePattern = Regex("(\\d{1,2})\\s*(am|pm)?\\s*reminder", RegexOption.IGNORE_CASE)
        val match = timePattern.find(input)
        if (match != null) {
            val hour = match.groupValues[1].toIntOrNull()
            val period = match.groupValues[2].lowercase()
            return reminders.find { r ->
                val cal = Calendar.getInstance()
                cal.timeInMillis = r.scheduledTime
                val reminderHour = cal.get(Calendar.HOUR_OF_DAY)
                val matchHour = if (period == "pm" && hour!! < 12) hour + 12 else hour
                reminderHour == matchHour
            }?.id
        }
        
        return null
    }
    
    private fun extractRecurrence(input: String): String? {
        return when {
            input.contains("every day") || input.contains("daily") -> "daily"
            input.contains("every week") || input.contains("weekly") -> "weekly"
            input.contains("every month") || input.contains("monthly") -> "monthly"
            input.contains("every hour") || input.contains("hourly") -> "hourly"
            else -> null
        }
    }
    
    private fun sanitizeMessage(message: String): String {
        return message
            .replace(Regex("[<>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(500)
    }
    
    private fun formatReminderTime(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val diff = timestamp - now
        val date = Date(timestamp)
        
        return when {
            diff < 60 * 60 * 1000 -> {
                val minutes = (diff / (60 * 1000)).toInt()
                "in $minutes minutes"
            }
            diff < 24 * 60 * 60 * 1000 -> {
                val format = SimpleDateFormat("'at' h:mm a", Locale.getDefault())
                format.format(date)
            }
            diff < 7 * 24 * 60 * 60 * 1000 -> {
                val format = SimpleDateFormat("EEEE 'at' h:mm a", Locale.getDefault())
                format.format(date)
            }
            else -> {
                val format = SimpleDateFormat("EEEE, MMM d 'at' h:mm a", Locale.getDefault())
                format.format(date)
            }
        }
    }
    
    private suspend fun saveReminder(reminder: Reminder, context: SkillContext) {
        val reminders = loadReminders(context).toMutableList()
        reminders.add(reminder)
        val jsonStr = json.encodeToString(reminders)
        context.data.putString("reminders", jsonStr)
    }
    
    private suspend fun loadReminders(context: SkillContext): List<Reminder> {
        return try {
            val jsonStr = context.data.getString("reminders")
            if (jsonStr.isNotEmpty()) {
                json.decodeFromString<List<Reminder>>(jsonStr)
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    private suspend fun cancelReminder(reminderId: String, context: SkillContext) {
        val reminders = loadReminders(context).toMutableList()
        val index = reminders.indexOfFirst { it.id == reminderId }
        if (index >= 0) {
            reminders[index] = reminders[index].copy(status = "cancelled")
            val jsonStr = json.encodeToString(reminders)
            context.data.putString("reminders", jsonStr)
        }
    }
    
    private suspend fun updateReminderTime(reminderId: String, newTime: Long, context: SkillContext) {
        val reminders = loadReminders(context).toMutableList()
        val index = reminders.indexOfFirst { it.id == reminderId }
        if (index >= 0) {
            reminders[index] = reminders[index].copy(scheduledTime = newTime)
            val jsonStr = json.encodeToString(reminders)
            context.data.putString("reminders", jsonStr)
        }
    }
    
    private suspend fun showReminderNotification(reminder: Reminder, context: SkillContext) {
        context.notificationManager.showNotification(
            title = "Reminder",
            message = reminder.message,
            channelId = "chotu_reminders",
            channelName = "Reminders"
        )
    }
}

// ============== Data Models ==============

@Serializable
data class Reminder(
    val id: String,
    val userId: String,
    val message: String,
    val scheduledTime: Long,
    val isRecurring: Boolean = false,
    val recurrencePattern: String? = null,
    val createdAt: Long,
    val status: String = "active"
)

/**
 * Natural language time parser for extracting dates and durations.
 */
class NaturalLanguageTimeParser {
    
    fun extractDateTime(text: String): DateTimeEntity? {
        val now = System.currentTimeMillis()
        val calendar = Calendar.getInstance()
        
        // Check for relative times
        if (text.contains("tomorrow")) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        
        if (text.contains("next week")) {
            calendar.add(Calendar.WEEK_OF_YEAR, 1)
        }
        
        if (text.contains("today")) {
            // Keep same day
        }
        
        // Check for "in X minutes/hours"
        val inMinutesPattern = Regex("in\\s+(\\d+)\\s+(minute|min|hour|hr)s?", RegexOption.IGNORE_CASE)
        val inMatch = inMinutesPattern.find(text)
        if (inMatch != null) {
            val value = inMatch.groupValues[1].toIntOrNull() ?: return null
            val unit = inMatch.groupValues[2].lowercase()
            
            when {
                unit.startsWith("min") -> calendar.add(Calendar.MINUTE, value)
                unit.startsWith("hour") || unit.startsWith("hr") -> calendar.add(Calendar.HOUR_OF_DAY, value)
                unit.startsWith("day") -> calendar.add(Calendar.DAY_OF_YEAR, value)
            }
            
            return DateTimeEntity(timestamp = calendar.timeInMillis, original = inMatch.value)
        }
        
        // Extract time like "9am", "14:00", "9:30 pm"
        val timePattern = Regex("(\\d{1,2}):?(\\d{0,2})\\s*(am|pm)?", RegexOption.IGNORE_CASE)
        val match = timePattern.find(text)
        
        if (match != null) {
            var hours = match.groupValues[1].toIntOrNull() ?: return null
            val minutes = match.groupValues[2].toIntOrNull() ?: 0
            val period = match.groupValues[3].lowercase()
            
            // Convert to 24-hour format
            if (period == "pm" && hours < 12) hours += 12
            if (period == "am" && hours == 12) hours = 0
            
            // If no period specified and hour < 8, assume it's for tomorrow
            if (period.isEmpty() && hours < 8) {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }
            
            calendar.set(Calendar.HOUR_OF_DAY, hours)
            calendar.set(Calendar.MINUTE, minutes)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            
            // If time has passed today, move to tomorrow
            if (calendar.timeInMillis < now && !text.contains("tomorrow") && !text.contains("next week")) {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }
            
            return DateTimeEntity(timestamp = calendar.timeInMillis, original = match.value)
        }
        
        // Default to next hour if no time specified
        if (!text.contains("tomorrow") && !text.contains("next week")) {
            calendar.add(Calendar.HOUR_OF_DAY, 1)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            return DateTimeEntity(timestamp = calendar.timeInMillis, original = "next hour")
        }
        
        // For tomorrow/next week with no time, default to 9am
        calendar.set(Calendar.HOUR_OF_DAY, 9)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        
        return DateTimeEntity(timestamp = calendar.timeInMillis, original = "9:00 AM")
    }
    
    fun extractDuration(text: String): Int? {
        val pattern = Regex("(\\d+)\\s*(minute|min|hour|hr|day)s?", RegexOption.IGNORE_CASE)
        val match = pattern.find(text)
        
        if (match != null) {
            val value = match.groupValues[1].toInt()
            val unit = match.groupValues[2].lowercase()
            
            return when {
                unit.startsWith("min") -> value
                unit.startsWith("hour") || unit.startsWith("hr") -> value * 60
                unit.startsWith("day") -> value * 60 * 24
                else -> value
            }
        }
        
        return null
    }
}

data class DateTimeEntity(
    val timestamp: Long,
    val original: String = "",
    val confidence: Float = 0.9f
)
