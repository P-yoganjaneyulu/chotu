package com.chotu.skill.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * HTTP client for skills to make external API calls.
 */
interface SkillHttpClient {
    /**
     * Perform a GET request.
     */
    suspend fun get(url: String, params: Map<String, String> = emptyMap()): String
    
    /**
     * Perform a POST request with JSON body.
     */
    suspend fun post(url: String, body: Map<String, Any>): String
    
    /**
     * Perform a PUT request with JSON body.
     */
    suspend fun put(url: String, body: Map<String, Any>): String
    
    /**
     * Perform a DELETE request.
     */
    suspend fun delete(url: String)
}

/**
 * Logger interface for skills with namespace isolation.
 */
interface SkillLogger {
    fun debug(message: String, tag: String? = null)
    fun info(message: String, tag: String? = null)
    fun warn(message: String, tag: String? = null)
    fun error(message: String, throwable: Throwable? = null, tag: String? = null)
}

/**
 * Notification manager for skills to show notifications.
 */
interface SkillNotificationManager {
    /**
     * Show a notification.
     */
    suspend fun showNotification(
        title: String,
        message: String,
        channelId: String = "skill_notifications",
        channelName: String = "Skill Notifications"
    )
    
    /**
     * Show a notification with actions.
     */
    suspend fun showNotificationWithActions(
        title: String,
        message: String,
        actions: List<NotificationAction>,
        channelId: String = "skill_notifications",
        channelName: String = "Skill Notifications"
    )
    
    /**
     * Cancel a notification.
     */
    suspend fun cancelNotification(notificationId: Int)
}

/**
 * Action for a notification.
 */
data class NotificationAction(
    val id: String,
    val title: String
)
