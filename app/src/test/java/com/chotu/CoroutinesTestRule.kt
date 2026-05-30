package com.chotu

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * JUnit Rule that provides a test dispatcher for coroutine testing.
 * 
 * Usage:
 * ```kotlin
 * @get:Rule val coroutineRule = CoroutinesTestRule()
 * 
 * @Test
 * fun testCoroutine() = runTest {
 *     // Your coroutine test code here
 * }
 * ```
 */
class CoroutinesTestRule(
    val testDispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

/**
 * Extension function for running tests with the test dispatcher.
 * Provides cleaner syntax for coroutine tests.
 */
fun runTestWithDispatcher(
    dispatcher: TestDispatcher = StandardTestDispatcher(),
    block: suspend () -> Unit
) = kotlinx.coroutines.test.runTest(dispatcher) {
    block()
}
