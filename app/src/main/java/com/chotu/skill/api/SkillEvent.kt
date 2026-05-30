package com.chotu.skill.api

import kotlinx.coroutines.flow.Flow

/**
 * Event types that skills can subscribe to.
 */
sealed class SkillEvent {
    abstract val skillId: String
    abstract val timestamp: Long
    
    data class SkillEnabled(override val skillId: String, override val timestamp: Long = System.currentTimeMillis()) : SkillEvent()
    data class SkillDisabled(override val skillId: String, override val timestamp: Long = System.currentTimeMillis()) : SkillEvent()
    data class SkillError(override val skillId: String, val error: String, override val timestamp: Long = System.currentTimeMillis()) : SkillEvent()
    data class UserActivity(val userId: String, override val timestamp: Long = System.currentTimeMillis()) : SkillEvent() {
        override val skillId: String = "system"
    }
    data class AppForeground(val packageName: String, override val timestamp: Long = System.currentTimeMillis()) : SkillEvent() {
        override val skillId: String = "system"
    }
    data class AppBackground(val packageName: String, override val timestamp: Long = System.currentTimeMillis()) : SkillEvent() {
        override val skillId: String = "system"
    }
}
