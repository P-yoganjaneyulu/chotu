package com.chotu.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotu.skill.SkillService
import com.chotu.skill.host.RegisteredSkill
import com.chotu.skill.host.SkillRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Account screen.
 * Manages skill toggling and state for the Skills section.
 */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val skillService: SkillService,
    private val skillRegistry: SkillRegistry
) : ViewModel() {

    /**
     * Expose skills from registry as StateFlow.
     * Maps the internal Map to a List for easier consumption in UI.
     */
    val skills: StateFlow<List<RegisteredSkill>> = skillRegistry.skills
        .map { it.values.toList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /**
     * Toggle a skill on or off.
     */
    fun toggleSkill(skillId: String, enabled: Boolean) {
        viewModelScope.launch {
            _isLoading.value = true
            if (enabled) {
                skillService.enableSkill(skillId)
            } else {
                skillService.disableSkill(skillId)
            }
            _isLoading.value = false
        }
    }

    /**
     * Initialize the skill service - loads all built-in skills.
     */
    fun initializeSkills() {
        viewModelScope.launch {
            skillService.initialize()
        }
    }
}