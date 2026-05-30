package com.chotu.core.state

import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.core.eventbus.SystemMode
import com.chotu.core.response.ChotuResponse
import com.chotu.tools.IntentEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.Volatile

private const val TAG = "StateCore"

@Singleton
class StateCore @Inject constructor(
    private val eventBus: EventBus,
    private val eventProcessor: EventProcessor,
    private val intentEngine: IntentEngine
) {
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _response = MutableStateFlow<ChotuResponse?>(null)
    val response: StateFlow<ChotuResponse?> = _response.asStateFlow()

    private val scope = CoroutineScope(
        Dispatchers.Default.limitedParallelism(1)
    )

    @Volatile private var isStarted = false
    @Volatile private var isStopping = false
    private var collectorJob: Job? = null

    @Suppress("EXPERIMENTAL_FEATURE_WARNING")
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        // Prevent multiple collectors from being launched
        if (isStarted || isStopping) return
        isStarted = true
        
        collectorJob = scope.launch {
            try {
                eventBus.events.collect { event ->
                    val currentState = _state.value
                    val newState = eventProcessor.process(currentState, event)
                    _state.value = newState

                    handleEvent(event)
                }
            } catch (e: Exception) {
                // Only log if we're not intentionally stopping
                if (!isStopping) {
                    android.util.Log.e(TAG, "Event collection error: ${e.message}", e)
                }
            }
        }
    }

    private suspend fun handleEvent(event: ChotuEvent) {
        when (event) {
            is ChotuEvent.CommandSpoken -> {
                _state.value = _state.value.copy(mode = SystemMode.PLANNING)
                val result = intentEngine.processIntent(event.text)
                _response.value = result
                _state.value = _state.value.copy(
                    mode = if (result is ChotuResponse.Error) SystemMode.ERROR else SystemMode.SUCCESS
                )
            }
            is ChotuEvent.AssistantInvoked -> {
                _state.value = _state.value.copy(mode = SystemMode.LISTENING)
            }
            is ChotuEvent.TaskStarted -> {
                _state.value = _state.value.copy(
                    mode = SystemMode.EXECUTING,
                    currentTask = Task(taskId = event.taskId, goal = event.goal)
                )
            }
            is ChotuEvent.TaskCompleted -> {
                _state.value = _state.value.copy(
                    mode = SystemMode.SUCCESS,
                    currentTask = null
                )
            }
            is ChotuEvent.TaskFailed -> {
                _state.value = _state.value.copy(
                    mode = SystemMode.ERROR,
                    currentTask = null
                )
            }
            is ChotuEvent.UserConfirmationReceived -> {
                intentEngine.confirm(event.confirmed)
            }
            else -> {}
        }
    }

    /**
     * Stops the StateCore and cleans up all resources.
     * This method is thread-safe and can be called from any thread.
     * 
     * Uses a flag to prevent race conditions between start() and stop().
     */
    suspend fun stop() {
        // Prevent double-stop or stop while starting
        if (isStopping) return
        isStopping = true
        
        try {
            // Cancel the collector job first to stop receiving events
            collectorJob?.cancel()
            collectorJob = null
            
            // Stop intent engine first
            intentEngine.stop()

            // Destroy with NonCancellable to ensure it completes
            withContext(NonCancellable) {
                intentEngine.destroy()
            }
        } catch (e: Exception) {
            // Log error but continue cleanup
            android.util.Log.e(TAG, "Error during stop: ${e.message}")
        } finally {
            // Cancel the scope last - this cancels all remaining coroutines
            scope.cancel()
            isStarted = false
        }
    }
}
