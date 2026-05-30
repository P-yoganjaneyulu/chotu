package com.chotu.skill.api

import kotlinx.serialization.Serializable

/**
 * Result of skill execution.
 */
@Serializable
data class SkillResult(
    /** Skill identifier */
    val skillId: String = "",
    
    /** Primary text response to return to the user */
    val text: String = "",
    
    /** Whether this response should be spoken aloud */
    val speak: Boolean = true,
    
    /** List of actions to perform (e.g., "open_app", "send_notification") */
    val actions: List<String> = emptyList(),
    
    /** Additional data to pass along (e.g., reminder ID, calculation result) */
    val data: Map<String, String> = emptyMap(),
    
    /** Whether the skill execution was successful */
    val isSuccess: Boolean = true
) {
    companion object {
        /**
         * Create a simple text result that will be spoken.
         */
        fun speak(text: String): SkillResult = SkillResult(text = text, speak = true)
        
        /**
         * Create a result that is only displayed, not spoken.
         */
        fun silent(text: String): SkillResult = SkillResult(text = text, speak = false)
        
        /**
         * Create a result with actions.
         */
        fun withActions(text: String, vararg actions: String): SkillResult = 
            SkillResult(text = text, speak = true, actions = actions.toList())
    }
}
