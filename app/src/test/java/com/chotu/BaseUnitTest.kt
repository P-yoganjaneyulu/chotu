package com.chotu

import io.mockk.MockKException
import io.mockk.MockKStubScope
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before
import org.junit.Rule
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Base test class for unit tests in Chotu.
 * 
 * Provides:
 * - MockK cleanup between tests
 * - Coroutine test rule integration
 * - Common assertion helpers
 * 
 * Usage:
 * ```kotlin
 * class MyTest : BaseUnitTest() {
 *     @Test
 *     fun testSomething() {
 *         assertTrue(true)
 *     }
 * }
 * ```
 */
abstract class BaseUnitTest {

    /**
     * Rule for coroutine testing with controlled dispatchers.
     */
    @get:Rule
    open val coroutineRule = CoroutinesTestRule()

    /**
     * Override in subclasses if a different dispatcher is needed.
     */
    protected val testDispatcher get() = coroutineRule.testDispatcher

    /**
     * Sets up test fixtures. Override in subclasses.
     */
    open fun setUp() {
        // Override in subclasses
    }

    /**
     * Tears down test fixtures. Override in subclasses.
     * Cleans up MockK mocks by default.
     */
    open fun tearDown() {
        // Clean up MockK mocks
        try {
            unmockkAll()
        } catch (e: MockKException) {
            // Ignore if no mocks were created
        }
    }

    /**
     * JUnit Before hook - calls setUp().
     */
    @Before
    open fun baseSetUp() {
        setUp()
    }

    /**
     * JUnit After hook - calls tearDown().
     */
    @After
    open fun baseTearDown() {
        tearDown()
    }

    // ==========================================================================
    // Common Assertion Helpers
    // ==========================================================================

    /**
     * Asserts that two nullable values are equal or both null.
     */
    fun assertEqualsOrNull(expected: Any?, actual: Any?) {
        if (expected == null) {
            assertTrue(actual == null, "Expected null but got $actual")
        } else {
            assertEquals(expected, actual)
        }
    }

    /**
     * Asserts that a value is within a range (inclusive).
     */
    fun assertInRange(value: Int, min: Int, max: Int, message: String = "") {
        assertTrue(value in min..max, message.ifEmpty { "Expected $value in range [$min, $max]" })
    }

    /**
     * Asserts that a value is within a range (inclusive).
     */
    fun assertInRange(value: Long, min: Long, max: Long, message: String = "") {
        assertTrue(value in min..max, message.ifEmpty { "Expected $value in range [$min, $max]" })
    }

    /**
     * Asserts that a value is not null and returns it.
     */
    fun <T> assertNotNullAndReturn(value: T?, message: String = "Expected non-null value"): T {
        return assertNotNull(value, message)
    }

    /**
     * Asserts that a block throws an exception of the specified type.
     */
    inline fun <reified T : Throwable> assertThrows(block: () -> Unit): T {
        return assertFailsWith<T> { block() }
    }

    /**
     * Asserts that a block throws an exception with a specific message.
     */
    inline fun <reified T : Throwable> assertThrowsWithMessage(
        expectedMessage: String,
        block: () -> Unit
    ) {
        val exception = assertFailsWith<T> { block() }
        assertEquals(expectedMessage, exception.message, "Exception message mismatch")
    }

    /**
     * Asserts that a string matches a regex pattern.
     */
    fun assertMatches(pattern: String, text: String, message: String = "") {
        assertTrue(
            Regex(pattern).containsMatchIn(text),
            message.ifEmpty { "Expected '$text' to match pattern '$pattern'" }
        )
    }

    /**
     * Asserts that a string does not contain dangerous shell characters.
     */
    fun assertNoShellChars(text: String) {
        val dangerousChars = listOf(';', '&', '|', '$', '`', '\\', '\'', '"', '\n', '\r')
        val found = dangerousChars.filter { it in text }
        assertTrue(
            found.isEmpty(),
            "Found dangerous shell characters in '$text': $found"
        )
    }

    /**
     * Asserts that a collection is empty.
     */
    fun <T> assertEmpty(collection: Collection<T>, message: String = "Expected empty collection") {
        assertTrue(collection.isEmpty(), message)
    }

    /**
     * Asserts that a collection is not empty.
     */
    fun <T> assertNotEmpty(collection: Collection<T>, message: String = "Expected non-empty collection") {
        assertTrue(collection.isNotEmpty(), message)
    }

    /**
     * Asserts that a list has exactly the expected elements in order.
     */
    fun <T> assertContentsEqual(expected: List<T>, actual: List<T>, message: String = "") {
        assertTrue(
            expected.size == actual.size && expected.zip(actual).all { it.first == it.second },
            message.ifEmpty { "Expected $expected but got $actual" }
        )
    }
}
