package com.chotu.macro.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing a single step within a macro.
 * Each step captures a user action (tap, swipe, type, etc.) that can be replayed.
 *
 * @property id Auto-generated primary key for the step
 * @property macroId Foreign key linking to the parent macro
 * @property stepIndex Position of this step within the macro (0-indexed)
 * @property actionType Type of action (TAP, SWIPE, TYPE, LAUNCH, BACK, HOME)
 * @property targetDescription Human-readable description of the target element
 * @property targetPackage Package name of the app targeted (null for system actions)
 * @property x X coordinate for tap/swipe actions (null for text-based actions)
 * @property y Y coordinate for tap/swipe actions (null for text-based actions)
 * @property text Text content for TYPE actions (null for other action types)
 * @property duration Duration in milliseconds for swipe/long-press actions
 */
@Entity(
    tableName = "macro_steps",
    foreignKeys = [
        ForeignKey(
            entity = MacroEntity::class,
            parentColumns = ["id"],
            childColumns = ["macroId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["macroId"])]
)
data class MacroStepEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val macroId: String,
    val stepIndex: Int,
    val actionType: String,
    val targetDescription: String,
    val targetPackage: String?,
    val x: Int?,
    val y: Int?,
    val text: String?,
    val duration: Long?
)
