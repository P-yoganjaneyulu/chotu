package com.chotu.core.memory

import com.chotu.resilience.CircuitBreakerRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central memory system orchestrating all memory tiers.
 * Uses circuit breaker pattern per enhancement_plan §3 for resilience.
 */
@Singleton
class MemorySystem @Inject constructor(
    val working: WorkingMemory,
    val episodic: EpisodicMemory,
    val semantic: SemanticMemory,
    val skill: SkillMemory
) {
    private val circuitBreakerRegistry = CircuitBreakerRegistry
    private val memoryCircuitBreaker
        get() = circuitBreakerRegistry.getForModel("memory")

    companion object {
        private const val TAG = "MemorySystem"
    }

    /**
     * Store task in episodic memory with circuit breaker protection.
     * Fallback: Log warning and continue without storing.
     */
    suspend fun storeTask(task: TaskHistoryEntity): Result<Unit> = withContext(Dispatchers.IO) {
        memoryCircuitBreaker.execute(
            fallback = {
                android.util.Log.w(TAG, "Circuit open - skipping task storage for: ${task.taskId}")
                Unit
            },
            operation = {
                val result = episodic.insertTask(task)
                when (result) {
                    is EpisodicDbResult.Success -> Unit
                    is EpisodicDbResult.Error -> throw result.exception
                }
            }
        )
    }

    /**
     * Retrieve recent tasks with circuit breaker protection.
     * Fallback: Return empty list on circuit open.
     */
    suspend fun getRecentTasks(): Result<List<TaskHistoryEntity>> = withContext(Dispatchers.IO) {
        memoryCircuitBreaker.execute(
            fallback = {
                android.util.Log.w(TAG, "Circuit open - returning empty task list")
                emptyList()
            },
            operation = {
                val result = episodic.getRecentTasks()
                when (result) {
                    is EpisodicDbResult.Success -> result.data
                    is EpisodicDbResult.Error -> throw result.exception
                }
            }
        )
    }

    /**
     * Get failed tasks with circuit breaker protection.
     * Fallback: Return empty list on circuit open.
     */
    suspend fun getFailedTasks(): Result<List<TaskHistoryEntity>> = withContext(Dispatchers.IO) {
        memoryCircuitBreaker.execute(
            fallback = {
                android.util.Log.w(TAG, "Circuit open - returning empty failed task list")
                emptyList()
            },
            operation = {
                val result = episodic.getFailedTasks()
                when (result) {
                    is EpisodicDbResult.Success -> result.data
                    is EpisodicDbResult.Error -> throw result.exception
                }
            }
        )
    }

    /**
     * Store semantic memory with circuit breaker protection.
     * Fallback: Log warning and continue without storing.
     */
    suspend fun storeSemantic(entity: SemanticEntity): Result<Unit> = withContext(Dispatchers.IO) {
        memoryCircuitBreaker.execute(
            fallback = {
                android.util.Log.w(TAG, "Circuit open - skipping semantic storage for: ${entity.id}")
                Unit
            },
            operation = {
                val result = semantic.insert(entity)
                when (result) {
                    is SemanticDbResult.Success -> Unit
                    is SemanticDbResult.Error -> throw result.exception
                }
            }
        )
    }

    /**
     * Query semantic memory with circuit breaker protection.
     * Fallback: Return empty results on circuit open.
     */
    suspend fun querySemantic(query: String, limit: Int = 10): Result<List<SemanticEntity>> = withContext(Dispatchers.IO) {
        memoryCircuitBreaker.execute(
            fallback = {
                android.util.Log.w(TAG, "Circuit open - returning empty semantic results")
                emptyList()
            },
            operation = {
                val result = semantic.search(query, limit)
                when (result) {
                    is SemanticDbResult.Success -> result.data
                    is SemanticDbResult.Error -> throw result.exception
                }
            }
        )
    }

    /**
     * Clear all working memory with circuit breaker protection.
     */
    suspend fun clearWorkingMemory(): Result<Unit> = withContext(Dispatchers.IO) {
        memoryCircuitBreaker.execute(
            fallback = {
                android.util.Log.w(TAG, "Circuit open - skipping working memory clear")
                Unit
            },
            operation = {
                try {
                    working.clear()
                    Unit
                } catch (e: Exception) {
                    throw e
                }
            }
        )
    }

    /**
     * Get circuit breaker metrics for monitoring.
     */
    fun getCircuitMetrics() = memoryCircuitBreaker.getMetrics()
}
