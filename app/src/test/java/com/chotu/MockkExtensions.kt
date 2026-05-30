package com.chotu

import io.mockk.MockKStubScope
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.reflect.KClass

/**
 * Extension functions and utilities for MockK mocking framework.
 * Provides convenient helpers for common mocking patterns in Chotu tests.
 */

/**
 * Creates a mock of the specified class and sets up default behaviors.
 * 
 * Usage:
 * ```kotlin
 * val mockService = mockk<MyService>()
 * every { mockService.getData() } returns "test data"
 * ```
 */
inline fun <reified T : Any> mockk(
    relaxed: Boolean = false,
    block: (T.() -> Unit)? = null
): T = mockk(relaxed = relaxed).apply { block?.invoke(this) }

/**
 * Sets up a mock to return a specific value for any invocation.
 * 
 * Usage:
 * ```kotlin
 * every { mockRepo.findById(any()) } returns testItem
 * every { mockRepo.findAll() } returns listOf(testItem)
 * ```
 */
inline fun <reified T : Any> MockKStubScope<T, *>.returnsDefault(): T = returns(mockk<T>())

/**
 * Creates a mock Flow that emits the given values.
 * 
 * Usage:
 * ```kotlin
 * every { mockRepo.observeChanges() } returns flowOf(item1, item2)
 * ```
 */
fun <T> flowOf(vararg values: T): Flow<T> = kotlinx.coroutines.flow.flowOf(*values)

/**
 * Sets up a mock to return a flow that emits the given values.
 */
fun <T> MockKStubScope<Flow<T>, *>.returnsFlow(vararg values: T) {
    returns(flowOf(*values))
}

/**
 * Sets up a mock to return a nullable flow.
 */
fun <T> MockKStubScope<Flow<T?>, *>.returnsNullableFlow(value: T?) {
    returns(flowOf(value))
}

/**
 * Sets up a mock to throw an exception for any invocation.
 */
fun <T> MockKStubScope<T, *>.throwsException(exception: Throwable) {
    throws(exception)
}

/**
 * Helper to mock suspend functions with Unit return.
 */
fun MockKStubScope<Unit, *>.returnsUnit() {
    returns(Unit)
}

/**
 * Creates a mock with common test setup patterns.
 */
inline fun <reified T : Any> mockWithDefaults(): T = mockk(relaxed = true)

/**
 * Mocks a Flow that emits values based on transformations.
 */
fun <T, R> MockKStubScope<Flow<T>, *>.mapFlow(transform: (T) -> R): Flow<R> {
    returns(mockk<Flow<T>>()).let { /* setup done in parent scope */ }
    return flowOf<R>().map { transform(it) }
}

/**
 * Verifies that a mock was called at least once.
 */
inline fun <reified T : Any> verifyCalled(mock: T, block: T.() -> Unit) {
    io.mockk.verify(atLeast = 1) { mock.block() }
}

/**
 * Verifies that a mock was called exactly once.
 */
inline fun <reified T : Any> verifyOnce(mock: T, block: T.() -> Unit) {
    io.mockk.verify(exactly = 1) { mock.block() }
}

/**
 * Verifies that a mock was not called.
 */
inline fun <reified T : Any> verifyNotCalled(mock: T, block: T.() -> Unit) {
    io.mockk.verify(inverse = true) { mock.block() }
}

/**
 * Extension to mock a slot (for capturing arguments).
 */
inline fun <reified T : Any> captureSlot(captor: io.mockk.Slot<T>) {
    // Usage: val slot = slot<T>()
    // every { mock.method(capture(slot)) } answers { slot.captured }
}
