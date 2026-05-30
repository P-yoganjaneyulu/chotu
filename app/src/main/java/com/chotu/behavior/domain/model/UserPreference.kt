package com.chotu.behavior.domain.model

/**
 * Explicit user preferences (set during onboarding or settings).
 * NEVER derived from behavior.
 */
data class UserPreference(
    val id: String,
    val userId: String,
    val preferenceType: PreferenceType,
    val key: String,
    val value: String,
    val source: PreferenceSource,
    val createdAt: Long,
    val updatedAt: Long
) {
    enum class PreferenceType {
        LANGUAGE,
        NOTIFICATION_FREQUENCY,
        PREDICTION_ENABLED,
        LEARNING_ENABLED,
        PRIVACY_LEVEL,
        CUSTOM_ROUTINES
    }
    
    enum class PreferenceSource {
        ONBOARDING,
        SETTINGS,
        VOICE_COMMAND,
        BEHAVIORAL_INFERENCE
    }
}
