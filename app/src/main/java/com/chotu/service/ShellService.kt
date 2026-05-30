package com.chotu.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.chotu.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * ShellService - Android Foreground Service for shell command execution
 * 
 * This service runs as an Android Service (not Shizuku UserService), allowing 
 * shell command execution with proper Android lifecycle management.
 * 
 * SECURITY: ShellExecutor handles all command validation - same security layers
 * as before: whitelist validation, metacharacter detection, argument validation.
 */
class ShellService : Service() {

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ShellExecutor instance - lazy to allow ProcessFactory injection
    val shellExecutor: ShellExecutor by lazy {
        ShellExecutor(DefaultProcessFactory())
    }

    // Clean Architecture: Thin Service wrapper
    inner class LocalBinder : Binder() {
        fun getService(): ShellService = this@ShellService
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        Log.d(TAG, "ShellService created")
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
        Log.d(TAG, "ShellService destroyed")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Shell Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shell command execution service"
                setShowBadge(false)
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Shell Service")
            .setContentText("Running shell commands")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "ShellService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "shell_service_channel"
    }
}

/**
 * ShellExecutor - Business logic for shell command execution
 * 
 * Separated from ShellService following Clean Architecture principles.
 * Handles all command validation and execution.
 */
class ShellExecutor(
    private val processFactory: ProcessFactory
) {
    companion object {
        private const val TAG = "ShellExecutor"
        private const val TIMEOUT_MS = 30000L // 30 second timeout to prevent UI freeze
        
        // Whitelist of allowed commands - only these commands can be executed
        // SECURITY: Restricted to essential commands for automation platform
        private val ALLOWED_COMMANDS = setOf(
            "settings",   // System settings queries
            "dumpsys",    // System service diagnostics (read-only)
            "pm",         // Package manager (query operations)
            "input",      // User input simulation (tap, swipe, text)
            "screencap",  // Screenshot capture
            "getprop",    // Property queries (read-only)
            "wm",         // Window manager (display operations)
            "am",         // Activity manager (launch intents)
            "svc"         // Service control (power, wifi)
        )
        
        // Shell metacharacters that enable injection
        private val SHELL_METACHAR = Regex("[;&|`$(){}\\[\\]!<>*?>|]")
        
        // Arguments may contain alphanumeric, underscore, hyphen, dot, equals
        private val SAFE_ARG_PATTERN = Regex("^[a-zA-Z0-9/_\\-.=@:+,#]+$")
        
        private val WHITESPACE = Regex("\\s+")
        
        // Characters that indicate command chaining/injection attempts
        private val COMMAND_CHAINING = Regex("[;|]&&?|[|]{2}")
        
        // Dangerous patterns that could be used for privilege escalation
        private val DANGEROUS_PATTERNS = listOf(
            Regex("rm\\s+-rf\\s+/"),           // rm -rf /
            Regex(">\\s*/dev/sda"),            // Direct disk write
            Regex("chmod\\s+777\\s+/etc"),     // Permission escalation
            Regex("wget.*\\|\\s*sh"),           // Download and execute
            Regex("curl.*\\|\\s*sh"),           // Download and execute
            Regex("nc\\s+-[el]"),              // Netcat reverse shell
            Regex("/etc/passwd"),               // Sensitive file access
            Regex("su\\s+-"),                   // User switching
        )
    }

    suspend fun execute(command: String): CommandResult {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            validateCommand(command)?.let { 
                return@withContext CommandResult.Error(-1, it)
            }

            val parts = WHITESPACE.split(command.trim()).filter { it.isNotEmpty() }
            val baseCommand = parts[0]
            val args = if (parts.size > 1) parts.subList(1, parts.size) else emptyList()
            
            val process = processFactory.create(
                if (!containsShellOperators(command)) {
                    arrayOf(baseCommand) + args.toTypedArray()
                } else {
                    arrayOf("sh", "-c", command)
                }
            )
            
            try {
                val finished = process.waitFor(TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                
                if (!finished) {
                    process.destroyForcibly()
                    return@withContext CommandResult.Timeout
                }

                val exitCode = process.exitValue()
                val output = process.inputStream.bufferedReader().readText()
                val error = process.errorStream.bufferedReader().readText()
                
                when {
                    exitCode == 0 -> CommandResult.Success(exitCode, output.ifEmpty { "Success" })
                    else -> CommandResult.Error(exitCode, error.ifEmpty { output })
                }
            } catch (e: Exception) {
                CommandResult.Error(-1, e.message ?: "Unknown error")
            }
        }
    }
    
    /**
     * Validates command against whitelist and checks for dangerous characters.
     * Returns null if valid, error message if invalid.
     */
    private fun validateCommand(command: String): String? {
        if (command.isBlank()) return "Error: Empty command"
        
        // Check for dangerous patterns first
        for (pattern in DANGEROUS_PATTERNS) {
            if (pattern.containsMatchIn(command)) {
                return "Error: Command contains dangerous pattern"
            }
        }
        
        // Check for command chaining
        if (COMMAND_CHAINING.containsMatchIn(command)) {
            return "Error: Command chaining not allowed"
        }
        
        // Check for shell metacharacters
        if (SHELL_METACHAR.containsMatchIn(command)) {
            return "Error: Command contains forbidden shell metacharacters"
        }
        
        val parts = WHITESPACE.split(command.trim()).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "Error: Empty command"
        
        val baseCommand = parts[0]
        val args = if (parts.size > 1) parts.subList(1, parts.size) else emptyList()
        
        // CRITICAL: Check if base command is in whitelist
        if (baseCommand !in ALLOWED_COMMANDS) {
            return "Error: Command '$baseCommand' not allowed. Use: ${ALLOWED_COMMANDS.joinToString(", ")}"
        }
        
        // Validate each argument
        for (arg in args) {
            if (SHELL_METACHAR.containsMatchIn(arg)) {
                return "Error: Argument contains forbidden metacharacters"
            }
            
            if (arg.startsWith("-") && arg.contains(" ")) {
                return "Error: Suspicious argument pattern in '$arg'"
            }
            
            if (arg.startsWith("-") && arg.length > 2 && !SAFE_ARG_PATTERN.matches(arg)) {
                return "Error: Suspicious flag format in '$arg'"
            }
            
            if (arg.contains("..")) {
                return "Error: Path traversal not allowed"
            }
        }
        
        return null
    }
    
    private fun containsShellOperators(command: String): Boolean {
        return command.contains("|") ||
               command.contains(">") ||
               command.contains("<") ||
               command.contains("&&") ||
               command.contains("||") ||
               command.contains(";")
    }
}

/**
 * ProcessFactory - Interface for creating processes
 * 
 * Enables dependency injection for testability.
 */
interface ProcessFactory {
    fun create(command: Array<String>): Process
}

/**
 * DefaultProcessFactory - Default implementation using Runtime
 */
class DefaultProcessFactory : ProcessFactory {
    override fun create(command: Array<String>): Process {
        return Runtime.getRuntime().exec(command)
    }
}

/**
 * CommandResult - Sealed class result for type-safe command execution
 */
sealed class CommandResult {
    data class Success(val exitCode: Int, val output: String = "") : CommandResult()
    data class Error(val exitCode: Int, val message: String) : CommandResult()
    data object Timeout : CommandResult()
    data object ShuttingDown : CommandResult()
}
