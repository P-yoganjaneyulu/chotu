package com.chotu.skill

import android.content.Context
import com.chotu.analytics.AnalyticsTracker
import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Skill service that provides a simple interface for processing user intents.
 * This is the main entry point for integrating skills with the Chotu app.
 */
@Singleton
class SkillService @Inject constructor(
    private val skillRegistry: com.chotu.skill.host.SkillRegistry,
    private val lifecycleManager: SkillLifecycleManager,
    private val preferencesManager: com.chotu.voice.PreferencesManager,
    private val analyticsTracker: AnalyticsTracker
) {
    private var initialized = false
    
    /**
     * Initialize the skill service and all built-in skills.
     */
    suspend fun initialize() {
        if (!initialized) {
            lifecycleManager.initializeAllSkills()
            initialized = true
        }
    }
    
    /**
     * Process a user input and return a skill result.
     */
    suspend fun processInput(input: String): SkillResult {
        if (!initialized) {
            initialize()
        }
        
        val result = skillRegistry.routeIntent(input, getUserId())
        
        // Log skill usage analytics
        analyticsTracker.logSkillUsed(
            skillName = result.skillId,
            result = if (result.isSuccess) "success" else "failure"
        )
        
        return result
    }
    
    /**
     * Check if a skill is enabled.
     */
    fun isSkillEnabled(skillId: String): Boolean {
        return skillRegistry.getSkill(skillId)?.isEnabled ?: false
    }
    
    /**
     * Enable a skill by ID.
     */
    suspend fun enableSkill(skillId: String): Boolean {
        val result = skillRegistry.enable(skillId)
        return result is com.chotu.skill.host.RegistrationResult.Success
    }
    
    /**
     * Disable a skill by ID.
     */
    suspend fun disableSkill(skillId: String): Boolean {
        val result = skillRegistry.disable(skillId)
        return result is com.chotu.skill.host.RegistrationResult.Success
    }
    
    /**
     * Get all registered skills.
     */
    fun getAllSkills(): List<SkillManifest> {
        return skillRegistry.getAllSkills().map { it.manifest }
    }
    
    /**
     * Get enabled skills.
     */
    fun getEnabledSkills(): List<SkillManifest> {
        return skillRegistry.getAllSkills()
            .filter { it.isEnabled }
            .map { it.manifest }
    }
    
    /**
     * Shutdown the skill service.
     */
    suspend fun shutdown() {
        lifecycleManager.shutdownAllSkills()
        initialized = false
    }
    
    private fun getUserId(): String {
        return "default_user"
    }
}
