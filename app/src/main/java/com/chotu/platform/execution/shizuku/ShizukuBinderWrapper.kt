package com.chotu.platform.execution.shizuku

import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import rikka.shizuku.SystemServiceHelper

/**
 * Wrapper for Shizuku Binder IPC operations.
 * Provides access to hidden system APIs through Shizuku's binder tunnel.
 *
 * This enables:
 * - IActivityTaskManager for activity identification
 * - IPackageManager for package operations
 * - ISettings for system settings
 * - And other hidden AIDL interfaces
 *
 * **Important**: Requires Shizuku to be installed and running with permission granted.
 *
 * @see <a href="https://shizuku.rikka.app/">Shizuku</a>
 */
object ShizukuSystemService {
    private const val TAG = "ShizukuSystemService"
    private const val CACHE_DURATION_MS = 5000L
    
    // System service names for system services
    const val ACTIVITY_TASK_SERVICE = "activity_task"
    const val PACKAGE_SERVICE = "package"
    const val SETTINGS_SERVICE = "settings"
    const val INPUT_SERVICE = "input"
    const val DISPLAY_SERVICE = "display"
    
    private var cachedBinder: IBinder? = null
    private var cacheTimestamp: Long = 0
    private var cachedServiceName: String? = null
    
    /**
     * Checks if Shizuku is available and responding.
     */
    fun isShizukuAvailable(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (e: Exception) {
            Log.w(TAG, "Shizuku ping failed: ${e.message}")
            false
        }
    }
    
    /**
     * Checks if Shizuku has the required permission.
     */
    fun hasPermission(): Boolean {
        if (!isShizukuAvailable()) return false
        return try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            Log.w(TAG, "Permission check failed: ${e.message}")
            false
        }
    }
    
    /**
     * Gets the binder for a system service through Shizuku.
     * Uses SystemServiceHelper from the Shizuku API.
     */
    fun getSystemServiceBinder(serviceName: String): IBinder? {
        if (!hasPermission()) {
            Log.w(TAG, "Shizuku permission not available")
            return null
        }
        
        val now = System.currentTimeMillis()
        
        // Return cached binder if still valid
        if (cachedBinder != null && 
            cachedServiceName == serviceName && 
            now - cacheTimestamp < CACHE_DURATION_MS) {
            return cachedBinder
        }
        
        return try {
            // SystemServiceHelper.getSystemService wraps the call through Shizuku
            val binder = SystemServiceHelper.getSystemService(serviceName)
            if (binder != null) {
                cachedBinder = binder
                cacheTimestamp = now
                cachedServiceName = serviceName
            }
            binder
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get system service $serviceName: ${e.message}")
            null
        }
    }
    
    /**
     * Invalidates the cached binder, forcing a fresh fetch on next call.
     */
    fun invalidateCache() {
        cachedBinder = null
        cacheTimestamp = 0
        cachedServiceName = null
    }
}

/**
 * Wrapper for Shizuku shell command execution.
 * Provides a safer interface to run shell commands through Shizuku.
 */
class ShizukuShellExecutor {
    
    companion object {
        private const val TAG = "ShizukuShellExecutor"
        private const val DEFAULT_TIMEOUT_MS = 30000L
        
        // Allowed commands whitelist for security
        // SECURITY: Minimal set required for Shizuku shell execution
        // Aligned with ShellService whitelist - no file access commands
        private val ALLOWED_COMMANDS = setOf(
            "input",      // User input simulation
            "screencap", // Screenshot capture
            "wm",        // Window manager
            "getprop",   // Property queries (read-only)
            "dumpsys",   // System diagnostics (read-only)
            "pm",        // Package manager queries
            "settings",  // Settings queries
            "am",        // Activity manager
            "svc"        // Service control
        )
    }
    
    private var isDestroyed = false
    
    /**
     * Executes a shell command via Shizuku.
     *
     * @param command The command to execute
     * @param timeoutMs Timeout in milliseconds
     * @return ShellResult with output or error
     */
    suspend fun execute(command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ShellResult {
        if (isDestroyed) {
            return ShellResult.Error("Executor is destroyed")
        }
        
        if (!ShizukuSystemService.hasPermission()) {
            return ShellResult.Error("Shizuku permission not available")
        }
        
        // Validate command
        val validation = validateCommand(command)
        if (!validation.isValid) {
            return ShellResult.Error(validation.error ?: "Invalid command")
        }
        
        return withContext(Dispatchers.IO) {
            try {
                val startTime = System.currentTimeMillis()
                
                // Use Shizuku's newProcess via reflection since it's private
                val process = createShizukuProcess(
                    arrayOf("sh", "-c", command),
                    null,
                    null
                )
                
                if (process == null) {
                    return@withContext ShellResult.Error("Failed to create Shizuku process")
                }
                
                // Wait for completion with timeout
                val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                
                if (!finished) {
                    process.destroyForcibly()
                    return@withContext ShellResult.Timeout(command)
                }
                
                val exitCode = process.exitValue()
                val output = process.inputStream.bufferedReader().readText()
                val error = process.errorStream.bufferedReader().readText()
                val duration = System.currentTimeMillis() - startTime
                
                if (exitCode == 0) {
                    ShellResult.Success(
                        output = output.trim(),
                        durationMs = duration
                    )
                } else {
                    ShellResult.NonZeroExit(
                        exitCode = exitCode,
                        output = output.trim(),
                        error = error.trim(),
                        durationMs = duration
                    )
                }
            } catch (e: java.util.concurrent.TimeoutException) {
                ShellResult.Timeout(command)
            } catch (e: Exception) {
                Log.e(TAG, "Shell execution failed: ${e.message}", e)
                ShellResult.Exception(e.message ?: "Unknown error", e)
            }
        }
    }
    
    /**
     * Creates a new process via Shizuku using reflection (since newProcess is private).
     */
    private fun createShizukuProcess(
        command: Array<String>,
        environment: Array<String>?,
        uid: IntArray?
    ): Process? {
        return try {
            // Access the private newProcess method via reflection
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                IntArray::class.java
            )
            method.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            method.invoke(null, command, environment, uid) as? Process
        } catch (e: Exception) {
            Log.e(TAG, "Failed to invoke Shizuku.newProcess: ${e.message}")
            null
        }
    }
    
    /**
     * Executes input tap command.
     */
    suspend fun tap(x: Int, y: Int): ShellResult {
        return execute("input tap $x $y")
    }
    
    /**
     * Executes input swipe command.
     */
    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 300): ShellResult {
        return execute("input swipe $x1 $y1 $x2 $y2 $durationMs")
    }
    
    /**
     * Executes input text command (with sanitization).
     */
    suspend fun inputText(text: String): ShellResult {
        // Sanitize text to prevent injection
        val sanitized = text
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace(" ", "\\ ")
        return execute("input text \"$sanitized\"")
    }
    
    /**
     * Executes input keyevent command.
     */
    suspend fun keyEvent(keyCode: Int): ShellResult {
        return execute("input keyevent $keyCode")
    }
    
    /**
     * Takes a screenshot using screencap.
     */
    suspend fun screencap(): ShellResult {
        return execute("screencap -p /sdcard/chotu_screenshot.png")
    }
    
    /**
     * Destroys the executor, preventing further commands.
     */
    fun destroy() {
        isDestroyed = true
    }
    
    private fun validateCommand(command: String): ValidationResult {
        if (command.isBlank()) {
            return ValidationResult(false, "Empty command")
        }
        
        val parts = command.trim().split(Regex("\\s+"))
        val baseCommand = parts.firstOrNull() ?: return ValidationResult(false, "No command")
        
        if (baseCommand !in ALLOWED_COMMANDS) {
            return ValidationResult(false, "Command '$baseCommand' not allowed")
        }
        
        return ValidationResult(true)
    }
    
    private data class ValidationResult(
        val isValid: Boolean,
        val error: String? = null
    )
}

/**
 * Result of a shell command execution.
 */
sealed class ShellResult {
    data class Success(
        val output: String,
        val durationMs: Long
    ) : ShellResult()
    
    data class NonZeroExit(
        val exitCode: Int,
        val output: String,
        val error: String,
        val durationMs: Long
    ) : ShellResult()
    
    data class Timeout(val command: String) : ShellResult()
    
    data class Error(val message: String) : ShellResult()
    
    data class Exception(val message: String, val exception: Throwable) : ShellResult()
    
    val isSuccess: Boolean get() = this is Success
    val outputOrNull: String? get() = (this as? Success)?.output
}
