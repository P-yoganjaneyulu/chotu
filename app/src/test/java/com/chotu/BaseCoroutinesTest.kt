package com.chotu

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TestDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Base test class for coroutine tests in Chotu.
 * 
 * Provides:
 * - Controlled test dispatcher for deterministic execution
 * - Helper methods for common coroutine patterns
 * - Flow testing utilities
 * 
 * Usage:
 * ```kotlin
 * class MyCoroutineTest : BaseCoroutinesTest() {
 *     @Test
 *     fun testSuspendFunction() = runTest {
 *         val result = mySuspendFunction()
 *         assertEquals("expected", result)
 *     }
 *     
 *     @Test
 *     fun testFlow() = runTest {
 *         val flow = produceFlow()
 *         flow.test {
 *             assertEquals(1, awaitItem())
 *             awaitComplete()
 *         }
 *     }
 * }
 * ```
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class BaseCoroutinesTest(
    testDispatcher: TestDispatcher = StandardTestDispatcher()
) : BaseUnitTest() {

    override val coroutineRule = CoroutinesTestRule(testDispatcher)

    /**
     * Test scope for launching coroutines.
     */
    protected val testScope = TestScope(testDispatcher)

    /**
     * Runs a test block with the test dispatcher.
     * Override to customize test behavior.
     */
    protected open fun runTest(
        timeout: Long? = null,
        block: suspend TestScope.() -> Unit
    ) = kotlinx.coroutines.test.runTest(
        dispatchTimeoutMs = timeout ?: 5000L,
        dispatcher = testDispatcher,
        body = block
    )

    // ==========================================================================
    // Common Coroutine Helpers
    // ==========================================================================

    /**
     * Suspends until the test dispatcher is idle.
     * Equivalent to calling advanceUntilIdle() in tests.
     */
    suspend fun waitForIdle() {
        testDispatcher.scheduler.advanceUntilIdle()
    }

    /**
     * Launches a coroutine in the test scope and waits for completion.
     * Returns the result of the coroutine.
     */
    suspend fun <T> withTestLaunch(
        block: suspend TestScope.() -> T
    ): T = testScope.block()

    /**
     * Creates a job that can be cancelled to test cancellation behavior.
     */
    fun createTestJob(): Job = testScope.launch {
        while (true) {
            delay(100)
        }
    }

    /**
     * Tests that a job can be cancelled properly.
     */
    suspend fun testCancellation(job: Job, timeoutMs: Long = 1000L) {
        job.cancel()
        // Give time for cancellation to propagate
        try {
            withContext(Dispatchers.Default) {
                delay(timeoutMs)
            }
        } catch (e: CancellationException) {
            // Expected during test shutdown
        }
        assertFalse(job.isActive, "Job should be cancelled")
        assertTrue(job.isCancelled, "Job should be marked as cancelled")
    }

    /**
     * Tests that a suspend function can be cancelled.
     */
    suspend fun testSuspendCancellation(
        block: suspend () -> Unit,
        validateCancellation: (CancellationException) -> Unit = {}
    ) {
        var cancelled = false
        val job = testScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                cancelled = true
                validateCancellation(e)
            }
        }
        
        job.cancelAndJoin()
        assertTrue(cancelled, "Suspend function should have been cancelled")
    }

    // ==========================================================================
    // Flow Testing Helpers
    // ==========================================================================

    /**
     * Collects the first value from a flow within the test scope.
     */
    suspend fun <T> firstValue(flow: kotlinx.coroutines.flow.Flow<T>): T {
        return flow.first()
    }

    /**
     * Collects all values from a flow within the test scope.
     */
    suspend fun <T> allValues(flow: kotlinx.coroutines.flow.Flow<T>): List<T> {
        return flow.toList()
    }

    /**
     * Waits for a condition to be true with timeout.
     * Useful for testing async behavior.
     */
    suspend fun waitForCondition(
        timeoutMs: Long = 1000L,
        intervalMs: Long = 10L,
        condition: () -> Boolean
    ): Boolean {
        val startTime = System.currentTimeMillis()
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            if (condition()) return true
            delay(intervalMs)
        }
        return false
    }

    /**
     * Asserts that a condition becomes true within the timeout.
     */
    suspend fun assertCondition(
        timeoutMs: Long = 1000L,
        intervalMs: Long = 10L,
        condition: () -> Boolean,
        message: String = "Condition not met within timeout"
    ) {
        val result = waitForCondition(timeoutMs, intervalMs, condition)
        assertTrue(result, message)
    }

    /**
     * Tests that a flow emits expected values in order.
     */
    suspend fun <T> assertFlowEmissions(
        flow: kotlinx.coroutines.flow.Flow<T>,
        vararg expected: T
    ) {
        val actual = flow.toList()
        assertEquals(expected.toList(), actual, "Flow emissions mismatch")
    }

    // ==========================================================================
    // Time Testing Helpers
    // ==========================================================================

    /**
     * Advances virtual time by the specified milliseconds.
     */
    fun advanceTimeBy(ms: Long) {
        testDispatcher.scheduler.advanceTimeBy(ms)
    }

    /**
     * Advances virtual time until the dispatcher is idle.
     */
    fun advanceUntilIdle() {
        testDispatcher.scheduler.advanceUntilIdle()
    }

    /**
     * Runs pending tasks without advancing time.
     */
    fun runCurrent() {
        testDispatcher.scheduler.runCurrent()
    }

    /**
     * Asserts that time has advanced by at least the specified amount.
     */
    fun assertTimeAdvanced(minMs: Long) {
        val currentTime = testDispatcher.scheduler.currentTime
        assertTrue(
            currentTime >= minMs,
            "Expected time to advance by at least $minMs, but only advanced to $currentTime"
        )
    }
}
