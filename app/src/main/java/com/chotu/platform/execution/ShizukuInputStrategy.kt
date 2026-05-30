package com.chotu.platform.execution

import android.util.Log
import com.chotu.platform.execution.shizuku.ShellResult
import com.chotu.platform.execution.shizuku.ShizukuShellExecutor
import com.chotu.platform.execution.shizuku.ShizukuSystemService

/**
 * Input strategy using Shizuku shell commands.
 * 
 * Fallback for when binder IPC is unavailable.
 * Uses "input tap", "input swipe", "input text" commands.
 * 
 * Part of InputExecutionService refactoring to separate concerns.
 * Implements InputStrategy interface for consistency.
 */
class ShizukuInputStrategy : InputStrategy {
    
    companion object {
        private const val TAG = "ShizukuInputStrategy"
    }
    
    private val shellExecutor = ShizukuShellExecutor()
    
    /**
     * Check if Shizuku input is available.
     */
    override fun isAvailable(): Boolean = ShizukuSystemService.hasPermission()
    
    /**
     * Execute tap via shell command.
     */
    override suspend fun executeTap(x: Int, y: Int): ExecutionResult {
        return checkPermissionAndExecute {
            val result = shellExecutor.tap(x, y)
            result.toExecutionResult(ExecutionMethod.SHIZUKU_SHELL) {
                "Tapped at ($x, $y) via shell"
            }
        }
    }
    
    /**
     * Execute long press via shell (simulated with swipe to same point).
     */
    override suspend fun executeLongPress(x: Int, y: Int): ExecutionResult {
        return checkPermissionAndExecute {
            val result = shellExecutor.swipe(x, y, x, y, 1000)
            result.toExecutionResult(ExecutionMethod.SHIZUKU_SHELL) {
                "Long pressed at ($x, $y)"
            }
        }
    }
    
    /**
     * Execute swipe via shell command.
     */
    override suspend fun executeSwipe(
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        durationMs: Int
    ): ExecutionResult {
        return checkPermissionAndExecute {
            val result = shellExecutor.swipe(x1, y1, x2, y2, durationMs)
            result.toExecutionResult(ExecutionMethod.SHIZUKU_SHELL) {
                "Swiped from ($x1, $y1) to ($x2, $y2)"
            }
        }
    }
    
    /**
     * Execute text input via shell command.
     */
    override suspend fun executeTextInput(text: String): ExecutionResult {
        return checkPermissionAndExecute {
            val result = shellExecutor.inputText(text)
            result.toExecutionResult(ExecutionMethod.SHIZUKU_SHELL) {
                "Input ${text.length} characters via shell"
            }
        }
    }
    
    /**
     * Execute key event via shell.
     */
    override suspend fun executeKeyEvent(keyCode: Int): ExecutionResult {
        return checkPermissionAndExecute {
            val result = shellExecutor.keyEvent(keyCode)
            result.toExecutionResult(ExecutionMethod.SHIZUKU_SHELL) {
                "Key event: $keyCode"
            }
        }
    }
    
    /**
     * Release resources.
     */
    override fun destroy() {
        shellExecutor.destroy()
    }
    
    /**
     * Extension function to convert ShellResult to ExecutionResult.
     * Consolidates duplicate when-expression across methods.
     */
    private fun ShellResult.toExecutionResult(
        method: ExecutionMethod,
        successDescription: () -> String
    ): ExecutionResult {
        return when (this) {
            is ShellResult.Success -> {
                ExecutionResult.Success(
                    method = method,
                    executionTimeMs = 0,
                    description = successDescription()
                )
            }
            is ShellResult.NonZeroExit -> {
                ExecutionResult.Failure(
                    attemptedMethods = listOf(method),
                    errors = listOf("Exit code $exitCode", error),
                    reason = FailureReason.UNKNOWN
                )
            }
            is ShellResult.Timeout -> {
                ExecutionResult.Failure(
                    attemptedMethods = listOf(method),
                    errors = listOf("Command timed out"),
                    reason = FailureReason.TIMEOUT
                )
            }
            else -> {
                ExecutionResult.Failure(
                    attemptedMethods = listOf(method),
                    errors = listOf(this.toString()),
                    reason = FailureReason.UNKNOWN
                )
            }
        }
    }
}
