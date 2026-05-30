package com.chotu.macro.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity representing a saved macro in the database.
 * Contains metadata about the macro rather than the actual steps.
 *
 * @property id Unique identifier for the macro (UUID)
 * @property name User-friendly name for the macro
 * @property description Optional description of what the macro does
 * @property createdAt Timestamp when the macro was created (milliseconds since epoch)
 * @property updatedAt Timestamp when the macro was last modified
 * @property stepCount Number of steps in the macro
 */
@Entity(tableName = "macros")
data class MacroEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long,
    val stepCount: Int
)
