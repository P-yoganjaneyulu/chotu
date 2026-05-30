package com.chotu.behavior

import android.util.Log
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.LinkedBlockingQueue
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bulkhead pattern implementation for skill/behavior execution.
 * 
 * Limits concurrent behavior executions to prevent resource exhaustion
 * and cascading failures across the behavior engine. Uses a semaphore
 * for concurrency control and a bounded queue for overflow.
 * 
 * @property maxConcurrentExecutions Maximum number of concurrent executions allowed
 * @property maxQueuedExecutions Maximum number of executions that can be queued when slots are full
 */
@Singleton
class SkillBulkhead @Inject constructor(
    private val maxConcurrentExecutions: Int = DEFAULT_MAX_CONCURRENT,
    private val maxQueuedExecutions: Int = DEFAULT_MAX_QUEUED
) {
    
    companion object {
        private const val TAG = "SkillBulkhead"
        private const val DEFAULT_MAX_CONCURRENT = 3
        private const val DEFAULT_MAX_QUEUED = 10
    }
    
    private val semaphore = Semaphore(maxConcurrentExecutions)
    private val queue = LinkedBlockingQueue<BehaviorContext>(maxQueuedExecutions)
    
    /**
     * Context for behavior execution tracking.
     */
    data class BehaviorContext(
        val skillId: String,
        val input: String,
        val timestamp: Long = System.currentTimeMillis()
    )
    
    /**
     * Result of bulkhead-protected execution.
     */
    data class BulkheadResult<T>(
        val success: Boolean,
        val result: T? = null,
        val error: String? = null,
        val executionMethod: ExecutionMethod
    )
    
    /**
     * Execution method indicating how the behavior was handled.
     */
    enum class ExecutionMethod {
        /** Executed immediately as a slot was available */
        DIRECT,
        
        /** Queued and will execute when a slot becomes available */
        QUEUED,
        
        /** Queue full, execution rejected */
        REJECTED
    }
    
    /**
     * Execute a behavior with bulkhead protection.
     * 
     * Execution flow:
     * 1. Try to acquire a permit immediately
     * 2. If available: execute directly and release permit
     * 3. If not available: try to queue the request
     * 4. If queue has space: wait for permit, execute, remove from queue
     * 5. If queue full: reject the execution
     * 
     * @param context The behavior execution context
     * @param operation The suspend operation to execute
     * @return BulkheadResult with execution method and result/error
     */
    suspend fun <T> execute(
        context: BehaviorContext,
        operation: suspend () -> T
    ): BulkheadResult<T> {
        Log.v(TAG, "execute: skillId=${context.skillId}, queueSize=${queue.size}, available=${availableSlots()}")
        
        // Try to acquire permit immediately
        if (semaphore.tryAcquire()) {
            // Permit acquired, execute directly
            return try {
                val result = operation()
                BulkheadResult(
                    success = true,
                    result = result,
                    executionMethod = ExecutionMethod.DIRECT
                )
            } catch (e: Exception) {
                Log.e(TAG, "Direct execution failed for ${context.skillId}", e)
                BulkheadResult(
                    success = false,
                    error = e.message,
                    executionMethod = ExecutionMethod.DIRECT
                )
            } finally {
                semaphore.release()
            }
        }
        
        // No permit available, try to queue
        if (!queue.offer(context)) {
            // Queue full, reject
            Log.w(TAG, "BulkheadFullException: skillId=${context.skillId}, queue full (max=$maxQueuedExecutions)")
            return BulkheadResult(
                success = false,
                error = "BulkheadFullException: Behavior execution queue full (max=$maxQueuedExecutions)",
                executionMethod = ExecutionMethod.REJECTED
            )
        }
        
        Log.v(TAG, "Queued skillId=${context.skillId}, queueSize=${queue.size}")
        
        // Queue successful, wait for permit
        return semaphore.withPermit {
            // Remove from queue before executing
            queue.remove(context)
            
            try {
                val result = operation()
                BulkheadResult(
                    success = true,
                    result = result,
                    executionMethod = ExecutionMethod.QUEUED
                )
            } catch (e: Exception) {
                Log.e(TAG, "Queued execution failed for ${context.skillId}", e)
                BulkheadResult(
                    success = false,
                    error = e.message,
                    executionMethod = ExecutionMethod.QUEUED
                )
            }
        }
    }
    
    /**
     * Execute with fallback when bulkhead is full or fails.
     * 
     * @param context The behavior execution context
     * @param operation The primary operation to execute
     * @param fallback Fallback operation to execute if primary fails/is rejected
     * @return BulkheadResult from either primary or fallback operation
     */
    suspend fun <T> executeWithFallback(
        context: BehaviorContext,
        operation: suspend () -> T,
        fallback: suspend () -> T
    ): BulkheadResult<T> {
        val result = execute(context, operation)
        
        if (!result.success) {
            Log.v(TAG, "Primary failed for ${context.skillId}, executing fallback")
            return try {
                val fallbackResult = fallback()
                BulkheadResult(
                    success = true,
                    result = fallbackResult,
                    error = result.error,
                    executionMethod = result.executionMethod
                )
            } catch (e: Exception) {
                Log.e(TAG, "Fallback also failed for ${context.skillId}", e)
                BulkheadResult(
                    success = false,
                    error = "Primary failed: ${result.error}, Fallback failed: ${e.message}",
                    executionMethod = result.executionMethod
                )
            }
        }
        
        return result
    }
    
    /**
     * Get current number of items in the queue.
     */
    fun queueSize(): Int = queue.size
    
    /**
     * Get number of currently available execution slots.
     */
    fun availableSlots(): Int = maxConcurrentExecutions - semaphore.availablePermits
    
    /**
     * Check if bulkhead has capacity for direct execution.
     */
    fun hasCapacity(): Boolean = semaphore.availablePermits > 0
    
    /**
     * Check if queue has space for additional requests.
     */
    fun hasQueueSpace(): Boolean = queue.remainingCapacity() > 0
    
    /**
     * Get total capacity (concurrent + queued).
     */
    fun totalCapacity(): Int = maxConcurrentExecutions + maxQueuedExecutions
    
    /**
     * Get current load (active + queued).
     */
    fun currentLoad(): Int = (maxConcurrentExecutions - semaphore.availablePermits) + queue.size
    
    /**
     * Clear all queued executions.
     */
    fun clearQueue() {
        queue.clear()
        Log.d(TAG, "Queue cleared")
    }
    
    /**
     * Get bulkhead status for monitoring.
     */
    fun getStatus(): BulkheadStatus {
        return BulkheadStatus(
            maxConcurrent = maxConcurrentExecutions,
            maxQueued = maxQueuedExecutions,
            activeExecutions = maxConcurrentExecutions - semaphore.availablePermits,
            queuedExecutions = queue.size,
            availableSlots = availableSlots()
        )
    }
    
    /**
     * Status snapshot for monitoring.
     */
    data class BulkheadStatus(
        val maxConcurrent: Int,
        val maxQueued: Int,
        val activeExecutions: Int,
        val queuedExecutions: Int,
        val availableSlots: Int
    )
}
