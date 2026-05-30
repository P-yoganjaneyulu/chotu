package com.chotu.macro.domain.usecase

import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.Macro
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Use case for listing and managing macros.
 * Provides operations for viewing, searching, and managing saved macros.
 */
@Singleton
class ListMacrosUseCase @Inject constructor(
    private val macroRepository: MacroRepository
) {
    /**
     * Gets all saved macros.
     * @return List of all macros ordered by most recently updated
     */
    suspend fun getAllMacros(): List<Macro> {
        return macroRepository.getAllMacros()
    }

    /**
     * Gets a macro by its ID.
     * @param id The macro's unique identifier
     * @return The macro, or null if not found
     */
    suspend fun getMacroById(id: String): Macro? {
        return macroRepository.getMacroById(id)
    }

    /**
     * Gets a macro by its name.
     * @param name The macro's name
     * @return The macro, or null if not found
     */
    suspend fun getMacroByName(name: String): Macro? {
        return macroRepository.getMacroByName(name)
    }

    /**
     * Searches macros by name or description.
     * @param query Search query
     * @return List of matching macros
     */
    suspend fun searchMacros(query: String): List<Macro> {
        return macroRepository.searchMacros(query)
    }

    /**
     * Gets the total count of macros.
     * @return Number of saved macros
     */
    suspend fun getMacroCount(): Int {
        return macroRepository.getMacroCount()
    }

    /**
     * Gets macros with their full step details.
     * @param ids List of macro IDs to fetch
     * @return List of macros with steps
     */
    suspend fun getMacrosWithSteps(ids: List<String>): List<Macro> {
        return ids.mapNotNull { macroRepository.getMacroById(it) }
    }

    /**
     * Finds macros matching a prefix (for autocomplete).
     * @param prefix The search prefix
     * @param limit Maximum results to return
     * @return List of matching macros
     */
    suspend fun findByPrefix(prefix: String, limit: Int = 10): List<Macro> {
        if (prefix.isBlank()) return getAllMacros().take(limit)
        
        return macroRepository.searchMacros(prefix).take(limit)
    }
}
