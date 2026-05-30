package com.chotu.skill.api

/**
 * Context provided to skills during execution.
 * Provides access to host capabilities and data.
 */
interface SkillContext {
    /** Unique identifier for the current user */
    val userId: String
    
    /** Preferences manager for skill-specific settings */
    val preferencesManager: com.chotu.voice.PreferencesManager
    
    /** Event bus for publishing and subscribing to events */
    val eventBus: com.chotu.core.eventbus.EventBus
    
    /** Skill's unique identifier */
    val skillId: String
    
    /**
     * Namespaced data storage for this skill.
     */
    val data: SkillDataStore
    
    /**
     * HTTP client for external API calls.
     */
    val httpClient: SkillHttpClient
    
    /**
     * Logger for this skill with namespace isolation.
     */
    val logger: SkillLogger
    
    /**
     * Notification manager for showing notifications.
     */
    val notificationManager: SkillNotificationManager

    /**
     * Skill manifest containing metadata.
     */
    val manifest: SkillManifest
}
