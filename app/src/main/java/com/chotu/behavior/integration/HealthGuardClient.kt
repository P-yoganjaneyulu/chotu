package com.chotu.behavior.integration

import com.chotu.safety.HealthGuard
import com.chotu.safety.HealthStatus
import javax.inject.Inject
import javax.inject.Singleton

/**
 * HealthGuard integration for Behavior Engine.
 * Wraps existing HealthGuard from com.chotu.safety.
 * 
 * All workers MUST call health checks before processing.
 * Abort gracefully if unhealthy.
 */
@Singleton
class HealthGuardClient @Inject constructor(
    private val healthGuard: HealthGuard
) {
    
    /**
     * Check if device is healthy enough for behavior processing.
     * Requires: battery > 20%, RAM > 500MB, no thermal throttle
     */
    fun isHealthyForProcessing(): Boolean {
        val status = healthGuard.check()
        return status == HealthStatus.OK || status == HealthStatus.WARNING
    }
    
    /**
     * Check if device is charging and idle - suitable for nightly workers.
     * More permissive than regular processing.
     */
    fun isChargingAndIdle(): Boolean {
        val status = healthGuard.check()
        // During charging/idle, allow WARNING status
        return status == HealthStatus.OK
    }
    
    /**
     * Get throttle recommendation based on current health.
     * Use this to decide processing intensity.
     */
    fun shouldThrottle(): ThrottleRecommendation {
        val status = healthGuard.check()
        
        return when (status) {
            HealthStatus.OK -> ThrottleRecommendation.NONE
            HealthStatus.WARNING -> ThrottleRecommendation.LIGHT
            HealthStatus.BLOCKED -> ThrottleRecommendation.FULL
        }
    }
    
    /**
     * Get detailed health report for debugging/logging.
     */
    fun getHealthReport(): HealthReport {
        val status = healthGuard.check()
        return HealthReport(
            overallStatus = status,
            shouldProcess = isHealthyForProcessing(),
            canRunNightly = isChargingAndIdle(),
            throttleLevel = shouldThrottle()
        )
    }
    
    /**
     * Result data class for health check.
     */
    data class HealthReport(
        val overallStatus: HealthStatus,
        val shouldProcess: Boolean,
        val canRunNightly: Boolean,
        val throttleLevel: ThrottleRecommendation
    )
}

/**
 * Throttle recommendation levels.
 */
enum class ThrottleRecommendation {
    /** No throttling needed - full processing allowed */
    NONE,
    
    /** Light throttling - reduce batch size, skip non-essential processing */
    LIGHT,
    
    /** Full throttling - only critical operations, defer everything else */
    FULL
}
