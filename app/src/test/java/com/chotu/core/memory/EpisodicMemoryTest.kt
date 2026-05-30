package com.chotu.core.memory

import com.chotu.BaseCoroutinesTest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for EpisodicMemory.
 * Tests CRUD operations, TTL expiry, and error handling.
 */
class EpisodicMemoryTest : BaseCoroutinesTest() {

    private lateinit var episodicMemory: EpisodicMemory
    private lateinit var episodicDao: EpisodicDao
    private lateinit var executionLogDao: ExecutionLogDao

    @Before
    override fun setUp() {
        super.setUp()
        
        episodicDao = mockk(relaxed = true)
        executionLogDao = mockk(relaxed = true)
        
        episodicMemory = EpisodicMemory(
            episodicDao = episodicDao,
            executionLogDao = executionLogDao
        )
    }

    // ==========================================================================
    // Task History CRUD Tests
    // ==========================================================================

    @Test
    fun `insertTask returns Success on success`() = runTest {
        coEvery { episodicDao.insertTask(any()) } returns Unit
        
        val task = TaskHistoryEntity(
            taskId = "task-1",
            goal = "Send a message",
            success = true,
            stepsExecuted = 3,
            durationMs = 5000
        )
        
        val result = episodicMemory.insertTask(task)
        
        assertTrue(result is EpisodicDbResult.Success)
        coVerify { episodicDao.insertTask(task) }
    }

    @Test
    fun `insertTask returns Error on exception`() = runTest {
        coEvery { episodicDao.insertTask(any()) } throws Exception("Database error")
        
        val task = TaskHistoryEntity(
            taskId = "task-1",
            goal = "Send a message",
            success = false,
            stepsExecuted = 1,
            durationMs = 1000
        )
        
        val result = episodicMemory.insertTask(task)
        
        assertTrue(result is EpisodicDbResult.Error)
    }

    @Test
    fun `getRecentTasks returns list of tasks`() = runTest {
        val tasks = listOf(
            TaskHistoryEntity(
                taskId = "task-1",
                goal = "Task 1",
                success = true,
                stepsExecuted = 2,
                durationMs = 3000
            ),
            TaskHistoryEntity(
                taskId = "task-2",
                goal = "Task 2",
                success = false,
                stepsExecuted = 1,
                durationMs = 1000
            )
        )
        coEvery { episodicDao.getRecentTasks() } returns tasks
        
        val result = episodicMemory.getRecentTasks()
        
        assertTrue(result is EpisodicDbResult.Success)
        val data = (result as EpisodicDbResult.Success).data
        assertEquals(2, data.size)
        assertEquals("task-1", data[0].taskId)
    }

    @Test
    fun `getRecentTasks returns empty list when no tasks`() = runTest {
        coEvery { episodicDao.getRecentTasks() } returns emptyList()
        
        val result = episodicMemory.getRecentTasks()
        
        assertTrue(result is EpisodicDbResult.Success)
        assertTrue((result as EpisodicDbResult.Success).data.isEmpty())
    }

    @Test
    fun `getRecentTasks returns Error on exception`() = runTest {
        coEvery { episodicDao.getRecentTasks() } throws Exception("Query failed")
        
        val result = episodicMemory.getRecentTasks()
        
        assertTrue(result is EpisodicDbResult.Error)
    }

    @Test
    fun `getTaskById returns task when found`() = runTest {
        val task = TaskHistoryEntity(
            taskId = "task-123",
            goal = "Specific task",
            success = true,
            stepsExecuted = 5,
            durationMs = 10000
        )
        coEvery { episodicDao.getTaskById("task-123") } returns task
        
        val result = episodicMemory.getTaskById("task-123")
        
        assertTrue(result is EpisodicDbResult.Success)
        assertEquals("task-123", (result as EpisodicDbResult.Success).data?.taskId)
    }

    @Test
    fun `getTaskById returns null when not found`() = runTest {
        coEvery { episodicDao.getTaskById("non-existent") } returns null
        
        val result = episodicMemory.getTaskById("non-existent")
        
        assertTrue(result is EpisodicDbResult.Success)
        assertNull((result as EpisodicDbResult.Success).data)
    }

    @Test
    fun `getFailedTasks returns only failed tasks`() = runTest {
        val failedTasks = listOf(
            TaskHistoryEntity(
                taskId = "failed-1",
                goal = "Failed task",
                success = false,
                stepsExecuted = 2,
                durationMs = 2000,
                failureReason = "Timeout"
            )
        )
        coEvery { episodicDao.getFailedTasks() } returns failedTasks
        
        val result = episodicMemory.getFailedTasks()
        
        assertTrue(result is EpisodicDbResult.Success)
        val tasks = (result as EpisodicDbResult.Success).data
        assertEquals(1, tasks.size)
        assertFalse(tasks[0].success)
    }

    // ==========================================================================
    // TTL Expiry Tests
    // ==========================================================================

    @Test
    fun `purgeOldEntries deletes entries older than 30 days`() = runTest {
        coEvery { episodicDao.deleteOlderThan(any()) } returns 5
        
        val result = episodicMemory.purgeOldEntries()
        
        assertTrue(result is EpisodicDbResult.Success)
        coVerify { episodicDao.deleteOlderThan(any()) }
    }

    @Test
    fun `purgeOldEntries calculates correct cutoff time`() = runTest {
        val cutoffSlot = slot<Long>()
        coEvery { episodicDao.deleteOlderThan(capture(cutoffSlot)) } returns 0
        
        episodicMemory.purgeOldEntries()
        
        val cutoff = cutoffSlot.captured
        val thirtyDaysMs = 30L * 24 * 60 * 60 * 1000
        val now = System.currentTimeMillis()
        
        // Cutoff should be approximately 30 days ago
        assertTrue(now - cutoff in (thirtyDaysMs - 1000)..(thirtyDaysMs + 1000))
    }

    @Test
    fun `purgeOldEntries returns Error on exception`() = runTest {
        coEvery { episodicDao.deleteOlderThan(any()) } throws Exception("Delete failed")
        
        val result = episodicMemory.purgeOldEntries()
        
        assertTrue(result is EpisodicDbResult.Error)
    }

    // ==========================================================================
    // Task Count Tests
    // ==========================================================================

    @Test
    fun `countTasksSince returns count of tasks after timestamp`() = runTest {
        coEvery { episodicDao.countTasksSince(any()) } returns 10
        
        val since = System.currentTimeMillis() - (24 * 60 * 60 * 1000) // 24 hours ago
        val result = episodicMemory.countTasksSince(since)
        
        assertTrue(result is EpisodicDbResult.Success)
        assertEquals(10, (result as EpisodicDbResult.Success).data)
    }

    @Test
    fun `countTasksSince returns Error on exception`() = runTest {
        coEvery { episodicDao.countTasksSince(any()) } throws Exception("Count failed")
        
        val result = episodicMemory.countTasksSince(0)
        
        assertTrue(result is EpisodicDbResult.Error)
    }

    // ==========================================================================
    // Execution Log Tests
    // ==========================================================================

    @Test
    fun `insertLog returns Success on success`() = runTest {
        coEvery { executionLogDao.insertLog(any()) } returns Unit
        
        val log = ExecutionLogEntity(
            taskId = "task-1",
            timestamp = System.currentTimeMillis(),
            tag = "INFO",
            message = "Task started"
        )
        
        val result = episodicMemory.insertLog(log)
        
        assertTrue(result is EpisodicDbResult.Success)
        coVerify { executionLogDao.insertLog(log) }
    }

    @Test
    fun `insertLog returns Error on exception`() = runTest {
        coEvery { executionLogDao.insertLog(any()) } throws Exception("Insert failed")
        
        val log = ExecutionLogEntity(
            taskId = "task-1",
            timestamp = System.currentTimeMillis(),
            tag = "ERROR",
            message = "Task failed"
        )
        
        val result = episodicMemory.insertLog(log)
        
        assertTrue(result is EpisodicDbResult.Error)
    }

    @Test
    fun `insertLogs returns Success on batch insert`() = runTest {
        coEvery { executionLogDao.insertLogs(any()) } returns Unit
        
        val logs = listOf(
            ExecutionLogEntity(taskId = "task-1", timestamp = 1, tag = "T1", message = "Log 1"),
            ExecutionLogEntity(taskId = "task-1", timestamp = 2, tag = "T2", message = "Log 2")
        )
        
        val result = episodicMemory.insertLogs(logs)
        
        assertTrue(result is EpisodicDbResult.Success)
        coVerify { executionLogDao.insertLogs(logs) }
    }

    @Test
    fun `getLogsForSession returns logs for task`() = runTest {
        val logs = listOf(
            ExecutionLogEntity(taskId = "task-1", timestamp = 1, tag = "INFO", message = "Log 1"),
            ExecutionLogEntity(taskId = "task-1", timestamp = 2, tag = "INFO", message = "Log 2")
        )
        coEvery { executionLogDao.getLogsForSession("task-1") } returns logs
        
        val result = episodicMemory.getLogsForSession("task-1")
        
        assertTrue(result is EpisodicDbResult.Success)
        assertEquals(2, (result as EpisodicDbResult.Success).data.size)
    }

    @Test
    fun `deleteLogsForSession deletes all logs for task`() = runTest {
        coEvery { executionLogDao.deleteLogsForSession("task-1") } returns Unit
        
        val result = episodicMemory.deleteLogsForSession("task-1")
        
        assertTrue(result is EpisodicDbResult.Success)
        coVerify { executionLogDao.deleteLogsForSession("task-1") }
    }

    @Test
    fun `deleteLogsForSession returns Error on exception`() = runTest {
        coEvery { executionLogDao.deleteLogsForSession(any()) } throws Exception("Delete failed")
        
        val result = episodicMemory.deleteLogsForSession("task-1")
        
        assertTrue(result is EpisodicDbResult.Error)
    }

    // ==========================================================================
    // TaskHistoryEntity Tests
    // ==========================================================================

    @Test
    fun `TaskHistoryEntity can be created with all fields`() {
        val entity = TaskHistoryEntity(
            taskId = "task-1",
            goal = "Test task",
            success = true,
            stepsExecuted = 5,
            durationMs = 10000,
            failureReason = null,
            skillUsed = "test-skill",
            timestamp = System.currentTimeMillis(),
            isActive = false
        )
        
        assertEquals("task-1", entity.taskId)
        assertEquals("Test task", entity.goal)
        assertTrue(entity.success)
        assertEquals(5, entity.stepsExecuted)
        assertEquals(10000, entity.durationMs)
        assertNull(entity.failureReason)
        assertEquals("test-skill", entity.skillUsed)
    }

    @Test
    fun `TaskHistoryEntity has default timestamp`() {
        val before = System.currentTimeMillis()
        val entity = TaskHistoryEntity(
            taskId = "task-1",
            goal = "Test",
            success = true,
            stepsExecuted = 1,
            durationMs = 1000
        )
        val after = System.currentTimeMillis()
        
        assertTrue(entity.timestamp in before..after)
    }

    @Test
    fun `TaskHistoryEntity can store failure reason`() {
        val entity = TaskHistoryEntity(
            taskId = "task-1",
            goal = "Failed task",
            success = false,
            stepsExecuted = 2,
            durationMs = 5000,
            failureReason = "Network timeout"
        )
        
        assertFalse(entity.success)
        assertEquals("Network timeout", entity.failureReason)
    }

    // ==========================================================================
    // ExecutionLogEntity Tests
    // ==========================================================================

    @Test
    fun `ExecutionLogEntity can be created`() {
        val entity = ExecutionLogEntity(
            logId = 1,
            taskId = "task-1",
            timestamp = System.currentTimeMillis(),
            tag = "INFO",
            message = "Step completed"
        )
        
        assertEquals(1L, entity.logId)
        assertEquals("task-1", entity.taskId)
        assertEquals("INFO", entity.tag)
        assertEquals("Step completed", entity.message)
    }

    @Test
    fun `ExecutionLogEntity generates auto id`() {
        val entity = ExecutionLogEntity(
            taskId = "task-1",
            timestamp = System.currentTimeMillis(),
            tag = "DEBUG",
            message = "Debug message"
        )
        
        assertEquals(0L, entity.logId) // Auto-generated
    }

    // ==========================================================================
    // EpisodicDbResult Tests
    // ==========================================================================

    @Test
    fun `EpisodicDbResult Success wraps data`() {
        val result = EpisodicDbResult.Success(listOf<TaskHistoryEntity>())
        
        assertTrue(result is EpisodicDbResult.Success)
    }

    @Test
    fun `EpisodicDbResult Error wraps exception`() {
        val exception = Exception("Test error")
        val result = EpisodicDbResult.Error(exception)
        
        assertTrue(result is EpisodicDbResult.Error)
        assertEquals("Test error", (result as EpisodicDbResult.Error).exception.message)
    }
}
