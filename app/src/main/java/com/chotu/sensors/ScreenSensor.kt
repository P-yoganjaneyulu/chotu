package com.chotu.sensors

import android.view.accessibility.AccessibilityEvent
import com.chotu.core.eventbus.ChotuEvent
import com.chotu.core.eventbus.EventBus
import com.chotu.core.eventbus.SensitiveUIType
import com.chotu.platform.AccessibilityController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScreenSensor @Inject constructor(
    private val eventBus: EventBus,
    private val accessibilityController: AccessibilityController
) {
    private val parentJob = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Main + parentJob)

    // Buffer events and emit only the latest after debounce period
    private val screenEventBuffer = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 64)
    private val sensitiveUIEventBuffer = MutableSharedFlow<SensitiveUIType>(extraBufferCapacity = 64)

    init {
        // Debounce screen change events - emit only latest after 300ms
        scope.launch {
            screenEventBuffer.debounce(300).collect { (packageName, className) ->
                eventBus.emit(ChotuEvent.ScreenChanged(packageName, className))
            }
        }
        // Debounce sensitive UI detection events - emit only latest after 500ms
        scope.launch {
            sensitiveUIEventBuffer.debounce(500).collect { uiType ->
                eventBus.emit(ChotuEvent.SensitiveUIDetected(uiType))
            }
        }
    }

    /**
     * Sanitizes shell output before parsing to prevent injection attacks.
     * Removes or escapes dangerous characters that could be interpreted as commands.
     */
    private fun sanitizeShellOutput(output: String): String {
        return output
            .replace(Regex("[;|`$]"), "")  // Remove command chaining characters
            .replace(Regex("\\\\."), ".")  // Escape dots
            .take(4096)  // Limit output length to prevent DoS
    }

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val packageName = event.packageName?.toString() ?: return
                val className = event.className?.toString() ?: ""
                // Buffer screen events instead of launching directly
                screenEventBuffer.tryEmit(Pair(packageName, className))
            }
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                val node = event.source
                if (node != null) {
                    try {
                        if (node.isPassword) {
                            // Buffer sensitive UI events instead of launching directly
                            sensitiveUIEventBuffer.tryEmit(SensitiveUIType.PIN)
                        }
                    } finally {
                        // Fix: Recycle the AccessibilityNodeInfo to prevent memory leaks
                        node.recycle()
                    }
                }
            }
        }
    }

    /**
     * Stops the sensor and cleans up resources.
     * Should be called when the sensor is no longer needed.
     */
    fun stop() {
        parentJob.cancel()
    }
}
