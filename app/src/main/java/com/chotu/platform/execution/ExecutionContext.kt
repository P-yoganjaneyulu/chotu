package com.chotu.platform.execution

/**
 * Complete execution context passed to VLM for action planning.
 * Contains everything the VLM needs to understand the current state
 * and decide what action to take.
 *
 * @property screenState Current screen state (identity + tree + optional screenshot)
 * @property previousActions Actions already taken in this command session
 * @param intent The natural language intent that triggered this execution
 * @property maxActions Maximum actions allowed in this session
 * @property isRetry Whether this is a retry after a failed action
 */
data class ExecutionContext(
    val screenState: ScreenState,
    val previousActions: List<ExecutionAction> = emptyList(),
    val intent: String,
    val maxActions: Int = 5,
    val isRetry: Boolean = false
) {
    /**
     * Returns the number of actions already taken.
     */
    val actionsTaken: Int get() = previousActions.size

    /**
     * Returns remaining actions allowed.
     */
    val remainingActions: Int get() = maxActions - actionsTaken

    /**
     * Returns whether more actions are allowed.
     */
    val canTakeMoreActions: Boolean get() = actionsTaken < maxActions

    /**
     * Returns whether we've exceeded the action limit.
     */
    val isActionLimitExceeded: Boolean get() = actionsTaken >= maxActions

    /**
     * Returns the last action taken, if any.
     */
    val lastAction: ExecutionAction? get() = previousActions.lastOrNull()

    /**
     * Creates a new context with an additional action.
     */
    fun withAction(action: ExecutionAction): ExecutionContext =
        copy(previousActions = previousActions + action)

    /**
     * Creates a retry context (same state, cleared action history).
     */
    fun forRetry(): ExecutionContext =
        copy(previousActions = emptyList(), isRetry = true)

    /**
     * Converts to compact string for VLM prompt.
     */
    fun toPromptContext(): String = buildString {
        append("Current State:\n")
        append(screenState.toVLMContext())
        
        if (previousActions.isNotEmpty()) {
            append("\nPrevious Actions (${previousActions.size}):\n")
            previousActions.forEachIndexed { index, action ->
                append("  ${index + 1}. ${action.actionType.name} -> ${action.target?.toDisplayName() ?: "N/A"}\n")
                if (action.success != true) {
                    append("     Result: ${action.errorMessage ?: "Failed"}\n")
                }
            }
        }
        
        append("\nIntent: $intent\n")
        append("Allowed actions: ${remainingActions}\n")
    }

    companion object {
        /**
         * Creates an empty execution context.
         */
        fun empty(intent: String): ExecutionContext = ExecutionContext(
            screenState = ScreenState.empty(),
            intent = intent
        )
    }
}

/**
 * Represents a single action that was executed.
 *
 * @property actionType Type of action performed
 * @property target Target element (if applicable)
 * @property inputText Text input (if action was text input)
 * @property success Whether the action succeeded
 * @property errorMessage Error message if failed
 * @property executionMethod How the action was executed
 * @property executionTimeMs Time taken to execute
 */
data class ExecutionAction(
    val actionType: ActionType,
    val target: SemanticElement? = null,
    val inputText: String? = null,
    val success: Boolean? = null,
    val errorMessage: String? = null,
    val executionMethod: ExecutionMethod? = null,
    val executionTimeMs: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
) {
    /**
     * Returns whether this action can be retried.
     */
    val canRetry: Boolean
        get() = success == false && errorMessage != null &&
                !errorMessage.contains("timeout", ignoreCase = true)
}

/**
 * Types of actions that can be executed.
 */
enum class ActionType {
    TAP,
    LONG_PRESS,
    SWIPE,
    TEXT_INPUT,
    SCROLL_FORWARD,
    SCROLL_BACKWARD,
    BACK,
    HOME,
    SEARCH,
    SELECT_ITEM,
    CHECK,
    UNCHECK,
    CLEAR_TEXT
}

/**
 * Method used to execute an action.
 */
enum class ExecutionMethod {
    ACCESSIBILITY_SERVICE,  // AccessibilityService.performAction()
    SHIZUKU_SHELL,          // Shizuku shell command (input tap, etc.)
    SHIZUKU_BINDER,         // Shizuku Binder IPC (for system services)
    ROOT_BINDER,            // Root Binder IPC (if root available)
    MEDIA_PROJECTION        // MediaProjection (for screenshot only)
}
