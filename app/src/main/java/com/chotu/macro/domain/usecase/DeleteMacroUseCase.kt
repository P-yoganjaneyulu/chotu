package com.chotu.macro.domain.usecase

import com.chotu.macro.data.repository.MacroRepository
import com.chotu.macro.domain.model.Macro
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Use case for deleting macros.
 * Provides operations for removing saved macros.
 */
@Singleton
class DeleteMacroUseCase @Inject constructor(
    private val macroRepository: MacroRepository
) {
    /**
     * Deletes a macro by its ID.
     * @param id The ID of the macro to delete
     * @return true if deleted successfully
     */
    suspend fun deleteById(id: String): Boolean {
        return try {
            macroRepository.deleteMacro(id)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Deletes a macro by its name.
     * @param name The name of the macro to delete
     * @return true if deleted successfully, false if macro not found
     */
    suspend fun deleteByName(name: String): Boolean {
        val macro = macroRepository.getMacroByName(name) ?: return false
        return try {
            macroRepository.deleteMacro(macro.id)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Deletes multiple macros by their IDs.
     * @param ids List of macro IDs to delete
     * @return Number of macros deleted
     */
    suspend fun deleteMultiple(ids: List<String>): Int {
        var deleted = 0
        for (id in ids) {
            if (deleteById(id)) deleted++
        }
        return deleted
    }

    /**
     * Deletes all macros.
     * @return Number of macros deleted
     */
    suspend fun deleteAll(): Int {
        val macros = macroRepository.getAllMacros()
        var deleted = 0
        for (macro in macros) {
            if (deleteById(macro.id)) deleted++
        }
        return deleted
    }
}
