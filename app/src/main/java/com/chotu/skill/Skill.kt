package com.chotu.skill

import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillResult

/**
 * Core skill contract - all skills must implement this interface.
 * Skills are the fundamental units of extensibility in Chotu.
 */
interface Skill {
    /** Skill manifest containing metadata and capabilities */
    val manifest: SkillManifest
    
    /**
     * Called when skill is installed or app starts.
     * Initialize resources, register handlers, etc.
     */
    suspend fun onInitialize(context: SkillContext)
    
    /**
     * Called when skill is disabled or app terminates.
     * Release resources, save state, etc.
     */
    suspend fun onShutdown()
}

/**
 * Skill that can handle user intents with confidence scoring.
 */
interface IntentHandler : Skill {
    /**
     * Returns confidence (0-1) for how well this skill can handle the input.
     * Return 0 if this skill cannot handle the input at all.
     */
    fun canHandle(input: String): Float
    
    /**
     * Handle the input and return a result.
     * Only called if canHandle() returns confidence > 0.
     */
    suspend fun handle(input: String, context: SkillContext): SkillResult
    
    /**
     * List of intent keywords this skill handles.
     * Used for quick routing before canHandle() is called.
     */
    val intentKeywords: List<String>
}
