package com.chotu.skill.api

import kotlinx.coroutines.flow.Flow

/**
 * Inter-skill communication interface.
 */
interface SkillMessenger {
    /**
     * Send a message to another skill.
     */
    suspend fun sendMessage(skillId: String, message: SkillMessage)
    
    /**
     * Subscribe to messages from other skills.
     */
    fun subscribe(): Flow<SkillMessage>
    
    /**
     * Broadcast a message to all skills.
     */
    suspend fun broadcast(message: SkillMessage)
}

/**
 * Message sent between skills.
 */
data class SkillMessage(
    val from: String,
    val to: String?,
    val type: String,
    val payload: Map<String, String> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis()
)
