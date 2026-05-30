package com.chotu.core.memory

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

// Note: VLM cache removed - using Groq LLM instead

@Database(
    entities = [
        TaskHistoryEntity::class,
        UserProfileEntity::class,
        SkillPackEntity::class,
        ExecutionLogEntity::class
    ],
    version = 4,
    exportSchema = true
)
@AutoMigration(from = 3, to = 4)
abstract class ChotuDatabase : RoomDatabase() {
    abstract fun episodicDao(): EpisodicDao
    abstract fun semanticDao(): SemanticDao
    abstract fun skillDao(): SkillDao
    abstract fun executionLogDao(): ExecutionLogDao

    companion object {
        const val DATABASE_NAME = "chotu.db"
    }
}
