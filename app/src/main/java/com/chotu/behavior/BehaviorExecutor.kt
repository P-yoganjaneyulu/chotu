package com.chotu.behavior

import android.util.Log
import com.chotu.behavior.domain.model.BehaviorContext
import com.chotu.behavior.domain.model.PredictionResult
import com.chotu.behavior.engine.ExecutionTier
import com.chotu.behavior.engine.PredictionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * BehaviorExecutor — Executes predicted behaviors with bulkhead protection.
 * 
 * Acts as the integration layer between the prediction engine and behavior
 * execution, providing:
 * - Bulkhead pattern for concurrency control
 * - Graceful degradation when limits exceeded
 * - Execution method tracking for monitoring
 * - Fallback behavior support
 * 
 * @property predictionEngine The prediction engine for context-aware predictions
 * @property bulkhead The bulkhead for concurrency control
 */
@Singleton
class BehaviorExecutor @Inject constructor(
    private val predictionEngine: PredictionEngine,
    private val bulkhead: SkillBulkhead
) {
    
    companion object {
        private const val TAG = "BehaviorExecutor"
        
        /** Skill IDs for different behavior types */
        const val SKILL_APP_LAUNCH = "skill_app_launch"
        const val SKILL_NOTIFICATION = "skill_notification"
        const val SKILL_VOICE_COMMAND = "skill_voice_command"
        const val SKILL_CONTEXTUAL_CARD = "skill_contextual_card"
        const val SKILL_AUTOMATION = "skill_automation"
        const val SKILL_PREDICTION = "skill_prediction"
    }
    
    /**
     * Result of executing a behavior.
     */
    data class ExecutionResult<T>(
        val success: Boolean,
        val result: T? = null,
        val error: String? = null,
        val executionMethod: SkillBulkhead.ExecutionMethod,
        val skillId: String
    )
    
    /**
     * Execute a skill with bulkhead protection.
     * 
     * @param skillId Identifier for the skill being executed
     * @param input Input data for the skill
     * @param operation The skill operation to execute
     * @return ExecutionResult with status and method
     */
    suspend fun <T> executeSkill(
        skillId: String,
        input: String,
        operation: suspend () -> T
    ): ExecutionResult<T> = withContext(Dispatchers.Default) {
        val context = SkillBulkhead.BehaviorContext(
            skillId = skillId,
            input = input
        )
        
        Log.d(TAG, "Executing skill: skillId=$skillId, input=$input")
        
        val bulkheadResult = bulkhead.execute(context, operation)
        
        ExecutionResult(
            success = bulkheadResult.success,
            result = bulkheadResult.result,
            error = bulkheadResult.error,
            executionMethod = bulkheadResult.executionMethod,
            skillId = skillId
        )
    }
    
    /**
     * Execute a skill with fallback behavior.
     * 
     * If the bulkhead rejects the request, the fallback will be executed.
     * 
     * @param skillId Identifier for the skill
     * @param input Input data for the skill
     * @param operation Primary skill operation
     * @param fallback Fallback operation when bulkhead is full
     * @return ExecutionResult with status
     */
    suspend fun <T> executeSkillWithFallback(
        skillId: String,
        input: String,
        operation: suspend () -> T,
        fallback: suspend () -> T
    ): ExecutionResult<T> = withContext(Dispatchers.Default) {
        val context = SkillBulkhead.BehaviorContext(
            skillId = skillId,
            input = input
        )
        
        Log.d(TAG, "Executing skill with fallback: skillId=$skillId")
        
        val bulkheadResult = bulkhead.executeWithFallback(context, operation, fallback)
        
        ExecutionResult(
            success = bulkheadResult.success,
            result = bulkheadResult.result,
            error = bulkheadResult.error,
            executionMethod = bulkheadResult.executionMethod,
            skillId = skillId
        )
    }
    
    /**
     * Execute an app launch prediction.
     * 
     * @param prediction The prediction to execute
     * @param currentContext Current behavior context
     * @return ExecutionResult
     */
    suspend fun executeAppLaunch(
        prediction: PredictionResult,
        currentContext: BehaviorContext
    ): ExecutionResult<Boolean> {
        return executeSkillWithFallback(
            skillId = SKILL_APP_LAUNCH,
            input = prediction.action.targetAppName ?: "unknown",
            operation = {
                executeAppLaunchAction(prediction)
            },
            fallback = {
                // Fallback: just log and return false
                Log.w(TAG, "App launch fallback triggered for ${prediction.action.targetAppName}")
                false
            }
        )
    }
    
    /**
     * Execute a notification skill.
     * 
     * @param prediction The prediction to execute
     * @return ExecutionResult
     */
    suspend fun executeNotification(
        prediction: PredictionResult
    ): ExecutionResult<Boolean> {
        return executeSkill(
            skillId = SKILL_NOTIFICATION,
            input = prediction.action.targetAppName ?: "unknown",
            operation = {
                executeNotificationAction(prediction)
            }
        )
    }
    
    /**
     * Execute a voice command skill.
     * 
     * @param command The voice command to execute
     * @return ExecutionResult
     */
    suspend fun executeVoiceCommand(
        command: String
    ): ExecutionResult<Boolean> {
        return executeSkill(
            skillId = SKILL_VOICE_COMMAND,
            input = command,
            operation = {
                executeVoiceCommandAction(command)
            }
        )
    }
    
    /**
     * Execute a contextual card display.
     * 
     * @param prediction The prediction to display
     * @return ExecutionResult
     */
    suspend fun executeContextualCard(
        prediction: PredictionResult
    ): ExecutionResult<Boolean> {
        return executeSkill(
            skillId = SKILL_CONTEXTUAL_CARD,
            input = prediction.action.targetAppName ?: "unknown",
            operation = {
                executeContextualCardAction(prediction)
            }
        )
    }
    
    /**
     * Execute a prediction with confidence threshold check.
     * 
     * @param currentContext Current behavior context
     * @param minConfidence Minimum confidence to execute
     * @return ExecutionResult or null if below threshold
     */
    suspend fun executeTopPrediction(
        currentContext: BehaviorContext,
        minConfidence: Float = PredictionEngine.SUGGEST_THRESHOLD
    ): ExecutionResult<Boolean>? {
        val topPrediction = predictionEngine.getHighConfidencePrediction(
            currentContext = currentContext,
            profile = null
        )
        
        return topPrediction?.let { prediction ->
            if (prediction.confidence.bayesian >= minConfidence) {
                executePrediction(prediction)
            } else {
                Log.v(TAG, "Prediction below threshold: ${prediction.confidence.bayesian} < $minConfidence")
                null
            }
        }
    }
    
    /**
     * Execute a prediction based on execution tier.
     * 
     * @param prediction The prediction to execute
     * @return ExecutionResult
     */
    suspend fun executePrediction(
        prediction: PredictionResult
    ): ExecutionResult<Boolean> {
        val tier = predictionEngine.getExecutionTier(prediction.confidence.bayesian)
        
        return when (tier) {
            ExecutionTier.SILENT_EXECUTE -> {
                executeSilentAction(prediction)
            }
            ExecutionTier.AUTO_EXECUTE -> {
                executeAutoAction(prediction)
            }
            else -> {
                // For suggestions, return result but don't auto-execute
                ExecutionResult(
                    success = true,
                    result = false,
                    error = null,
                    executionMethod = SkillBulkhead.ExecutionMethod.DIRECT,
                    skillId = SKILL_PREDICTION
                )
            }
        }
    }
    
    /**
     * Execute silent (high confidence) prediction.
     */
    private suspend fun executeSilentAction(prediction: PredictionResult): ExecutionResult<Boolean> {
        return executeSkillWithFallback(
            skillId = SKILL_PREDICTION,
            input = "silent_${prediction.action.targetAppName}",
            operation = {
                executePredictionAction(prediction)
            },
            fallback = {
                Log.w(TAG, "Silent execution fallback for ${prediction.action.targetAppName}")
                false
            }
        )
    }
    
    /**
     * Execute auto (medium confidence) prediction.
     */
    private suspend fun executeAutoAction(prediction: PredictionResult): ExecutionResult<Boolean> {
        return executeSkillWithFallback(
            skillId = SKILL_PREDICTION,
            input = "auto_${prediction.action.targetAppName}",
            operation = {
                executePredictionAction(prediction)
            },
            fallback = {
                Log.w(TAG, "Auto execution fallback for ${prediction.action.targetAppName}")
                false
            }
        )
    }
    
    // Action execution methods - integration stubs for actual system services.
    // These methods serve as the integration point between the behavior engine
    // and system services. When actual services are available, replace the
    // placeholder logic with real service calls.
    
    private suspend fun executeAppLaunchAction(prediction: PredictionResult): Boolean {
        Log.d(TAG, "App launch action: ${prediction.action.targetAppName}")
        // Integration point: AppLauncherService.launchApp(prediction.action.targetAppName)
        return true
    }
    
    private suspend fun executeNotificationAction(prediction: PredictionResult): Boolean {
        Log.d(TAG, "Notification action: ${prediction.action.targetAppName}")
        // Integration point: NotificationService.show(prediction)
        return true
    }
    
    private suspend fun executeVoiceCommandAction(command: String): Boolean {
        Log.d(TAG, "Voice command action: $command")
        // Integration point: VoiceCommandService.execute(command)
        return true
    }
    
    private suspend fun executeContextualCardAction(prediction: PredictionResult): Boolean {
        Log.d(TAG, "Contextual card action: ${prediction.action.targetAppName}")
        // Integration point: ContextualCardService.display(prediction)
        return true
    }
    
    private suspend fun executePredictionAction(prediction: PredictionResult): Boolean {
        Log.d(TAG, "Prediction action: ${prediction.action}")
        return true
    }
    
    /**
     * Get current bulkhead status for monitoring.
     */
    fun getBulkheadStatus(): SkillBulkhead.BulkheadStatus {
        return bulkhead.getStatus()
    }
    
    /**
     * Check if executor has capacity for more work.
     */
    fun hasCapacity(): Boolean = bulkhead.hasCapacity()
    
    /**
     * Clear queued executions.
     */
    fun clearQueue() = bulkhead.clearQueue()
}
