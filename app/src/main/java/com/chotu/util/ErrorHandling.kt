package com.chotu.util

import org.json.JSONException
import kotlinx.coroutines.CancellationException

/**
 * Utility extensions for error handling and JSON parsing.
 * Consolidates duplicate try-catch patterns across the codebase.
 */

/**
 * Parse JSON with error handling.
 * 
 * Usage:
 * ```kotlin
 * val result = jsonString.parseJsonOrNull {
 *     JSONObject(it).getString("key")
 * }
 * ```
 * 
 * @param T Return type
 * @param parser Function to parse the JSON string
 * @return Parsed result or null on failure
 */
inline fun <T> String.parseJsonOrNull(parser: (String) -> T): T? {
    return try {
        parser(this)
    } catch (e: JSONException) {
        null
    } catch (e: Exception) {
        null
    }
}

/**
 * Parse JSON with custom error message.
 * 
 * @param T Return type
 * @param errorMessage Custom error message prefix
 * @param parser Function to parse the JSON string
 * @return Parsed result or throws exception
 * @throws Exception with custom message on parse failure
 */
inline fun <T> String.parseJson(
    errorMessage: String,
    parser: (String) -> T
): T {
    return try {
        parser(this)
    } catch (e: JSONException) {
        throw Exception("$errorMessage: ${e.message}", e)
    } catch (e: Exception) {
        throw Exception("$errorMessage: ${e.message}", e)
    }
}

/**
 * Run block with exception handling for network operations.
 * 
 * Usage:
 * ```kotlin
 * val result = runCatchingNetwork {
 *     api.makeRequest()
 * }
 * ```
 * 
 * @param T Return type
 * @param block Operation to execute
 * @return Result containing success value or caught exception
 */
inline fun <T> runCatchingNetwork(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e // Don't catch coroutine cancellation
    } catch (e: Exception) {
        Result.failure(e)
    }
}

/**
 * Safe execute with null fallback.
 * 
 * Usage:
 * ```kotlin
 * val value = safeExecute {
 *     riskyOperation()
 * }
 * ```
 * 
 * @param T Return type
 * @param fallback Default value to return on exception
 * @param block Operation to execute safely
 * @return Result or fallback value on exception
 */
inline fun <T> safeExecute(fallback: T, block: () -> T): T {
    return try {
        block()
    } catch (e: Exception) {
        fallback
    }
}

/**
 * Safe execute with nullable fallback.
 * 
 * @param T Return type  
 * @param block Operation to execute safely
 * @return Result or null on exception
 */
inline fun <T> safeExecuteOrNull(block: () -> T): T? {
    return try {
        block()
    } catch (e: Exception) {
        null
    }
}
