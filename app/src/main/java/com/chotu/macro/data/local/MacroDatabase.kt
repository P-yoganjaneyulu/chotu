package com.chotu.macro.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.chotu.macro.data.local.dao.MacroDao
import com.chotu.macro.data.local.entity.MacroEntity
import com.chotu.macro.data.local.entity.MacroStepEntity

/**
 * Room database for the Macro system.
 * Contains tables for storing macros and their associated steps.
 */
@Database(
    entities = [
        MacroEntity::class,
        MacroStepEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class MacroDatabase : RoomDatabase() {
    
    /**
     * Returns the DAO for macro operations.
     */
    abstract fun macroDao(): MacroDao
    
    companion object {
        const val DATABASE_NAME = "chotu_macros.db"
    }
}
