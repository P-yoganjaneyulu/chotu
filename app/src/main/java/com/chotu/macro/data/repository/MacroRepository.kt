package com.chotu.macro.data.repository

import com.chotu.macro.data.local.dao.MacroDao
import com.chotu.macro.data.local.entity.MacroEntity
import com.chotu.macro.data.local.entity.MacroStepEntity
import com.chotu.macro.domain.model.ActionType
import com.chotu.macro.domain.model.Macro
import com.chotu.macro.domain.model.MacroStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for managing macro data operations.
 * Acts as a single source of truth, translating between domain models and database entities.
 */
@Singleton
class MacroRepository @Inject constructor(
    private val macroDao: MacroDao
) {

    // ==========================================================================
    // Macro CRUD Operations
    // ==========================================================================

    /**
     * Retrieves all macros with their step counts.
     * @return List of all macros
     */
    suspend fun getAllMacros(): List<Macro> = withContext(Dispatchers.IO) {
        macroDao.getAllMacros().map { entity ->
            entity.toDomainModel()
        }
    }

    /**
     * Retrieves a macro by its ID, including all steps.
     * @param id The macro's unique identifier
     * @return The macro, or null if not found
     */
    suspend fun getMacroById(id: String): Macro? = withContext(Dispatchers.IO) {
        val entity = macroDao.getMacroById(id) ?: return@withContext null
        val steps = macroDao.getStepsForMacro(id).map { it.toDomainModel(id) }
        entity.toDomainModel(steps)
    }

    /**
     * Retrieves a macro by its name.
     * @param name The macro's name
     * @return The macro, or null if not found
     */
    suspend fun getMacroByName(name: String): Macro? = withContext(Dispatchers.IO) {
        val entity = macroDao.getMacroByName(name) ?: return@withContext null
        val steps = macroDao.getStepsForMacro(entity.id).map { it.toDomainModel(entity.id) }
        entity.toDomainModel(steps)
    }

    /**
     * Searches macros by name or description.
     * @param query Search query
     * @return List of matching macros
     */
    suspend fun searchMacros(query: String): List<Macro> = withContext(Dispatchers.IO) {
        macroDao.searchMacros(query).map { it.toDomainModel() }
    }

    /**
     * Saves a new macro or updates an existing one.
     * If the macro has an existing ID, updates it. Otherwise, creates a new entry.
     * @param macro The macro to save
     * @return The saved macro with updated metadata
     */
    suspend fun saveMacro(macro: Macro): Macro = withContext(Dispatchers.IO) {
        val isNew = macroDao.getMacroById(macro.id) == null
        val now = System.currentTimeMillis()
        
        // Create or update the macro entity
        val entity = MacroEntity(
            id = if (isNew) macro.id else macro.id,
            name = macro.name,
            description = macro.description,
            createdAt = if (isNew) now else macro.createdAt,
            updatedAt = now,
            stepCount = macro.steps.size
        )
        
        macroDao.insertMacro(entity)
        
        // Delete existing steps if updating, then insert new steps
        if (!isNew) {
            macroDao.deleteStepsForMacro(macro.id)
        }
        
        // Insert all steps with the macro ID
        val stepEntities = macro.steps.mapIndexed { index, step ->
            step.toEntity(macro.id, index)
        }
        macroDao.insertSteps(stepEntities)
        
        // Return the saved macro
        macro.copy(
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt
        )
    }

    /**
     * Deletes a macro and all its steps.
     * @param id The ID of the macro to delete
     */
    suspend fun deleteMacro(id: String) = withContext(Dispatchers.IO) {
        macroDao.deleteMacroById(id)
    }

    /**
     * Gets the total count of macros.
     * @return Number of macros in the database
     */
    suspend fun getMacroCount(): Int = withContext(Dispatchers.IO) {
        macroDao.getMacroCount()
    }

    // ==========================================================================
    // Step Operations
    // ==========================================================================

    /**
     * Gets all steps for a macro.
     * @param macroId The ID of the parent macro
     * @return List of steps in order
     */
    suspend fun getStepsForMacro(macroId: String): List<MacroStep> = withContext(Dispatchers.IO) {
        macroDao.getStepsForMacro(macroId).map { it.toDomainModel(macroId) }
    }

    /**
     * Gets a step by its database ID.
     * @param id The step's ID
     * @return The step, or null if not found
     */
    suspend fun getStepById(id: Long): MacroStep? = withContext(Dispatchers.IO) {
        macroDao.getStepById(id)?.let { 
            it.toDomainModel(it.macroId) 
        }
    }

    // ==========================================================================
    // Entity Mapping Extensions
    // ==========================================================================

    private fun MacroEntity.toDomainModel(
        steps: List<MacroStep> = emptyList()
    ): Macro = Macro(
        id = id,
        name = name,
        description = description,
        createdAt = createdAt,
        updatedAt = updatedAt,
        steps = steps
    )

    private fun MacroStepEntity.toDomainModel(macroId: String): MacroStep = MacroStep(
        id = id,
        macroId = macroId,
        stepIndex = stepIndex,
        actionType = ActionType.fromString(actionType) ?: ActionType.TAP,
        targetDescription = targetDescription,
        targetPackage = targetPackage,
        x = x,
        y = y,
        endX = null, // Legacy compatibility
        endY = null, // Legacy compatibility
        text = text,
        duration = duration
    )

    private fun MacroStep.toEntity(macroId: String, index: Int): MacroStepEntity = MacroStepEntity(
        id = if (id == 0L) 0 else id,
        macroId = macroId,
        stepIndex = index,
        actionType = actionType.name,
        targetDescription = targetDescription,
        targetPackage = targetPackage,
        x = x,
        y = y,
        text = text,
        duration = duration
    )

    companion object {
        /**
         * Generates a new unique ID for a macro.
         */
        fun generateMacroId(): String = UUID.randomUUID().toString()
    }
}
