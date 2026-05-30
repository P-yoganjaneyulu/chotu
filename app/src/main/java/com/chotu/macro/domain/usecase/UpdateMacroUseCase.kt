package com.chotu.macro.domain.usecase

import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.Macro
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Use case for updating existing macros.
 * Provides operations for renaming and updating macro metadata.
 */
@Singleton
class UpdateMacroUseCase @Inject constructor(
    private val macroRepository: MacroRepository
) {
    /**
     * Renames a macro.
     * @param macroId The ID of the macro to rename
     * @param newName The new name
     * @return The updated macro, or null if not found
     */
    suspend fun rename(macroId: String, newName: String): Macro? {
        val macro = macroRepository.getMacroById(macroId) ?: return null
        
        val updated = macro.copy(
            name = newName,
            updatedAt = System.currentTimeMillis()
        )
        
        return macroRepository.saveMacro(updated)
    }

    /**
     * Updates macro description.
     * @param macroId The ID of the macro
     * @param description The new description
     * @return The updated macro, or null if not found
     */
    suspend fun updateDescription(macroId: String, description: String): Macro? {
        val macro = macroRepository.getMacroById(macroId) ?: return null
        
        val updated = macro.copy(
            description = description,
            updatedAt = System.currentTimeMillis()
        )
        
        return macroRepository.saveMacro(updated)
    }

    /**
     * Updates macro metadata.
     * @param macroId The ID of the macro
     * @param name New name (optional)
     * @param description New description (optional)
     * @return The updated macro, or null if not found
     */
    suspend fun update(
        macroId: String,
        name: String? = null,
        description: String? = null
    ): Macro? {
        val macro = macroRepository.getMacroById(macroId) ?: return null
        
        val updated = macro.copy(
            name = name ?: macro.name,
            description = description ?: macro.description,
            updatedAt = System.currentTimeMillis()
        )
        
        return macroRepository.saveMacro(updated)
    }

    /**
     * Duplicates a macro with a new name.
     * @param macroId The ID of the macro to duplicate
     * @param newName Name for the duplicate
     * @return The new macro, or null if original not found
     */
    suspend fun duplicate(macroId: String, newName: String): Macro? {
        val original = macroRepository.getMacroById(macroId) ?: return null
        
        val now = System.currentTimeMillis()
        val duplicate = Macro(
            id = com.chotu.macro.data.repository.MacroRepository.generateMacroId(),
            name = newName,
            description = original.description,
            createdAt = now,
            updatedAt = now,
            steps = original.steps.map { it.copy(id = 0) }
        )
        
        return macroRepository.saveMacro(duplicate)
    }
}
