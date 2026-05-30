package com.chotu.resilience

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Registry for all circuit breakers in the application.
 * Provides centralized management and monitoring.
 * Thread-safe implementation using ConcurrentHashMap.
 * 
 * Architecture: Proper structured concurrency
 * - Uses limitedParallelism(2) to bound concurrent metric updates
 * - Prevents unbounded coroutine creation
 */
object CircuitBreakerRegistry {

    // Thread-safe map for circuit breakers
    private val circuitBreakers = ConcurrentHashMap<String, CircuitBreaker>()
    
    // Proper scope with limited parallelism - bounds concurrent metric updates
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default.limitedParallelism(2)
    )

    private val _allMetrics = MutableStateFlow<List<CircuitMetrics>>(emptyList())
    val allMetrics: StateFlow<List<CircuitMetrics>> = _allMetrics.asStateFlow()

    private val _globalHealth = MutableStateFlow(GlobalHealthStatus.HEALTHY)
    val globalHealth: StateFlow<GlobalHealthStatus> = _globalHealth.asStateFlow()

    init {
        initializeDefaultBreakers()
        startMetricsUpdater()
    }

    /**
     * Initialize default circuit breakers for VLM cascade
     */
    private fun initializeDefaultBreakers() {
        register(CircuitBreaker.forLocalVLM())
        register(CircuitBreaker.forCloudVLM())
    }

    /**
     * Register a circuit breaker
     */
    fun register(breaker: CircuitBreaker) {
        circuitBreakers[breaker.name] = breaker

        breaker.onStateChange = { oldState, newState ->
            onBreakerStateChanged(breaker.name, oldState, newState)
        }

        updateGlobalHealth()
    }

    /**
     * Get circuit breaker by name
     */
    fun get(name: String): CircuitBreaker? = circuitBreakers[name]

    /**
     * Get or create circuit breaker for a VLM model.
     * Thread-safe using computeIfAbsent.
     */
    fun getForModel(modelName: String): CircuitBreaker {
        return circuitBreakers.computeIfAbsent(modelName) {
            CircuitBreaker(
                name = modelName,
                failureThreshold = 5,
                resetTimeoutMs = 60_000L
            )
        }
    }

    /**
     * Remove a circuit breaker from registry
     */
    fun unregister(name: String) {
        circuitBreakers.remove(name)
        updateGlobalHealth()
    }

    /**
     * Execute operation through registered circuit breaker
     */
    suspend fun <T> execute(
        breakerName: String,
        fallback: () -> T,
        operation: () -> T
    ): Result<T> {
        val breaker = circuitBreakers[breakerName]
            ?: return Result.success(fallback())

        return breaker.execute(fallback, operation)
    }

    /**
     * Get metrics for all circuit breakers
     */
    fun getAllMetrics(): List<CircuitMetrics> {
        return circuitBreakers.values.map { it.getMetrics() }
    }

    /**
     * Get metrics for specific circuit breaker
     */
    fun getMetrics(name: String): CircuitMetrics? {
        return circuitBreakers[name]?.getMetrics()
    }

    /**
     * Reset all circuit breakers
     */
    fun resetAll() {
        circuitBreakers.values.forEach { it.reset() }
        updateGlobalHealth()
    }

    /**
     * Force open all circuit breakers (for emergency situations)
     */
    fun forceOpenAll() {
        circuitBreakers.values.forEach { breaker ->
            breaker.forceState(CircuitBreaker.State.OPEN)
        }
        updateGlobalHealth()
    }

    /**
     * Get circuit breaker status summary
     */
    fun getStatusSummary(): CircuitBreakerStatusSummary {
        val metrics = getAllMetrics()
        return CircuitBreakerStatusSummary(
            totalBreakers = metrics.size,
            healthyCount = metrics.count { it.isHealthy },
            openCount = metrics.count { it.state == CircuitBreaker.State.OPEN },
            halfOpenCount = metrics.count { it.state == CircuitBreaker.State.HALF_OPEN },
            globalHealth = _globalHealth.value,
            breakers = metrics
        )
    }

    private fun onBreakerStateChanged(name: String, oldState: CircuitBreaker.State, newState: CircuitBreaker.State) {
        updateGlobalHealth()
    }

    private fun updateGlobalHealth() {
        val metrics = getAllMetrics()
        val openCount = metrics.count { it.state == CircuitBreaker.State.OPEN }
        val halfOpenCount = metrics.count { it.state == CircuitBreaker.State.HALF_OPEN }

        _globalHealth.value = when {
            openCount == metrics.size && metrics.isNotEmpty() -> GlobalHealthStatus.CRITICAL
            openCount > metrics.size / 2 -> GlobalHealthStatus.DEGRADED
            halfOpenCount > 0 -> GlobalHealthStatus.RECOVERING
            else -> GlobalHealthStatus.HEALTHY
        }

        _allMetrics.value = metrics
    }

    private fun startMetricsUpdater() {
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(5000)
                _allMetrics.value = getAllMetrics()
            }
        }
    }

    enum class GlobalHealthStatus {
        HEALTHY,
        RECOVERING,
        DEGRADED,
        CRITICAL
    }
}

/**
 * Summary of all circuit breaker statuses
 */
data class CircuitBreakerStatusSummary(
    val totalBreakers: Int,
    val healthyCount: Int,
    val openCount: Int,
    val halfOpenCount: Int,
    val globalHealth: CircuitBreakerRegistry.GlobalHealthStatus,
    val breakers: List<CircuitMetrics>
)
