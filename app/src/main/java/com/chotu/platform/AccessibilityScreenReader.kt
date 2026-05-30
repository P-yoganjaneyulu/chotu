package com.chotu.platform

import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles screen reading operations including finding elements,
 * screen traversal, and retrieving current screen information.
 * 
 * IMPORTANT: All methods that return AccessibilityNodeInfo require the caller
 * to properly recycle the returned node(s) in a finally block to prevent
 * memory leaks.
 */
@Singleton
class AccessibilityScreenReader @Inject constructor() {
    companion object {
        private const val TAG = "ScreenReader"
    }

    private var accessibilityService: AccessibilityServiceWrapper? = null

    /**
     * Attaches the service wrapper to enable screen reading.
     */
    fun attach(serviceWrapper: AccessibilityServiceWrapper) {
        this.accessibilityService = serviceWrapper
    }

    /**
     * Detaches the service wrapper.
     */
    fun detach() {
        accessibilityService = null
    }

    /**
     * Checks if the service is attached.
     */
    fun isAttached(): Boolean = accessibilityService != null

    /**
     * Gets the current screen's root accessibility node.
     * 
     * **IMPORTANT**: The caller MUST recycle the returned AccessibilityNodeInfo
     * in a try-finally block when no longer needed to prevent memory leaks.
     * 
     * Example:
     * ```kotlin
     * val root = screenReader.getCurrentScreen()
     * try {
     *     // use root
     * } finally {
     *     root?.recycle()
     * }
     * ```
     * 
     * @return A copy of the root node of the current screen, or null if unavailable.
     *         The caller is responsible for recycling this node.
     */
    fun getCurrentScreen(): AccessibilityNodeInfo? {
        val root = accessibilityService?.rootInActiveWindow ?: return null
        return try {
            root.refresh() // Try to refresh for latest state
            root
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh root node: ${e.message}")
            root.recycle()
            null
        }
    }

    /**
     * Finds an element by its view ID.
     * 
     * **IMPORTANT**: The caller MUST recycle the returned AccessibilityNodeInfo
     * in a try-finally block to prevent memory leaks.
     * 
     * Example:
     * ```kotlin
     * val node = screenReader.findElementById("com.android:id/button1")
     * try {
     *     // use node
     * } finally {
     *     node?.recycle()
     * }
     * ```
     * 
     * @param viewId The view ID to search for (e.g., "com.android:id/button1")
     * @return The first matching node, or null if not found.
     *         The caller is responsible for recycling this node.
     */
    fun findElementById(viewId: String): AccessibilityNodeInfo? {
        val root = accessibilityService?.rootInActiveWindow ?: return null
        var foundNode: AccessibilityNodeInfo? = null
        try {
            val nodes = root.findAccessibilityNodeInfosByViewId(viewId)
            foundNode = nodes?.firstOrNull()
            // Root is recycled after extracting the first node
            return foundNode
        } finally {
            root.recycle() // Always recycle the root
        }
    }

    /**
     * Finds elements by their text content.
     * 
     * **IMPORTANT**: The caller MUST recycle the returned AccessibilityNodeInfo
     * in a try-finally block to prevent memory leaks.
     * 
     * @param text The text to search for
     * @return The first matching node, or null if not found.
     *         The caller is responsible for recycling this node.
     */
    fun findElementByText(text: String): AccessibilityNodeInfo? {
        val root = accessibilityService?.rootInActiveWindow ?: return null
        var foundNode: AccessibilityNodeInfo? = null
        try {
            val nodes = root.findAccessibilityNodeInfosByText(text)
            foundNode = nodes?.firstOrNull()
            return foundNode
        } finally {
            root.recycle() // Always recycle the root
        }
    }

    /**
     * Finds all elements matching the given view ID.
     * 
     * **IMPORTANT**: The caller MUST recycle all returned AccessibilityNodeInfo
     * objects in a try-finally block when no longer needed to prevent memory leaks.
     * 
     * @param viewId The view ID to search for
     * @return List of matching nodes, or empty list if none found.
     *         The caller is responsible for recycling all nodes.
     */
    fun findElementsById(viewId: String): List<AccessibilityNodeInfo> {
        val root = accessibilityService?.rootInActiveWindow ?: return emptyList()
        return try {
            root.findAccessibilityNodeInfosByViewId(viewId) ?: emptyList()
        } finally {
            root.recycle()
        }
    }

    /**
     * Finds all elements containing the given text.
     * 
     * **IMPORTANT**: The caller MUST recycle all returned AccessibilityNodeInfo
     * objects in a try-finally block when no longer needed to prevent memory leaks.
     * 
     * @param text The text to search for (partial match)
     * @return List of matching nodes, or empty list if none found.
     *         The caller is responsible for recycling all nodes.
     */
    fun findElementsByText(text: String): List<AccessibilityNodeInfo> {
        val root = accessibilityService?.rootInActiveWindow ?: return emptyList()
        return try {
            root.findAccessibilityNodeInfosByText(text) ?: emptyList()
        } finally {
            root.recycle()
        }
    }

    /**
     * Gets the package name of the current foreground window.
     * Returns a new string copy to avoid holding node reference.
     * 
     * @return The package name, or null if unavailable.
     */
    fun getPackageName(): String? {
        val root = accessibilityService?.rootInActiveWindow ?: return null
        return try {
            root.packageName?.toString()
        } finally {
            root.recycle()
        }
    }

    /**
     * Scrolls forward (down) on the current screen.
     * 
     * @param node Optional node to scroll; uses root window if null.
     *             If null is passed, the root is created and will be recycled.
     *             If a node is passed, it is NOT recycled by this method.
     * @return true if scroll action was performed successfully.
     */
    fun performScrollForward(node: AccessibilityNodeInfo? = null): Boolean {
        if (!isAttached()) {
            Log.w(TAG, "performScrollForward failed: service not attached")
            return false
        }

        var targetNode: AccessibilityNodeInfo? = null
        var weOwnNode = false
        try {
            targetNode = node ?: accessibilityService?.rootInActiveWindow ?: run {
                Log.w(TAG, "performScrollForward failed: no root window")
                return false
            }
            if (node == null) weOwnNode = true
            
            val result = targetNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            if (!result) {
                Log.w(TAG, "performScrollForward failed: action returned false")
            }
            return result
        } catch (e: Exception) {
            Log.w(TAG, "performScrollForward failed: ${e.message}", e)
            return false
        } finally {
            if (weOwnNode) {
                targetNode?.recycle()
            }
        }
    }

    /**
     * Scrolls backward (up) on the current screen.
     * 
     * @param node Optional node to scroll; uses root window if null.
     *             If null is passed, the root is created and will be recycled.
     *             If a node is passed, it is NOT recycled by this method.
     * @return true if scroll action was performed successfully.
     */
    fun performScrollBackward(node: AccessibilityNodeInfo? = null): Boolean {
        if (!isAttached()) {
            Log.w(TAG, "performScrollBackward failed: service not attached")
            return false
        }

        var targetNode: AccessibilityNodeInfo? = null
        var weOwnNode = false
        try {
            targetNode = node ?: accessibilityService?.rootInActiveWindow ?: run {
                Log.w(TAG, "performScrollBackward failed: no root window")
                return false
            }
            if (node == null) weOwnNode = true
            
            val result = targetNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            if (!result) {
                Log.w(TAG, "performScrollBackward failed: action returned false")
            }
            return result
        } catch (e: Exception) {
            Log.w(TAG, "performScrollBackward failed: ${e.message}", e)
            return false
        } finally {
            if (weOwnNode) {
                targetNode?.recycle()
            }
        }
    }

    /**
     * Convenience method for scrolling down.
     */
    fun scrollDown(): Boolean = performScrollForward()

    /**
     * Convenience method for scrolling up.
     */
    fun scrollUp(): Boolean = performScrollBackward()

    /**
     * Finds the focused input node in the current screen.
     * 
     * **IMPORTANT**: The caller MUST recycle the returned AccessibilityNodeInfo
     * in a try-finally block when no longer needed to prevent memory leaks.
     * 
     * @return The focused input node, or null if none found.
     *         The caller is responsible for recycling this node.
     */
    fun findFocusedInput(): AccessibilityNodeInfo? {
        val root = accessibilityService?.rootInActiveWindow ?: return null
        var focusedNode: AccessibilityNodeInfo? = null
        try {
            focusedNode = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            // Note: focusedNode is a child of root, don't recycle it here
            // Return it for caller to manage
            return focusedNode
        } finally {
            root.recycle()
        }
    }

    /**
     * Performs a click action on a node.
     * @param node The node to click.
     * @return true if click action was performed successfully.
     */
    fun performClick(node: AccessibilityNodeInfo): Boolean =
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

    /**
     * Finds a node by content description.
     * 
     * **IMPORTANT**: The caller MUST recycle the returned AccessibilityNodeInfo
     * in a try-finally block when no longer needed to prevent memory leaks.
     * 
     * @param contentDescription The content description to search for.
     * @return The first matching node, or null if not found.
     *         The caller is responsible for recycling this node.
     */
    fun findElementByContentDescription(contentDescription: String): AccessibilityNodeInfo? {
        val root = accessibilityService?.rootInActiveWindow ?: return null
        var foundNode: AccessibilityNodeInfo? = null
        try {
            // Use correct search method - findAccessibilityNodeInfosByText for content description
            val nodes = root.findAccessibilityNodeInfosByText(contentDescription)
            foundNode = nodes?.firstOrNull()
            return foundNode
        } finally {
            root.recycle()
        }
    }
}
