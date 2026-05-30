package com.chotu.resilience

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Circuit Breaker for VLM Cascade
 * States: CLOSED (normal) → OPEN (blocking) → HALF_OPEN (testing)
 *
 * Configuration per research §1:
 * - Local VLM: failureThreshold=3, resetTimeoutMs=30s
 * - Cloud VLM: failureThreshold=5, resetTimeoutMs=60s
 *
 * @param name Identifier for this circuit breaker
 * @param failureThreshold Number of consecutive failures before opening
 * @param resetTimeoutMs Time in ms before attempting to close from OPEN state
 * @param halfOpenCalls Number of calls allowed in HALF_OPEN state
 * @param halfOpenSuccessThreshold Successes needed in HALF_OPEN to close
 */
class CircuitBreaker(
    @PublishedApi
    internal val name: String,
    @PublishedApi
    internal val failureThreshold: Int = 5,
    @PublishedApi
    internal val resetTimeoutMs: Long = 30_000L,
    @PublishedApi
    internal val halfOpenCalls: Int = 3,
    @PublishedApi
    internal val halfOpenSuccessThreshold: Int = 2
) {
    enum class State { CLOSED, OPEN, HALF_OPEN }

    @Volatile
    @PublishedApi
    internal var state: State = State.CLOSED

    @PublishedApi
    internal val failureCount = AtomicInteger(0)
    @PublishedApi
    internal val successCount = AtomicInteger(0)
    @PublishedApi
    internal val halfOpenCallCount = AtomicInteger(0)
    private val lastFailureTime = AtomicLong(0)
    private val lastStateChange = AtomicLong(System.currentTimeMillis())
    
    @PublishedApi
    internal val mutex = Mutex()

    val isClosed: Boolean get() = state == State.CLOSED
    val isOpen: Boolean get() = state == State.OPEN
    val isHalfOpen: Boolean get() = state == State.HALF_OPEN

    val currentState: State get() = state

    val totalFailures: Int get() = failureCount.get()
    val totalSuccesses: Int get() = successCount.get()

    /**
     * Execute with circuit breaker protection
     * @param fallback Function to call when circuit is open
     * @param operation Function to execute within circuit protection
     * @return Result containing success or failure with exception
     */
    suspend inline fun <T> execute(
        fallback: () -> T,
        operation: () -> T
    ): Result<T> = mutex.withLock {
        when (state) {
            State.OPEN -> {
                if (checkShouldAttemptReset()) {
                    doTransitionTo(State.HALF_OPEN)
                    doExecuteInHalfOpen(fallback, operation)
                } else {
                    Result.failure(CircuitOpenException("$name circuit is OPEN"))
                }
            }
            State.HALF_OPEN -> {
                doExecuteInHalfOpen(fallback, operation)
            }
            State.CLOSED -> {
                doExecuteInClosed(fallback, operation)
            }
        }
    }

    /**
     * Execute with circuit breaker protection, returning nullable type
     */
    suspend inline fun <T> executeOrNull(
        operation: () -> T
    ): T? = mutex.withLock {
        when (state) {
            State.OPEN -> {
                if (checkShouldAttemptReset()) {
                    doTransitionTo(State.HALF_OPEN)
                    doExecuteInHalfOpenOrNull(operation)
                } else {
                    null
                }
            }
            State.HALF_OPEN -> {
                doExecuteInHalfOpenOrNull(operation)
            }
            State.CLOSED -> {
                doExecuteInClosedOrNull(operation)
            }
        }
    }

    @PublishedApi
    internal inline fun <T> doExecuteInClosed(
        fallback: () -> T,
        operation: () -> T
    ): Result<T> {
        return try {
            val result = operation()
            doRecordSuccess()
            Result.success(result)
        } catch (e: Exception) {
            doRecordFailure()
            if (state == State.OPEN) {
                Result.failure(e)
            } else {
                Result.success(fallback())
            }
        }
    }

    @PublishedApi
    internal inline fun <T> doExecuteInClosedOrNull(operation: () -> T): T? {
        return try {
            val result = operation()
            doRecordSuccess()
            result
        } catch (e: Exception) {
            doRecordFailure()
            null
        }
    }

    @PublishedApi
    internal inline fun <T> doExecuteInHalfOpen(
        fallback: () -> T,
        operation: () -> T
    ): Result<T> {
        if (halfOpenCallCount.get() >= halfOpenCalls) {
            return Result.success(fallback())
        }

        halfOpenCallCount.incrementAndGet()

        return try {
            val result = operation()
            successCount.incrementAndGet()

            if (successCount.get() >= halfOpenSuccessThreshold) {
                doTransitionTo(State.CLOSED)
            }

            Result.success(result)
        } catch (e: Exception) {
            doTransitionTo(State.OPEN)
            Result.failure(e)
        }
    }

    @PublishedApi
    internal inline fun <T> doExecuteInHalfOpenOrNull(operation: () -> T): T? {
        if (halfOpenCallCount.get() >= halfOpenCalls) {
            return null
        }

        halfOpenCallCount.incrementAndGet()

        return try {
            val result = operation()
            successCount.incrementAndGet()

            if (successCount.get() >= halfOpenSuccessThreshold) {
                doTransitionTo(State.CLOSED)
            }

            result
        } catch (e: Exception) {
            doTransitionTo(State.OPEN)
            null
        }
    }

    @PublishedApi
    internal fun doRecordFailure() {
        val newCount = failureCount.incrementAndGet()
        lastFailureTime.set(System.currentTimeMillis())

        if (newCount >= failureThreshold) {
            doTransitionTo(State.OPEN)
        }
    }

    @PublishedApi
    internal fun doRecordSuccess() {
        failureCount.set(0)
        successCount.set(0)
    }

    @PublishedApi
    internal fun checkShouldAttemptReset(): Boolean {
        return System.currentTimeMillis() - lastFailureTime.get() >= resetTimeoutMs
    }

    @PublishedApi
    internal fun doTransitionTo(newState: State) {
        val oldState = state
        state = newState
        lastStateChange.set(System.currentTimeMillis())

        when (newState) {
            State.CLOSED -> {
                failureCount.set(0)
                successCount.set(0)
                halfOpenCallCount.set(0)
            }
            State.HALF_OPEN -> {
                successCount.set(0)
                halfOpenCallCount.set(0)
            }
            State.OPEN -> {
                halfOpenCallCount.set(0)
            }
        }

        onStateChange?.invoke(oldState, newState)
    }

    var onStateChange: ((State, State) -> Unit)? = null

    /**
     * Force the circuit to a specific state (for testing/admin)
     */
    fun forceState(newState: State) {
        doTransitionTo(newState)
    }

    /**
     * Reset the circuit breaker to initial state
     */
    fun reset() {
        doTransitionTo(State.CLOSED)
    }

    /**
     * Get current metrics for monitoring
     */
    fun getMetrics(): CircuitMetrics = CircuitMetrics(
        name = name,
        state = state,
        failureCount = failureCount.get(),
        successCount = successCount.get(),
        lastFailureTime = lastFailureTime.get(),
        lastStateChange = lastStateChange.get(),
        resetTimeoutMs = resetTimeoutMs,
        halfOpenCallsRemaining = halfOpenCalls - halfOpenCallCount.get()
    )

    companion object {
        /**
         * Create circuit breaker for Local VLM
         */
        fun forLocalVLM(): CircuitBreaker = CircuitBreaker(
            name = "local_vlm",
            failureThreshold = 3,
            resetTimeoutMs = 30_000L,
            halfOpenCalls = 2,
            halfOpenSuccessThreshold = 1
        )

        /**
         * Create circuit breaker for Cloud VLM
         */
        fun forCloudVLM(): CircuitBreaker = CircuitBreaker(
            name = "cloud_vlm",
            failureThreshold = 5,
            resetTimeoutMs = 60_000L,
            halfOpenCalls = 3,
            halfOpenSuccessThreshold = 2
        )
    }
}

/**
 * Metrics snapshot for circuit breaker state
 */
data class CircuitMetrics(
    val name: String,
    val state: CircuitBreaker.State,
    val failureCount: Int,
    val successCount: Int,
    val lastFailureTime: Long,
    val lastStateChange: Long,
    val resetTimeoutMs: Long,
    val halfOpenCallsRemaining: Int
) {
    val uptimeSinceLastStateChange: Long
        get() = System.currentTimeMillis() - lastStateChange

    val isHealthy: Boolean
        get() = state == CircuitBreaker.State.CLOSED
}

/**
 * Exception thrown when circuit is open
 */
class CircuitOpenException(message: String) : Exception(message)
