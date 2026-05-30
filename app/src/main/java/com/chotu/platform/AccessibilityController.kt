package com.chotu.platform

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin coordinator for accessibility operations. Delegates to specialized components.
 * 
 * Architecture: Proper structured concurrency with bounded parallelism.
 * - Uses Dispatchers.Main.limitedParallelism(2) for UI operations
 * - Proper cancellation support with ensureActive() checks
 * - No GlobalScope or inline scope creation
 */
@Singleton
class AccessibilityController @Inject constructor() : AccessibilityServiceWrapper {

    private val screenReader: AccessibilityScreenReader = AccessibilityScreenReader()
    private val gestureController: AccessibilityGestureController = AccessibilityGestureController()
    private val sensitiveFieldDetector: AccessibilitySensitiveFieldDetector = AccessibilitySensitiveFieldDetector()

    // Proper scope with limited parallelism - bounds concurrent UI operations
    private val uiScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.limitedParallelism(2)
    )

    private var service: AccessibilityService? = null
    private val targetPackages: MutableSet<String> = mutableSetOf()

    init {
        screenReader.attach(this)
        gestureController.attach(this)
    }

    fun attach(svc: AccessibilityService) { service = svc }
    fun detach() { service = null }
    fun isAttached(): Boolean = service != null

    // AccessibilityServiceWrapper
    override val display: android.view.Display? get() = service?.display
    override val rootInActiveWindow: AccessibilityNodeInfo? get() = service?.rootInActiveWindow
    override fun dispatchGesture(gesture: android.accessibilityservice.GestureDescription): Boolean =
        service?.dispatchGesture(gesture, null, null) ?: false

    // Package filtering
    fun setTargetPackages(packages: Set<String>) = targetPackages.run { clear(); addAll(packages) }
    fun addTargetPackage(name: String) = targetPackages.add(name)
    fun removeTargetPackage(name: String) = targetPackages.remove(name)
    fun isEventFromTargetPackage(event: AccessibilityEvent): Boolean =
        targetPackages.isEmpty() || targetPackages.contains(event.packageName?.toString())
    fun isCurrentPackageTargeted(): Boolean {
        val pkg = screenReader.getPackageName() ?: return false
        return targetPackages.isEmpty() || targetPackages.contains(pkg)
    }

    // Screen reading
    fun getCurrentScreen() = screenReader.getCurrentScreen()
    fun findElementById(id: String) = screenReader.findElementById(id)
    fun findElementByText(text: String) = screenReader.findElementByText(text)
    fun getPackageName() = screenReader.getPackageName()
    fun performScrollForward(node: AccessibilityNodeInfo? = null) = screenReader.performScrollForward(node)
    fun performScrollBackward(node: AccessibilityNodeInfo? = null) = screenReader.performScrollBackward(node)
    fun scrollDown() = screenReader.scrollDown()
    fun scrollUp() = screenReader.scrollUp()
    fun performTap(node: AccessibilityNodeInfo) = screenReader.performClick(node)

    // Gestures
    fun performClick(x: Float, y: Float, cb: ((Boolean) -> Unit)? = null) = gestureController.performClick(x, y, cb)
    fun performLongClick(x: Float, y: Float, cb: ((Boolean) -> Unit)? = null) = gestureController.performLongClick(x, y, cb)
    fun performSwipe(x1: Float, y1: Float, x2: Float, y2: Float, dur: Int, cb: ((Boolean) -> Unit)? = null) =
        gestureController.performSwipe(x1, y1, x2, y2, dur, cb)
    fun getDisplaySize(): Pair<Int, Int>? {
        val d = service?.display ?: return null
        val p = android.graphics.Point(); d.getRealSize(p); return Pair(p.x, p.y)
    }

    // Text input with sensitive field protection
    fun performType(node: AccessibilityNodeInfo, text: String): Boolean {
        val v = sensitiveFieldDetector.validateInput(node, text)
        if (!v.isAllowed) return false
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        })
    }

    fun inputText(text: String): Boolean {
        val root = service?.rootInActiveWindow ?: return false
        var focused: AccessibilityNodeInfo? = null
        try {
            focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) {
                val v = sensitiveFieldDetector.validateInput(focused, text)
                if (!v.isAllowed) return false
                return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                })
            }
        } finally { focused?.recycle(); root.recycle() }
        return false
    }

    fun pressEnter(): Boolean {
        val root = service?.rootInActiveWindow ?: return false
        var focused: AccessibilityNodeInfo? = null
        try {
            focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            focused?.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            return focused?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        } finally { focused?.recycle(); root.recycle() }
    }

    // Sensitive field detection
    fun isEditableField(node: AccessibilityNodeInfo) = sensitiveFieldDetector.isEditableField(node)
    fun isPasswordField(node: AccessibilityNodeInfo) = sensitiveFieldDetector.isPasswordField(node)
    fun isSensitiveField(node: AccessibilityNodeInfo) = sensitiveFieldDetector.isSensitiveField(node)
    fun detectSensitiveFields(): List<SensitiveFieldInfo> {
        val root = screenReader.getCurrentScreen() ?: return emptyList()
        return try { sensitiveFieldDetector.detectSensitiveFields(root) } finally { root.recycle() }
    }

    // Global actions
    fun goBack() = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
    fun goHome() = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false
    fun openRecents() = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) ?: false

    /**
     * Release any held AccessibilityNodeInfo objects.
     * Call this in finally blocks after gesture operations to ensure proper cleanup.
     * 
     * Note: The controller doesn't hold any nodes directly - they are acquired and recycled
     * by callers. This method exists as a placeholder for any future held references.
     */
    fun releaseHeldNodes() {
        // No held nodes to release - all nodes are properly recycled by callers
        // This method exists for API consistency and future extensibility
    }

    // Async - uses proper scoped launch with bounded parallelism
    fun performClickAsync(x: Float, y: Float, cb: ((Boolean) -> Unit)? = null) {
        uiScope.launch {
            // Check for cancellation before starting work
            coroutineContext.ensureActive()
            val r = gestureController.performClick(x, y, cb)
            cb?.invoke(r)
        }
    }

    fun performSwipeAsync(x1: Float, y1: Float, x2: Float, y2: Float, dur: Int, cb: ((Boolean) -> Unit)? = null) {
        uiScope.launch {
            // Check for cancellation before starting work
            coroutineContext.ensureActive()
            val r = gestureController.performSwipe(x1, y1, x2, y2, dur, cb)
            cb?.invoke(r)
        }
    }
}

interface AccessibilityServiceWrapper {
    val display: android.view.Display?
    val rootInActiveWindow: AccessibilityNodeInfo?
    fun dispatchGesture(gesture: android.accessibilityservice.GestureDescription): Boolean
}
