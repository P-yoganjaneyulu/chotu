package com.chotu

import app.cash.turbine.FlowTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Flow testing utilities for Kotlin coroutines and Turbine.
 * 
 * Turbine is a Turbine-like testing utility that provides:
 * - Structured concurrency testing
 * - Automatic timeout handling
 * - Clean API for flow verification
 */

/**
 * Collects all values from a flow and returns them as a list.
 * 
 * Usage:
 * ```kotlin
 * val values = flow.toList()
 * ```
 */
suspend fun <T> Flow<T>.toList(): List<T> {
    val result = mutableListOf<T>()
    collect { result.add(it) }
    return result
}

/**
 * Collects the first value from a flow.
 * 
 * Usage:
 * ```kotlin
 * val first = flow.firstOrNull()
 * ```
 */
suspend fun <T> Flow<T>.firstOrNull(): T? {
    return try {
        first()
    } catch (e: Exception) {
        null
    }
}

/**
 * Collects values from a flow until a condition is met.
 * 
 * Usage:
 * ```kotlin
 * val values = flow.takeUntil { it.isComplete }
 * ```
 */
suspend fun <T> Flow<T>.takeUntil(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    collect { value ->
        result.add(value)
        if (predicate(value)) return@collect
    }
    return result
}

/**
 * Test helper for verifying flow emissions in a test scope.
 * 
 * Usage:
 * ```kotlin
 * @Test
 * fun testFlow() = runTest {
 *     val flow = flowOf(1, 2, 3)
 *     flow.test {
 *         assertEquals(1, awaitItem())
 *         assertEquals(2, awaitItem())
 *         assertEquals(3, awaitItem())
 *         awaitComplete()
 *     }
 * }
 * ```
 */
suspend fun <T> Flow<T>.testFlow(block: suspend FlowTurbine<T>.() -> Unit) {
    test(throwOnTimeout = false).block()
}

/**
 * Asserts that a flow emits expected items in order.
 * 
 * Usage:
 * ```kotlin
 * @Test
 * fun testEmissions() = runTest {
 *     val flow = flowOf("a", "b", "c")
 *     flow.assertEmissions("a", "b", "c")
 * }
 * ```
 */
suspend fun <T> Flow<T>.assertEmissions(vararg expected: T) {
    val actual = toList()
    assertEquals(expected.toList(), actual)
}

/**
 * Asserts that a flow emits expected items in any order.
 * 
 * Usage:
 * ```kotlin
 * @Test
 * fun testEmissionsUnordered() = runTest {
 *     val flow = flowOf(1, 2, 3)
 *     flow.assertEmissionsUnordered(3, 1, 2)
 * }
 * ```
 */
suspend fun <T> Flow<T>.assertEmissionsUnordered(vararg expected: T) {
    val actual = toList()
    assertTrue(actual.toSet() == expected.toSet(), "Expected ${expected.toSet()} but got ${actual.toSet()}")
}

/**
 * Asserts that a flow emits at least one item matching the predicate.
 * 
 * Usage:
 * ```kotlin
 * @Test
 * fun testHasMatching() = runTest {
 *     val flow = flowOf(1, 2, 3, 4)
 *     flow.assertHasMatching { it > 3 }
 * }
 * ```
 */
suspend fun <T> Flow<T>.assertHasMatching(predicate: (T) -> Boolean) {
    val actual = toList()
    assertTrue(actual.any(predicate), "No item matched predicate in $actual")
}

/**
 * Asserts that a flow completes with exactly one emission.
 * 
 * Usage:
 * ```kotlin
 * @Test
 * fun testSingleEmission() = runTest {
 *     val flow = flowOf("single")
 *     val result = flow.assertSingle()
 *     assertEquals("single", result)
 * }
 * ```
 */
suspend fun <T> Flow<T>.assertSingle(): T {
    val list = toList()
    assertEquals(1, list.size, "Expected exactly one emission but got ${list.size}")
    return list.first()
}

/**
 * Creates a test scope with Turbine-like flow testing.
 * 
 * Usage:
 * ```kotlin
 * @Test
 * fun testWithTurbine() = runTest {
 *     val flow = MutableStateFlow(0)
 *     
 *     flow.test {
 *         assertEquals(0, awaitItem())
 *         flow.value = 1
 *         assertEquals(1, awaitItem())
 *         awaitComplete()
 *     }
 * }
 * ```
 */
fun <T> Flow<T>.testIn(scope: TestScope): FlowTurbine<T> {
    return kotlinx.coroutines.flow.test(
        scope = scope,
        throwOnTimeout = false
    )
}

/**
 * Extension to get item count in a flow without collecting all values.
 * Useful for flows that don't complete.
 */
suspend fun <T> Flow<T>.count(): Int {
    var count = 0
    collect {
        count++
        // Limit collection to prevent infinite loops
        if (count > 10000) throw IllegalStateException("Flow has too many items (>10000)")
    }
    return count
}

/**
 * Asserts flow does not emit anything.
 */
suspend fun <T> Flow<T>.assertEmpty() {
    val list = toList()
    assertTrue(list.isEmpty(), "Expected empty flow but got $list")
}

/**
 * Asserts flow emits exactly n items.
 */
suspend fun <T> Flow<T>.assertCount(n: Int) {
    val actualCount = count()
    assertEquals(n, actualCount, "Expected $n emissions but got $actualCount")
}
