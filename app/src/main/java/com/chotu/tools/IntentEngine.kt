package com.chotu.tools

import com.chotu.agent.ChotuAgentLoop
import com.chotu.analytics.AnalyticsTracker
import com.chotu.behavior.service.ExplicitBehaviorHandler
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.core.memory.MemorySystem
import com.chotu.core.memory.TaskHistoryEntity
import com.chotu.core.response.ChotuResponse
import com.chotu.core.response.RiskLevel
import com.google.common.annotations.VisibleForTesting

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

/**
 * IntentEngine processes user intents and orchestrates tool execution.
 * 
 * Architecture: Domain/Business Logic Layer
 * - Receives CoroutineScope via DI to separate infrastructure from business logic
 * - Coordinates between LLM (via ChotuAgentLoop), memory system, and tools
 * - Does NOT create its own coroutine scopes (infrastructure violation)
 * 
 * NOTE: VLM-based functionality has been migrated to ChotuAgentLoop.
 * IntentEngine now focuses on FastPathRouter patterns (direct tool execution).
 */
class IntentEngine(
    private val eventBus: EventBus,
    private val memorySystem: MemorySystem,
    private val screenTool: ScreenTool,
    private val memoryTool: MemoryTool,
    private val systemTool: SystemTool,
    private val analyticsTracker: AnalyticsTracker,
    private val scope: CoroutineScope, // DI-provided scope for async operations
    private val chotuAgentLoop: ChotuAgentLoop,
    private val explicitBehaviorHandler: ExplicitBehaviorHandler? = null
) {

    // Mutex for thread-safe access to pendingConfirmation
    private val confirmationMutex = Mutex()
    
    @Volatile private var pendingConfirmation: ((Boolean) -> Unit)? = null
    @Volatile private var currentStep = 0
    @Volatile private var totalSteps = 0
    @Volatile private var isExecuting = false

    suspend fun processIntent(userInput: String, images: List<ByteArray> = emptyList()): ChotuResponse {
        // Check for cancellation before starting
        scope.coroutineContext.ensureActive()

        confirmationMutex.withLock {
            if (isExecuting) {
                return ChotuResponse.Error("Already executing a task")
            }
            isExecuting = true
        }

        currentStep = 0
        val startTime = System.currentTimeMillis()
        
        // Check for explicit behavioral instruction first
        val handledExplicitly = explicitBehaviorHandler?.handleExplicitInstruction(userInput) == true
        if (handledExplicitly) {
            isExecuting = false
            analyticsTracker.logVoiceCommandSuccess("explicit_behavior", System.currentTimeMillis() - startTime)
            return ChotuResponse.ActionCompleted(
                summary = "Behavior learned: $userInput",
                stepsCompleted = 1
            )
        }
        
        try {
            val parsed = parseIntent(userInput)
            
            val result = when (parsed.type) {
                IntentType.ASK -> handleAsk(parsed)
                IntentType.ACTION -> handleAction(parsed, images)
                IntentType.QUERY -> handleQuery(parsed)
                IntentType.CONFIRM -> handleConfirm(parsed)
            }
            
            // Log successful command
            val executionTime = System.currentTimeMillis() - startTime
            analyticsTracker.logVoiceCommandSuccess(parsed.type.name.lowercase(), executionTime)
            
            return result
        } catch (e: Exception) {
            // Log failed command
            val executionTime = System.currentTimeMillis() - startTime
            analyticsTracker.logVoiceCommandFailure(
                errorType = e.javaClass.simpleName,
                commandType = "unknown"
            )
            throw e
        } finally {
            isExecuting = false
        }
    }

    @VisibleForTesting
    internal suspend fun parseIntent(input: String): ParsedIntent {
        val lower = input.lowercase()
        
        return when {
            lower.startsWith("open ") || lower.startsWith("launch ") -> {
                val target = input.substringAfter(" ").trim()
                ParsedIntent(IntentType.ACTION, action = "open_app", target = target)
            }
            lower.startsWith("click ") || lower.startsWith("tap ") -> {
                val target = input.substringAfter(" ").trim()
                ParsedIntent(IntentType.ACTION, action = "tap", target = target)
            }
            lower == "back" || lower == "go back" -> {
                ParsedIntent(IntentType.ACTION, action = "back")
            }
            lower == "home" || lower == "go home" -> {
                ParsedIntent(IntentType.ACTION, action = "home")
            }
            lower.startsWith("type ") || lower.startsWith("enter ") -> {
                val text = input.substringAfter(" ").trim()
                ParsedIntent(IntentType.ACTION, action = "type", text = text)
            }
            lower == "screenshot" || lower == "take screenshot" -> {
                ParsedIntent(IntentType.ACTION, action = "screenshot")
            }
            lower.startsWith("search ") -> {
                val query = input.substringAfter(" ").trim()
                ParsedIntent(IntentType.QUERY, action = "search", target = query)
            }
            lower.startsWith("remember ") -> {
                val content = input.substringAfter(" ").trim()
                ParsedIntent(IntentType.QUERY, action = "remember", text = content)
            }
            lower.startsWith("what is") || lower.startsWith("how to") || 
            lower.startsWith("find ") || lower.startsWith("show me") ||
            lower.contains("?") -> {
                ParsedIntent(IntentType.ASK, target = input)
            }
            else -> {
                val result = memorySystem.episodic.getRecentTasks()
                val tasks = when (result) {
                    is com.chotu.core.memory.EpisodicDbResult.Success -> result.data
                    is com.chotu.core.memory.EpisodicDbResult.Error -> emptyList()
                }
                val matchingTask = tasks.firstOrNull { it.goal.contains(input, ignoreCase = true) }
                if (matchingTask != null) {
                    ParsedIntent(IntentType.ACTION, action = "recall_task", target = matchingTask.goal)
                } else {
                    ParsedIntent(IntentType.ASK, target = input)
                }
            }
        }
    }

    private suspend fun handleAsk(parsed: ParsedIntent): ChotuResponse {
        return chotuAgentLoop.process(parsed.target ?: "")
    }

    private suspend fun handleAction(parsed: ParsedIntent, images: List<ByteArray>): ChotuResponse {
        val riskLevel = assessRisk(parsed)
        
        if (riskLevel == RiskLevel.HIGH) {
            return ChotuResponse.ConfirmationRequired(
                question = "This action may be risky: ${parsed.action}",
                context = parsed.target ?: parsed.action ?: "",
                riskLevel = RiskLevel.HIGH
            )
        }

        totalSteps = 1
        currentStep = 1

        val toolInput = when (parsed.action) {
            "open_app" -> ToolInput(
                text = parsed.target,
                context = mapOf("action" to "open_app")
            )
            "tap" -> {
                val coords = parseCoordinates(parsed.target)
                if (coords != null) {
                    ToolInput(context = mapOf("action" to "tap", "x" to coords.first, "y" to coords.second))
                } else {
                    return chotuAgentLoop.process("tap ${parsed.target}")
                }
            }
            "back" -> ToolInput(context = mapOf("action" to "back"))
            "home" -> ToolInput(context = mapOf("action" to "home"))
            "type" -> ToolInput(
                text = parsed.text,
                context = mapOf("action" to "type")
            )
            "screenshot" -> ToolInput(context = mapOf("action" to "screenshot"))
            "recall_task" -> {
                return actionCompleted("Recalled task: ${parsed.target}")
            }
            else -> return error("Unknown action: ${parsed.action}")
        }

        return screenTool.execute(toolInput)
    }

    private suspend fun handleQuery(parsed: ParsedIntent): ChotuResponse {
        return when (parsed.action) {
            "search" -> memoryTool.execute(ToolInput(
                text = parsed.target,
                context = mapOf("action" to "search")
            ))
            "remember" -> memoryTool.execute(ToolInput(
                text = parsed.text,
                context = mapOf("action" to "remember")
            ))
            "skills" -> memoryTool.execute(ToolInput(
                text = parsed.target ?: "en",
                context = mapOf("action" to "skills")
            ))
            "status" -> systemTool.execute(ToolInput(
                context = mapOf("action" to "status")
            ))
            "profile" -> memoryTool.execute(ToolInput(
                context = mapOf("action" to "profile")
            ))
            else -> error("Unknown query: ${parsed.action}")
        }
    }

    private suspend fun handleConfirm(parsed: ParsedIntent): ChotuResponse {
        return confirmationMutex.withLock {
            if (pendingConfirmation != null) {
                val confirmed = parsed.target?.lowercase()?.contains("yes") == true ||
                              parsed.target?.lowercase()?.contains("confirm") == true
                pendingConfirmation?.invoke(confirmed)
                pendingConfirmation = null
                ChotuResponse.ActionCompleted(
                    summary = if (confirmed) "Confirmed" else "Cancelled",
                    stepsCompleted = 1
                )
            } else {
                error("No pending confirmation")
            }
        }
    }

    suspend fun confirm(confirmed: Boolean) {
        confirmationMutex.withLock {
            pendingConfirmation?.invoke(confirmed)
            pendingConfirmation = null
        }
    }

    @VisibleForTesting
    internal fun assessRisk(parsed: ParsedIntent): RiskLevel {
        val sensitiveActions = listOf("open_app", "type")
        val sensitivePatterns = listOf("settings", "password", "payment", "bank", "credential")
        
        return when {
            parsed.action in sensitiveActions && parsed.target?.let { target ->
                sensitivePatterns.any { pattern -> target.contains(pattern, ignoreCase = true) }
            } == true -> RiskLevel.HIGH
            parsed.action in sensitiveActions -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
    }

    @VisibleForTesting
    internal fun parseCoordinates(input: String?): Pair<Int, Int>? {
        if (input == null) return null
        
        // Validate input - only allow digits, commas, spaces, and parentheses
        // This prevents shell injection through coordinate fields
        val sanitized = input.filter { it.isDigit() || it == ',' || it == ' ' || it == '(' || it == ')' }
        if (sanitized != input) {
            // Input contained dangerous characters - try with sanitized version
            val match = Regex("(\\d+)[,\\s]+(\\d+)").find(sanitized)
            return if (match != null) {
                val (x, y) = match.destructured
                Pair(x.toInt(), y.toInt())
            } else null
        }
        
        val match = Regex("(\\d+)[,\\s]+(\\d+)").find(input)
        return if (match != null) {
            val (x, y) = match.destructured
            Pair(x.toInt(), y.toInt())
        } else null
    }

    private fun actionCompleted(summary: String): ChotuResponse {
        return ChotuResponse.ActionCompleted(
            summary = summary,
            stepsCompleted = 1
        )
    }
    
    /**
     * Sanitizes user input to prevent shell injection.
     * Removes dangerous characters and limits length.
     */
    @VisibleForTesting
    internal fun sanitizeInput(input: String?): String? {
        if (input == null) return null
        
        // Remove dangerous shell characters
        val dangerous = Regex("[;&|$`\\\\'\"\\s]")
        val sanitized = input.replace(dangerous, "_")
        
        // Limit length to prevent DoS
        return sanitized.take(256)
    }

    private fun error(message: String) = ChotuResponse.Error(message)

    suspend fun stop() {
        confirmationMutex.withLock {
            pendingConfirmation = null
        }
        isExecuting = false
    }

    /**
     * Destroys the IntentEngine and cleans up resources.
     * Cancels the coroutine scope to prevent memory leaks.
     */
    /**
     * Cleanup method for releasing resources.
     * Note: CoroutineScope lifecycle is managed by the DI container, not this class.
     */
    suspend fun destroy() {
        stop()
    }

    /**
     * Cancellation-safe retry with exponential backoff.
     * 
     * Uses delay() instead of Thread.sleep() for proper coroutine cancellation support.
     * Checks ensureActive() to respect parent cancellation.
     * 
     * @param maxAttempts Maximum number of retry attempts
     * @param initialDelayMs Initial delay in milliseconds before first retry
     * @param maxDelayMs Maximum delay cap (for exponential backoff)
     * @param block Suspend function to execute with retry logic
     * @return Result containing success or last failure
     */
    suspend fun <T> retryWithBackoff(
        maxAttempts: Int = 3,
        initialDelayMs: Long = 1000L,
        maxDelayMs: Long = 10000L,
        block: suspend () -> T
    ): Result<T> {
        var currentDelay = initialDelayMs
        
        repeat(maxAttempts) { attempt ->
            // Check for cancellation before each attempt
            scope.coroutineContext.ensureActive()
            
            runCatching { block() }
                .onSuccess { return Result.success(it) }
                .onFailure { e ->
                    // Re-throw CancellationException to respect cancellation
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    
                    // If this was the last attempt, return failure
                    if (attempt == maxAttempts - 1) return Result.failure(e)
                    
                    // Check cancellation before delay
                    scope.coroutineContext.ensureActive()
                    
                    // Use delay() instead of Thread.sleep() - non-blocking and cancellation-safe
                    delay(currentDelay)
                    
                    // Exponential backoff with cap
                    currentDelay = minOf(currentDelay * 2, maxDelayMs)
                }
        }
        
        return Result.failure(Exception("Max retries exceeded"))
    }
}

enum class IntentType {
    ASK, ACTION, QUERY, CONFIRM
}

data class ParsedIntent(
    val type: IntentType,
    val action: String? = null,
    val target: String? = null,
    val text: String? = null
)
