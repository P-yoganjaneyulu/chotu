package com.chotu.skill

/**
 * Constants for the skill system.
 */
object SkillConstants {
    /** Host API version */
    const val HOST_API_VERSION = 1
    
    /** Minimum skill API level */
    const val MIN_SKILL_API_LEVEL = 1
    
    /** Cache duration for weather data in milliseconds */
    const val WEATHER_CACHE_DURATION_MS = 15 * 60 * 1000L // 15 minutes
    
    /** Default notification channel for reminders */
    const val REMINDER_CHANNEL_ID = "chotu_reminders"
    const val REMINDER_CHANNEL_NAME = "Reminders"
    
    /** Maximum reminder message length */
    const val MAX_REMINDER_MESSAGE_LENGTH = 500
    
    /** Maximum memory entries for calculator */
    const val MAX_MEMORY_ENTRIES = 100
    
    /** Intent routing timeout in milliseconds */
    const val INTENT_ROUTING_TIMEOUT_MS = 5000L
}

/**
 * Skill IDs for built-in skills.
 */
object BuiltInSkillIds {
    const val CALCULATOR = "com.chotu.calculator"
    const val REMINDER = "com.chotu.reminder"
    const val WEATHER = "com.chotu.weather"
    
    /** List of all built-in skill IDs */
    val ALL = listOf(CALCULATOR, REMINDER, WEATHER)
}
