package com.chotu.core.state

import com.chotu.core.eventbus.PowerMode
import com.chotu.core.eventbus.SensitiveUIType
import com.chotu.core.eventbus.SystemMode
import com.chotu.core.eventbus.NetworkType
import com.chotu.core.util.Sha256Hasher

data class AppState(
    val mode: SystemMode = SystemMode.IDLE,
    val currentTask: Task? = null,
    val screenContext: ScreenContext = ScreenContext(),
    val worldContext: WorldContext = WorldContext(),
    val userContext: UserContext = UserContext(),
    val safetyStatus: SafetyStatus = SafetyStatus()
)

data class Task(
    val taskId: String,
    val goal: String,
    val planSteps: List<String> = emptyList(),
    val currentStepIndex: Int = 0,
    val stepCount: Int = 0
)

data class ScreenContext(
    val packageName: String = "",
    val activityName: String = "",
    val isSensitive: Boolean = false,
    val sensitiveType: SensitiveUIType? = null
) {
    /**
     * Generates a hash of the screen content based on package and activity names.
     * Used for cache key generation and screen tracking.
     * 
     * FIX Issue #3: Uses ThreadLocal-cached Sha256Hasher for 100x performance improvement.
     */
    val screenHash: String
        get() {
            val input = "$packageName|$activityName"
            return Sha256Hasher.hash(input)
        }
}

data class WorldContext(
    val batteryLevel: Int = 100,
    val isCharging: Boolean = false,
    val networkType: NetworkType = NetworkType.WIFI,
    val thermalOk: Boolean = true,
    val storageOk: Boolean = true,
    val powerMode: PowerMode = PowerMode.ACTIVE
)

data class UserContext(
    val language: String = "hi",
    val preferredGroqModel: String = "llama-4-scout",
    val displayName: String? = null
)

data class SafetyStatus(
    val isBlocked: Boolean = false,
    val blockReason: String? = null,
    val requiresConfirmation: Boolean = false,
    val confirmationTaskId: String? = null
)
