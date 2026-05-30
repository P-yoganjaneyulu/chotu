package com.chotu.safety

import com.chotu.core.state.ScreenContext
import com.chotu.platform.AccessibilityController
import javax.inject.Inject
import javax.inject.Singleton

enum class Gate { HEALTH, SAFETY, INTENT }

sealed class GuardResult {
    object Allowed : GuardResult()
    data class Blocked(val reason: String, val gate: Gate) : GuardResult()
    data class Autonomous(val shouldNarrate: Boolean) : GuardResult()
}

@Singleton
class ExecutionGuard @Inject constructor(
    private val healthGuard: HealthGuard,
    private val screenGuard: ScreenGuard,
    private val intentGuard: IntentGuard,
    private val autonomousGuard: AutonomousGuard,
    private val accessibilityController: AccessibilityController
) {
    suspend fun check(screenContext: ScreenContext): GuardResult {
        when (healthGuard.check()) {
            HealthStatus.BLOCKED -> return GuardResult.Blocked("Phone resources critical", Gate.HEALTH)
            HealthStatus.WARNING -> { }
            HealthStatus.OK -> { }
        }

        val focusedNode = accessibilityController.getCurrentScreen()
        when (screenGuard.check(screenContext, focusedNode)) {
            ScreenSafety.DANGEROUS -> return GuardResult.Blocked("Sensitive screen detected: ${screenContext.sensitiveType}", Gate.SAFETY)
            ScreenSafety.SENSITIVE -> return GuardResult.Blocked("Banking app detected: ${screenContext.packageName}", Gate.SAFETY)
            ScreenSafety.SAFE -> { }
        }

        when (intentGuard.check()) {
            IntentSafety.EXCEEDED -> return GuardResult.Blocked("Step limit reached (20)", Gate.INTENT)
            IntentSafety.UNAUTHORIZED -> return GuardResult.Blocked("No active task", Gate.INTENT)
            IntentSafety.APPROVED -> { }
        }

        val shouldNarrate = autonomousGuard.shouldNarrate(screenContext.packageName)
        if (shouldNarrate) {
            return GuardResult.Autonomous(shouldNarrate = true)
        }

        return GuardResult.Allowed
    }
}
