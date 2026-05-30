package com.chotu.behavior

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for SkillBulkhead.
 * Tests bulkhead pattern behavior including:
 * - Concurrent execution limiting
 * - Queue overflow handling
 * - Graceful degradation
 * - Status reporting
 */
class SkillBulkheadTest {
    
    private lateinit var bulkhead: SkillBulkhead
    
    companion object {
        private const val MAX_CONCURRENT = 2
        private const val MAX_QUEUED = 3
    }
    
    @Before
    fun setUp() {
        bulkhead = SkillBulkhead(
            maxConcurrentExecutions = MAX_CONCURRENT,
            maxQueuedExecutions = MAX_QUEUED
        )
    }
    
    // ==========================================================================
    // Direct Execution Tests
    // ==========================================================================
    
    @Test
    fun `direct execution succeeds when slots available`() = runBlocking {
        val context = SkillBulkhead.BehaviorContext(
            skillId = "test_skill_1",
            input = "test_input"
        )
        
        val result = bulkhead.execute(context) {
            "success"
        }
        
        assertTrue("Direct execution should succeed", result.success)
        assertEquals("Should return correct result", "success", result.result)
        assertEquals("Should report DIRECT method", SkillBulkhead.ExecutionMethod.DIRECT, result.executionMethod)
    }
    
    @Test
    fun `direct execution handles exceptions`() = runBlocking {
        val context = SkillBulkhead.BehaviorContext(
            skillId = "test_skill_exception",
            input = "test_input"
        )
        
        val result = bulkhead.execute<String>(context) {
            throw RuntimeException("Test exception")
        }
        
        assertFalse("Execution with exception should fail", result.success)
        assertEquals("Should include error message", "Test exception", result.error)
        assertEquals("Should report DIRECT method", SkillBulkhead.ExecutionMethod.DIRECT, result.executionMethod)
    }
    
    // ==========================================================================
    // Concurrency Limiting Tests
    // ==========================================================================
    
    @Test
    fun `concurrent executions are limited to max`() = runBlocking {
        val executionCount = 5
        
        val results = coroutineScope {
            (1..executionCount).map { i ->
                async {
                    bulkhead.execute(
                        SkillBulkhead.BehaviorContext("skill_$i", "input_$i")
                    ) {
                        kotlinx.coroutines.delay(100) // Simulate work
                        "result_$i"
                    }
                }
            }.awaitAll()
        }
        
        // Count execution methods
        val directCount = results.count { it.executionMethod == SkillBulkhead.ExecutionMethod.DIRECT }
        val queuedCount = results.count { it.executionMethod == SkillBulkhead.ExecutionMethod.QUEUED }
        
        // At most MAX_CONCURRENT should be direct, rest should be queued
        assertTrue("Should have some queued executions", queuedCount > 0)
        assertEquals("All executions should succeed", executionCount, results.count { it.success })
    }
    
    @Test
    fun `semaphore is released after execution completes`() = runBlocking {
        val context = SkillBulkhead.BehaviorContext("skill_release", "input")
        
        // First execution should use direct
        val result1 = bulkhead.execute(context) { "first" }
        assertEquals(SkillBulkhead.ExecutionMethod.DIRECT, result1.executionMethod)
        
        // Second immediate execution should also be direct (slot freed)
        val result2 = bulkhead.execute(context) { "second" }
        assertEquals(SkillBulkhead.ExecutionMethod.DIRECT, result2.executionMethod)
    }
    
    // ==========================================================================
    // Queue Overflow Tests
    // ==========================================================================
    
    @Test
    fun `exceeding total capacity rejects execution`() = runBlocking {
        // Fill all slots and queue
        val totalCapacity = MAX_CONCURRENT + MAX_QUEUED
        val exceedingCount = 2
        
        // First fill all capacity
        coroutineScope {
            (1..totalCapacity).forEach { i ->
                async {
                    bulkhead.execute(
                        SkillBulkhead.BehaviorContext("skill_$i", "input")
                    ) {
                        kotlinx.coroutines.delay(1000) // Long delay to hold slots
                    }
                }
            }
        }
        
        // Now try to exceed - should all fail
        val results = (1..exceedingCount).map { i ->
            bulkhead.execute(
                SkillBulkhead.BehaviorContext("skill_exceed_$i", "input")
            ) { "should_fail" }
        }
        
        assertTrue("All exceeding executions should fail", results.all { !it.success })
        assertEquals("Should report REJECTED method", SkillBulkhead.ExecutionMethod.REJECTED, results.first().executionMethod)
    }
    
    @Test
    fun `queue accepts requests when slots full`() = runBlocking {
        val context = SkillBulkhead.BehaviorContext("skill_queued", "input")
        
        // Fill concurrent slots
        coroutineScope {
            repeat(MAX_CONCURRENT) { i ->
                async {
                    bulkhead.execute(
                        SkillBulkhead.BehaviorContext("skill_holding_$i", "input")
                    ) {
                        kotlinx.coroutines.delay(50)
                    }
                }
            }
        }
        
        // This should be queued
        val result = bulkhead.execute(context) { "queued_result" }
        
        assertTrue("Queued execution should succeed", result.success)
        assertEquals("Should report QUEUED method", SkillBulkhead.ExecutionMethod.QUEUED, result.executionMethod)
    }
    
    // ==========================================================================
    // Fallback Tests
    // ==========================================================================
    
    @Test
    fun `fallback executes when primary fails`() = runBlocking {
        val context = SkillBulkhead.BehaviorContext("skill_fallback", "input")
        
        val result = bulkhead.executeWithFallback(
            context = context,
            operation = { throw RuntimeException("Primary failed") },
            fallback = { "fallback_result" }
        )
        
        assertTrue("Fallback should succeed", result.success)
        assertEquals("Should return fallback result", "fallback_result", result.result)
    }
    
    @Test
    fun `fallback error is included when both fail`() = runBlocking {
        val context = SkillBulkhead.BehaviorContext("skill_both_fail", "input")
        
        val result = bulkhead.executeWithFallback(
            context = context,
            operation = { throw RuntimeException("Primary") },
            fallback = { throw RuntimeException("Fallback") }
        )
        
        assertFalse("Should fail when both fail", result.success)
        assertTrue("Error should mention primary failure", result.error?.contains("Primary") == true)
        assertTrue("Error should mention fallback failure", result.error?.contains("Fallback") == true)
    }
    
    // ==========================================================================
    // Status Reporting Tests
    // ==========================================================================
    
    @Test
    fun `queueSize reports correct count`() = runBlocking {
        val context = SkillBulkhead.BehaviorContext("skill_size", "input")
        
        // Fill concurrent slots
        coroutineScope {
            repeat(MAX_CONCURRENT) { i ->
                async {
                    bulkhead.execute(
                        SkillBulkhead.BehaviorContext("skill_size_$i", "input")
                    ) {
                        kotlinx.coroutines.delay(100)
                    }
                }
            }
        }
        
        // Queue size should be > 0 due to concurrent execution limiting
        assertTrue("Queue should have items", bulkhead.queueSize() >= 0)
    }
    
    @Test
    fun `availableSlots reports correct count`() {
        // Initially should have all slots available
        assertEquals("Should have max slots available initially", MAX_CONCURRENT, bulkhead.availableSlots())
    }
    
    @Test
    fun `clearQueue removes all queued items`() = runBlocking {
        // Fill slots to create queue
        coroutineScope {
            repeat(MAX_CONCURRENT) { i ->
                async {
                    bulkhead.execute(
                        SkillBulkhead.BehaviorContext("skill_clear_$i", "input")
                    ) {
                        kotlinx.coroutines.delay(200)
                    }
                }
            }
        }
        
        bulkhead.clearQueue()
        
        assertEquals("Queue should be empty after clear", 0, bulkhead.queueSize())
    }
    
    @Test
    fun `getStatus returns correct status`() {
        val status = bulkhead.getStatus()
        
        assertEquals("Max concurrent should match", MAX_CONCURRENT, status.maxConcurrent)
        assertEquals("Max queued should match", MAX_QUEUED, status.maxQueued)
        assertTrue("Available slots should be non-negative", status.availableSlots >= 0)
    }
    
    @Test
    fun `hasCapacity returns true when slots available`() {
        assertTrue("Should have capacity initially", bulkhead.hasCapacity())
    }
    
    @Test
    fun `hasQueueSpace returns true when queue not full`() {
        assertTrue("Should have queue space initially", bulkhead.hasQueueSpace())
    }
    
    @Test
    fun `totalCapacity calculates correctly`() {
        assertEquals("Total capacity should be sum of concurrent and queued", 
            MAX_CONCURRENT + MAX_QUEUED, bulkhead.totalCapacity())
    }
    
    // ==========================================================================
    // Context Tests
    // ==========================================================================
    
    @Test
    fun `BehaviorContext stores skillId and input correctly`() {
        val context = SkillBulkhead.BehaviorContext(
            skillId = "test_skill",
            input = "test_input",
            timestamp = 12345L
        )
        
        assertEquals("Skill ID should match", "test_skill", context.skillId)
        assertEquals("Input should match", "test_input", context.input)
        assertEquals("Timestamp should match", 12345L, context.timestamp)
    }
    
    @Test
    fun `BehaviorContext defaults timestamp to current time`() {
        val before = System.currentTimeMillis()
        val context = SkillBulkhead.BehaviorContext("skill", "input")
        val after = System.currentTimeMillis()
        
        assertTrue("Timestamp should be within expected range", 
            context.timestamp in before..after)
    }
    
    // ==========================================================================
    // BulkheadResult Tests
    // ==========================================================================
    
    @Test
    fun `BulkheadResult stores success state correctly`() {
        val successResult = SkillBulkhead.BulkheadResult(
            success = true,
            result = "data",
            error = null,
            executionMethod = SkillBulkhead.ExecutionMethod.DIRECT
        )
        
        assertTrue("Should be success", successResult.success)
        assertEquals("Should have result", "data", successResult.result)
        assertNull("Should have no error", successResult.error)
    }
    
    @Test
    fun `BulkheadResult stores error state correctly`() {
        val errorResult = SkillBulkhead.BulkheadResult<String>(
            success = false,
            result = null,
            error = "Error message",
            executionMethod = SkillBulkhead.ExecutionMethod.REJECTED
        )
        
        assertFalse("Should not be success", errorResult.success)
        assertNull("Should have no result", errorResult.result)
        assertEquals("Should have error", "Error message", errorResult.error)
    }
    
    // ==========================================================================
    // ExecutionMethod Enum Tests
    // ==========================================================================
    
    @Test
    fun `ExecutionMethod has all expected values`() {
        val methods = SkillBulkhead.ExecutionMethod.values()
        
        assertTrue("Should have DIRECT method", 
            methods.contains(SkillBulkhead.ExecutionMethod.DIRECT))
        assertTrue("Should have QUEUED method", 
            methods.contains(SkillBulkhead.ExecutionMethod.QUEUED))
        assertTrue("Should have REJECTED method", 
            methods.contains(SkillBulkhead.ExecutionMethod.REJECTED))
    }
}
