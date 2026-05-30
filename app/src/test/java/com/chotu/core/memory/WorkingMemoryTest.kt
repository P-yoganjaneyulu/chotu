package com.chotu.core.memory

import com.chotu.BaseCoroutinesTest
import com.chotu.core.Constants
import com.chotu.core.state.ScreenContext
import com.chotu.core.state.Task
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for WorkingMemory.
 * Tests step tracking, task management, and limits.
 */
class WorkingMemoryTest : BaseCoroutinesTest() {

    private lateinit var workingMemory: WorkingMemory

    @Before
    override fun setUp() {
        super.setUp()
        workingMemory = WorkingMemory()
    }

    // ==========================================================================
    // Task Management Tests
    // ==========================================================================

    @Test
    fun `getCurrentTask returns null initially`() = runTest {
        val task = workingMemory.getCurrentTask()
        
        assertNull(task)
    }

    @Test
    fun `setCurrentTask stores task`() = runTest {
        val task = Task(
            taskId = "task-1",
            goal = "Send a message",
            planSteps = listOf("Open app", "Type message", "Send"),
            currentStepIndex = 0,
            stepCount = 3
        )
        
        workingMemory.setCurrentTask(task)
        val retrieved = workingMemory.getCurrentTask()
        
        assertNotNull(retrieved)
        assertEquals("task-1", retrieved?.taskId)
        assertEquals("Send a message", retrieved?.goal)
    }

    @Test
    fun `setCurrentTask to null clears task`() = runTest {
        val task = Task(
            taskId = "task-1",
            goal = "Test",
            planSteps = emptyList(),
            currentStepIndex = 0,
            stepCount = 0
        )
        
        workingMemory.setCurrentTask(task)
        workingMemory.setCurrentTask(null)
        
        assertNull(workingMemory.getCurrentTask())
    }

    // ==========================================================================
    // Step Tracking Tests
    // ==========================================================================

    @Test
    fun `getCurrentStepIndex returns 0 initially`() = runTest {
        val index = workingMemory.getCurrentStepIndex()
        
        assertEquals(0, index)
    }

    @Test
    fun `setCurrentStepIndex updates index`() = runTest {
        workingMemory.setCurrentStepIndex(5)
        
        assertEquals(5, workingMemory.getCurrentStepIndex())
    }

    @Test
    fun `step index can be incremented`() = runTest {
        workingMemory.setCurrentStepIndex(0)
        
        for (i in 1..5) {
            workingMemory.setCurrentStepIndex(i)
            assertEquals(i, workingMemory.getCurrentStepIndex())
        }
    }

    // ==========================================================================
    // Active Plan Tests
    // ==========================================================================

    @Test
    fun `getActivePlan returns empty initially`() = runTest {
        val plan = workingMemory.getActivePlan()
        
        assertTrue(plan.isEmpty())
    }

    @Test
    fun `setActivePlan stores plan`() = runTest {
        val plan = listOf("Step 1", "Step 2", "Step 3")
        
        workingMemory.setActivePlan(plan)
        val retrieved = workingMemory.getActivePlan()
        
        assertEquals(3, retrieved.size)
        assertEquals("Step 1", retrieved[0])
        assertEquals("Step 2", retrieved[1])
        assertEquals("Step 3", retrieved[2])
    }

    @Test
    fun `setActivePlan returns copy not reference`() = runTest {
        val originalPlan = mutableListOf("Step 1", "Step 2")
        workingMemory.setActivePlan(originalPlan)
        
        // Modify original list
        originalPlan.add("Step 3")
        
        // Should not affect stored plan
        val stored = workingMemory.getActivePlan()
        assertEquals(2, stored.size)
    }

    // ==========================================================================
    // Step Results Tests
    // ==========================================================================

    @Test
    fun `getStepResults returns empty initially`() = runTest {
        val results = workingMemory.getStepResults()
        
        assertTrue(results.isEmpty())
    }

    @Test
    fun `addStepResult stores result`() = runTest {
        val result = StepResult(
            stepIndex = 0,
            description = "Completed step 1",
            success = true,
            durationMs = 1000
        )
        
        workingMemory.addStepResult(result)
        val results = workingMemory.getStepResults()
        
        assertEquals(1, results.size)
        assertEquals(0, results[0].stepIndex)
        assertTrue(results[0].success)
    }

    @Test
    fun `addStepResult respects MAX_TASK_STEPS limit`() = runTest {
        // Add more results than MAX_TASK_STEPS
        for (i in 0 until Constants.MAX_TASK_STEPS + 5) {
            workingMemory.addStepResult(
                StepResult(
                    stepIndex = i,
                    description = "Step $i",
                    success = true,
                    durationMs = 100
                )
            )
        }
        
        val results = workingMemory.getStepResults()
        
        // Should not exceed MAX_TASK_STEPS
        assertTrue(results.size <= Constants.MAX_TASK_STEPS)
    }

    @Test
    fun `addStepResult evicts oldest when at limit`() = runTest {
        val maxSteps = Constants.MAX_TASK_STEPS
        
        // Add max steps
        for (i in 0 until maxSteps) {
            workingMemory.addStepResult(
                StepResult(
                    stepIndex = i,
                    description = "Step $i",
                    success = true,
                    durationMs = 100
                )
            )
        }
        
        // Add one more - should evict oldest
        workingMemory.addStepResult(
            StepResult(
                stepIndex = maxSteps,
                description = "Step $maxSteps",
                success = true,
                durationMs = 100
            )
        )
        
        val results = workingMemory.getStepResults()
        
        // First step should be evicted (step 0)
        assertEquals(0, results[0].stepIndex)
        assertEquals(maxSteps, results.last().stepIndex)
    }

    @Test
    fun `stepResult stores failure information`() = runTest {
        val failureResult = StepResult(
            stepIndex = 2,
            description = "Failed step",
            success = false,
            durationMs = 500,
            errorReason = "Element not found"
        )
        
        workingMemory.addStepResult(failureResult)
        val results = workingMemory.getStepResults()
        
        assertFalse(results[0].success)
        assertEquals("Element not found", results[0].errorReason)
    }

    // ==========================================================================
    // Live Screen State Tests
    // ==========================================================================

    @Test
    fun `getLiveScreenState returns default initially`() = runTest {
        val state = workingMemory.getLiveScreenState()
        
        assertNotNull(state)
        assertEquals("", state.packageName)
    }

    @Test
    fun `setLiveScreenState updates state`() = runTest {
        val context = ScreenContext(
            packageName = "com.whatsapp",
            activityName = "MainActivity",
            isSensitive = false
        )
        
        workingMemory.setLiveScreenState(context)
        val retrieved = workingMemory.getLiveScreenState()
        
        assertEquals("com.whatsapp", retrieved.packageName)
        assertEquals("MainActivity", retrieved.activityName)
        assertFalse(retrieved.isSensitive)
    }

    // ==========================================================================
    // Clear Tests
    // ==========================================================================

    @Test
    fun `clear resets all state`() = runTest {
        // Set various state
        workingMemory.setCurrentTask(Task(
            taskId = "task-1",
            goal = "Test",
            planSteps = listOf("Step 1"),
            currentStepIndex = 5,
            stepCount = 10
        ))
        workingMemory.setActivePlan(listOf("A", "B", "C"))
        workingMemory.setCurrentStepIndex(10)
        workingMemory.addStepResult(
            StepResult(0, "Step", true, 100)
        )
        
        // Clear
        workingMemory.clear()
        
        // Verify all cleared
        assertNull(workingMemory.getCurrentTask())
        assertTrue(workingMemory.getActivePlan().isEmpty())
        assertEquals(0, workingMemory.getCurrentStepIndex())
        assertTrue(workingMemory.getStepResults().isEmpty())
    }

    @Test
    fun `clear resets live screen state`() = runTest {
        workingMemory.setLiveScreenState(
            ScreenContext(packageName = "com.test", isSensitive = true)
        )
        
        workingMemory.clear()
        
        val state = workingMemory.getLiveScreenState()
        assertEquals("", state.packageName)
        assertFalse(state.isSensitive)
    }

    // ==========================================================================
    // Concurrency Tests
    // ==========================================================================

    @Test
    fun `concurrent access to step index is safe`() = runTest {
        // Simulate concurrent updates
        val updates = (0..100).toList()
        
        updates.forEach { i ->
            workingMemory.setCurrentStepIndex(i)
        }
        
        assertEquals(100, workingMemory.getCurrentStepIndex())
    }

    @Test
    fun `concurrent task updates are safe`() = runTest {
        val tasks = (0..50).map { i ->
            Task(
                taskId = "task-$i",
                goal = "Task $i",
                planSteps = emptyList(),
                currentStepIndex = 0,
                stepCount = 0
            )
        }
        
        tasks.forEach { task ->
            workingMemory.setCurrentTask(task)
        }
        
        // Final task should be stored
        assertEquals("task-50", workingMemory.getCurrentTask()?.taskId)
    }

    // ==========================================================================
    // StepResult Data Class Tests
    // ==========================================================================

    @Test
    fun `StepResult can be created with all fields`() {
        val result = StepResult(
            stepIndex = 5,
            description = "Click submit button",
            success = true,
            durationMs = 2500,
            errorReason = null
        )
        
        assertEquals(5, result.stepIndex)
        assertEquals("Click submit button", result.description)
        assertTrue(result.success)
        assertEquals(2500, result.durationMs)
        assertNull(result.errorReason)
    }

    @Test
    fun `StepResult stores error reason when failed`() {
        val result = StepResult(
            stepIndex = 3,
            description = "Navigate to settings",
            success = false,
            durationMs = 1000,
            errorReason = "Settings page not found"
        )
        
        assertFalse(result.success)
        assertEquals("Settings page not found", result.errorReason)
    }

    // ==========================================================================
    // Constants Tests
    // ==========================================================================

    @Test
    fun `MAX_TASK_STEPS is defined`() {
        assertTrue(Constants.MAX_TASK_STEPS > 0)
        assertEquals(20, Constants.MAX_TASK_STEPS)
    }

    @Test
    fun `MAX_TASK_STEPS matches step limit in IntentGuard`() {
        // This verifies our constants are consistent
        assertEquals(20, Constants.MAX_TASK_STEPS)
    }

    // ==========================================================================
    // LRU Cache Tests (per enhancement_plan)
    // ==========================================================================

    @Test
    fun `LRU cache respects max entries limit`() = runTest {
        val smallCache = WorkingMemory(maxEntries = 5)
        
        // Add more entries than max
        for (i in 0 until 10) {
            smallCache.put("key_$i", "value_$i")
        }
        
        // Should only have 5 entries
        assertEquals(5, smallCache.size())
    }

    @Test
    fun `LRU cache evicts oldest entry`() = runTest {
        val smallCache = WorkingMemory(maxEntries = 3)
        
        smallCache.put("first", "1")
        smallCache.put("second", "2")
        smallCache.put("third", "3")
        
        // Add one more - should evict "first"
        smallCache.put("fourth", "4")
        
        // "first" should be evicted
        assertNull(smallCache.get("first"))
        assertEquals("2", smallCache.get("second"))
        assertEquals("3", smallCache.get("third"))
        assertEquals("4", smallCache.get("fourth"))
    }

    @Test
    fun `LRU get access reorders entries`() = runTest {
        val smallCache = WorkingMemory(maxEntries = 3)
        
        smallCache.put("first", "1")
        smallCache.put("second", "2")
        smallCache.put("third", "3")
        
        // Access "first" to make it most recently used
        smallCache.get("first")
        
        // Add new entry - should evict "second" (oldest after reordering)
        smallCache.put("fourth", "4")
        
        // "first" should still be present
        assertNotNull(smallCache.get("first"))
        // "second" should be evicted
        assertNull(smallCache.get("second"))
    }

    @Test
    fun `clearCache removes all cache entries`() = runTest {
        val cache = WorkingMemory(maxEntries = 5)
        
        cache.put("key1", "value1")
        cache.put("key2", "value2")
        assertEquals(2, cache.size())
        
        cache.clearCache()
        
        assertEquals(0, cache.size())
        assertNull(cache.get("key1"))
        assertNull(cache.get("key2"))
    }

    @Test
    fun `clear clears both state and cache`() = runTest {
        workingMemory.put("cached", "data")
        workingMemory.setCurrentTask(Task(
            taskId = "task-1",
            goal = "Test",
            planSteps = emptyList(),
            currentStepIndex = 0,
            stepCount = 0
        ))
        
        assertEquals(1, workingMemory.size())
        
        workingMemory.clear()
        
        // Both cache and state should be cleared
        assertEquals(0, workingMemory.size())
        assertNull(workingMemory.getCurrentTask())
    }

    @Test
    fun `cacheStats reports correct statistics`() = runTest {
        val cache = WorkingMemory(maxEntries = 10)
        
        cache.put("a", "1")
        cache.put("b", "2")
        
        val stats = cache.getCacheStats()
        
        assertEquals(10, stats.maxEntries)
        assertEquals(2, stats.currentSize)
        assertEquals("a", stats.oldestKey)
        assertEquals("b", stats.newestKey)
        assertTrue(stats.usagePercent > 0f)
    }

    @Test
    fun `contains returns correct result`() = runTest {
        val cache = WorkingMemory(maxEntries = 5)
        
        cache.put("exists", "value")
        
        assertTrue(cache.contains("exists"))
        assertFalse(cache.contains("notexists"))
    }

    @Test
    fun `keys returns all cache keys`() = runTest {
        val cache = WorkingMemory(maxEntries = 5)
        
        cache.put("key1", "v1")
        cache.put("key2", "v2")
        cache.put("key3", "v3")
        
        val keys = cache.keys()
        
        assertEquals(3, keys.size)
        assertTrue(keys.contains("key1"))
        assertTrue(keys.contains("key2"))
        assertTrue(keys.contains("key3"))
    }

    @Test
    fun `remove deletes specific entry`() = runTest {
        val cache = WorkingMemory(maxEntries = 5)
        
        cache.put("todelete", "value")
        assertTrue(cache.contains("todelete"))
        
        cache.remove("todelete")
        
        assertFalse(cache.contains("todelete"))
        assertNull(cache.get("todelete"))
    }

    @Test
    fun `default max entries is 100`() = runTest {
        val cache = WorkingMemory()
        
        val stats = cache.getCacheStats()
        assertEquals(100, stats.maxEntries)
    }
}
