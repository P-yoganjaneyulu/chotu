package com.chotu.core.memory

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result wrapper for database operations to handle exceptions properly.
 */
sealed class EpisodicDbResult<out T> {
    data class Success<T>(val data: T) : EpisodicDbResult<T>()
    data class Error(val exception: Throwable) : EpisodicDbResult<Nothing>()
}

/**
 * ENCRYPTION VERIFICATION (per enhancement_plan §2):
 * 
 * EpisodicMemory data is encrypted at rest via SQLCipher.
 * 
 * Implementation details:
 * - SQLCipher 4.5.4 (net.zetetic:android-database-sqlcipher:4.5.4)
 * - Key generated using java.security.SecureRandom (32 bytes)
 * - Key stored in EncryptedSharedPreferences (AES256-GCM)
 * - Master key from Android Keystore
 * 
 * Database setup in MemoryModule:
 * - SupportFactory(key) wraps Room database
 * - .openHelperFactory(factory) enables encryption
 * 
 * This ensures all task history and execution logs are encrypted on device.
 */

// FIX Issue #4: Add index on timestamp column for better query performance
@Entity(
    tableName = "task_history",
    indices = [Index(value = ["timestamp"])]
)
data class TaskHistoryEntity(
    @PrimaryKey val taskId: String,
    val goal: String,
    val success: Boolean,
    val stepsExecuted: Int,
    val durationMs: Long,
    val failureReason: String? = null,
    val skillUsed: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isActive: Boolean = false,
    val botResponse: String? = null
)

@Entity(
    tableName = "execution_logs",
    foreignKeys = [
        ForeignKey(
            entity = TaskHistoryEntity::class,
            parentColumns = ["taskId"],
            // FIX Issue #7: Rename child column to taskId to match parent for proper FK reference
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    // FIX Issue #7: Add index on taskId for foreign key performance
    indices = [Index(value = ["taskId"])]
)
data class ExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val logId: Long = 0,
    // FIX Issue #7: Rename sessionId to taskId for proper foreign key relationship
    val taskId: String,
    val timestamp: Long,
    val tag: String,
    val message: String
)

@Dao
interface EpisodicDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskHistoryEntity)

    @Query("SELECT * FROM task_history ORDER BY timestamp DESC LIMIT :limit OFFSET :offset")
    suspend fun getRecentTasks(limit: Int, offset: Int): List<TaskHistoryEntity>

    @Query("SELECT * FROM task_history WHERE taskId = :taskId")
    suspend fun getTaskById(taskId: String): TaskHistoryEntity?

    @Query("DELETE FROM task_history WHERE taskId = :taskId")
    suspend fun deleteTaskById(taskId: String)

    @Query("SELECT * FROM task_history WHERE success = 0 ORDER BY timestamp DESC LIMIT 20")
    suspend fun getFailedTasks(): List<TaskHistoryEntity>

    @Query("DELETE FROM task_history WHERE timestamp < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("SELECT COUNT(*) FROM task_history WHERE timestamp > :since")
    suspend fun countTasksSince(since: Long): Int
}

@Dao
interface ExecutionLogDao {
    @Insert
    suspend fun insertLog(log: ExecutionLogEntity)

    @Insert
    suspend fun insertLogs(logs: List<ExecutionLogEntity>)

    // FIX Issue #7: Updated to use taskId instead of sessionId
    @Query("SELECT * FROM execution_logs WHERE taskId = :taskId ORDER BY timestamp ASC")
    suspend fun getLogsForSession(taskId: String): List<ExecutionLogEntity>

    // FIX Issue #7: Updated to use taskId instead of sessionId
    @Query("DELETE FROM execution_logs WHERE taskId = :taskId")
    suspend fun deleteLogsForSession(taskId: String)
}

@Singleton
class EpisodicMemory @Inject constructor(
    private val episodicDao: EpisodicDao,
    private val executionLogDao: ExecutionLogDao
) {
    suspend fun insertTask(task: TaskHistoryEntity): EpisodicDbResult<Unit> {
        return try {
            episodicDao.insertTask(task)
            EpisodicDbResult.Success(Unit)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    suspend fun getRecentTasks(limit: Int = 50, offset: Int = 0): EpisodicDbResult<List<TaskHistoryEntity>> {
        return try {
            val tasks = episodicDao.getRecentTasks(limit, offset)
            EpisodicDbResult.Success(tasks)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    suspend fun getTaskById(taskId: String): EpisodicDbResult<TaskHistoryEntity?> {
        return try {
            val task = episodicDao.getTaskById(taskId)
            EpisodicDbResult.Success(task)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    suspend fun getFailedTasks(): EpisodicDbResult<List<TaskHistoryEntity>> {
        return try {
            val tasks = episodicDao.getFailedTasks()
            EpisodicDbResult.Success(tasks)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    suspend fun purgeOldEntries(): EpisodicDbResult<Unit> {
        return try {
            val cutoff = System.currentTimeMillis() - RETENTION_MS
            episodicDao.deleteOlderThan(cutoff)
            EpisodicDbResult.Success(Unit)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    suspend fun countTasksSince(since: Long): EpisodicDbResult<Int> {
        return try {
            val count = episodicDao.countTasksSince(since)
            EpisodicDbResult.Success(count)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    /**
     * Insert log - wrapped with Result type.
     */
    suspend fun insertLog(log: ExecutionLogEntity): EpisodicDbResult<Unit> {
        return try {
            executionLogDao.insertLog(log)
            EpisodicDbResult.Success(Unit)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    /**
     * Insert multiple logs in a single transaction.
     * FIX Issue #3: Batch insert via ExecutionLogDao.
     */
    suspend fun insertLogs(logs: List<ExecutionLogEntity>): EpisodicDbResult<Unit> {
        return try {
            executionLogDao.insertLogs(logs)
            EpisodicDbResult.Success(Unit)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    suspend fun getLogsForSession(taskId: String): EpisodicDbResult<List<ExecutionLogEntity>> {
        return try {
            val logs = executionLogDao.getLogsForSession(taskId)
            EpisodicDbResult.Success(logs)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    /**
     * Delete logs for session - wrapped with Result type.
     * FIX Issue #7: Updated to use taskId instead of sessionId
     */
    suspend fun deleteLogsForSession(taskId: String): EpisodicDbResult<Unit> {
        return try {
            executionLogDao.deleteLogsForSession(taskId)
            EpisodicDbResult.Success(Unit)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    /**
     * Delete task and its logs - wrapped with Result type.
     */
    suspend fun deleteTask(taskId: String): EpisodicDbResult<Unit> {
        return try {
            executionLogDao.deleteLogsForSession(taskId)
            episodicDao.deleteTaskById(taskId)
            EpisodicDbResult.Success(Unit)
        } catch (e: Exception) {
            EpisodicDbResult.Error(e)
        }
    }

    companion object {
        private const val RETENTION_DAYS = 30L
        private const val RETENTION_MS = RETENTION_DAYS * 24 * 60 * 60 * 1000
    }
}
