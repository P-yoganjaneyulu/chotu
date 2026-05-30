package com.chotu.macro.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.chotu.macro.data.local.entity.MacroEntity
import com.chotu.macro.data.local.entity.MacroStepEntity

/**
 * Data Access Object for macro-related database operations.
 * Provides suspend functions for Room database queries and mutations.
 */
@Dao
interface MacroDao {

    // ==========================================================================
    // Macro Operations
    // ==========================================================================

    /**
     * Retrieves all macros ordered by most recently updated.
     * @return List of all macro entities
     */
    @Query("SELECT * FROM macros ORDER BY updatedAt DESC")
    suspend fun getAllMacros(): List<MacroEntity>

    /**
     * Retrieves a single macro by its ID.
     * @param id The macro's unique identifier
     * @return The macro entity, or null if not found
     */
    @Query("SELECT * FROM macros WHERE id = :id")
    suspend fun getMacroById(id: String): MacroEntity?

    /**
     * Retrieves a macro by its name (case-insensitive).
     * @param name The macro's name
     * @return The macro entity, or null if not found
     */
    @Query("SELECT * FROM macros WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getMacroByName(name: String): MacroEntity?

    /**
     * Searches macros by name or description.
     * @param query Search query to match against name or description
     * @return List of matching macro entities
     */
    @Query("SELECT * FROM macros WHERE name LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%' ORDER BY updatedAt DESC")
    suspend fun searchMacros(query: String): List<MacroEntity>

    /**
     * Inserts a new macro into the database.
     * Uses REPLACE strategy to overwrite existing macros with same ID.
     * @param macro The macro entity to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMacro(macro: MacroEntity)

    /**
     * Updates an existing macro.
     * @param macro The macro entity with updated values
     */
    @Update
    suspend fun updateMacro(macro: MacroEntity)

    /**
     * Deletes a macro and all its associated steps (cascade delete).
     * @param macro The macro entity to delete
     */
    @Delete
    suspend fun deleteMacro(macro: MacroEntity)

    /**
     * Deletes a macro by its ID.
     * @param id The ID of the macro to delete
     */
    @Query("DELETE FROM macros WHERE id = :id")
    suspend fun deleteMacroById(id: String)

    /**
     * Gets the count of all macros.
     * @return Total number of macros
     */
    @Query("SELECT COUNT(*) FROM macros")
    suspend fun getMacroCount(): Int

    // ==========================================================================
    // Macro Step Operations
    // ==========================================================================

    /**
     * Retrieves all steps for a specific macro, ordered by step index.
     * @param macroId The ID of the parent macro
     * @return List of step entities in order
     */
    @Query("SELECT * FROM macro_steps WHERE macroId = :macroId ORDER BY stepIndex ASC")
    suspend fun getStepsForMacro(macroId: String): List<MacroStepEntity>

    /**
     * Retrieves a single step by its ID.
     * @param id The step's auto-generated ID
     * @return The step entity, or null if not found
     */
    @Query("SELECT * FROM macro_steps WHERE id = :id")
    suspend fun getStepById(id: Long): MacroStepEntity?

    /**
     * Inserts a new step into the database.
     * @param step The step entity to insert
     * @return The auto-generated ID of the inserted step
     */
    @Insert
    suspend fun insertStep(step: MacroStepEntity): Long

    /**
     * Inserts multiple steps in a batch operation.
     * @param steps List of step entities to insert
     */
    @Insert
    suspend fun insertSteps(steps: List<MacroStepEntity>)

    /**
     * Deletes a step by its ID.
     * @param id The ID of the step to delete
     */
    @Query("DELETE FROM macro_steps WHERE id = :id")
    suspend fun deleteStepById(id: Long)

    /**
     * Deletes all steps for a specific macro.
     * @param macroId The ID of the parent macro
     */
    @Query("DELETE FROM macro_steps WHERE macroId = :macroId")
    suspend fun deleteStepsForMacro(macroId: String)

    /**
     * Gets the count of steps for a specific macro.
     * @param macroId The ID of the parent macro
     * @return Number of steps in the macro
     */
    @Query("SELECT COUNT(*) FROM macro_steps WHERE macroId = :macroId")
    suspend fun getStepCount(macroId: String): Int

    /**
     * Gets the last step index for a macro.
     * @param macroId The ID of the parent macro
     * @return The highest step index, or -1 if no steps exist
     */
    @Query("SELECT COALESCE(MAX(stepIndex), -1) FROM macro_steps WHERE macroId = :macroId")
    suspend fun getLastStepIndex(macroId: String): Int
}
