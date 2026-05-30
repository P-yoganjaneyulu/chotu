package com.chotu.safety

import com.chotu.core.Constants
import com.chotu.core.memory.WorkingMemory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

enum class IntentSafety { APPROVED, EXCEEDED, UNAUTHORIZED }

@Singleton
class IntentGuard @Inject constructor(
    private val workingMemory: WorkingMemory
) {
    private val checkMutex = Mutex()
    
    suspend fun check(): IntentSafety {
        // Use mutex to ensure atomic validation - prevents race between
        // getCurrentStepIndex() and getCurrentTask() calls
        return checkMutex.withLock {
            val stepIndex = workingMemory.getCurrentStepIndex()
            val currentTask = workingMemory.getCurrentTask()
            
            when {
                stepIndex >= Constants.MAX_TASK_STEPS -> IntentSafety.EXCEEDED
                currentTask == null -> IntentSafety.UNAUTHORIZED
                else -> IntentSafety.APPROVED
            }
        }
    }
}
