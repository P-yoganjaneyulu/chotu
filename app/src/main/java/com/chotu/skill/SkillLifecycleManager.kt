package com.chotu.skill

import com.chotu.skill.api.SkillContext
import com.chotu.skill.api.SkillManifest
import com.chotu.skill.api.SkillResult
import com.chotu.skill.host.RegisteredSkill
import com.chotu.skill.host.SkillRegistry
import com.chotu.skill.host.SkillState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Skill lifecycle manager handles initialization and cleanup of skills.
 * Automatically loads built-in skills on app startup.
 */
@Singleton
class SkillLifecycleManager @Inject constructor(
    private val skillRegistry: SkillRegistry,
    private val calculatorSkill: com.chotu.skill.builtin.CalculatorSkill,
    private val reminderSkill: com.chotu.skill.builtin.ReminderSkill,
    private val weatherSkill: com.chotu.skill.builtin.WeatherSkill,
    private val alarmSkill: com.chotu.skill.builtin.AlarmSkill,
    private val contactSkill: com.chotu.skill.builtin.ContactSkill
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    
    /**
     * Initialize all skills. Called during app startup.
     */
    suspend fun initializeAllSkills() {
        // Register built-in skills
        registerSkill(calculatorSkill)
        registerSkill(reminderSkill)
        registerSkill(weatherSkill)
        registerSkill(alarmSkill)
        registerSkill(contactSkill)
        
        // Enable all registered skills
        enableAllSkills()
    }
    
    /**
     * Register a skill without enabling it.
     */
    private suspend fun registerSkill(skill: Skill) {
        val result = skillRegistry.register(skill)
        when (result) {
            is com.chotu.skill.host.RegistrationResult.Success -> {
                // Skill registered successfully
            }
            is com.chotu.skill.host.RegistrationResult.AlreadyExists -> {
                // Skill already registered, skip
            }
            else -> {
                // Log error
            }
        }
    }
    
    /**
     * Enable all registered skills.
     */
    private suspend fun enableAllSkills() {
        val skills = skillRegistry.getAllSkills()
        for (registeredSkill in skills) {
            if (registeredSkill.state != SkillState.ENABLED) {
                skillRegistry.enable(registeredSkill.manifest.id)
            }
        }
    }
    
    /**
     * Shutdown all skills. Called during app termination.
     */
    suspend fun shutdownAllSkills() {
        val skills = skillRegistry.getAllSkills()
        for (registeredSkill in skills) {
            if (registeredSkill.isEnabled) {
                skillRegistry.disable(registeredSkill.manifest.id)
            }
        }
    }
    
    /**
     * Get skill registry for external access.
     */
    fun getRegistry(): SkillRegistry = skillRegistry
}

/**
 * Extension function to process an intent through the skill system.
 */
suspend fun SkillRegistry.processIntent(input: String, userId: String): SkillResult {
    return routeIntent(input, userId)
}
