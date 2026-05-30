package com.chotu.platform.execution

import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.platform.AccessibilityServiceWrapper
import java.security.MessageDigest

/**
 * Builds semantic tree from AccessibilityService.
 * Extracts UI elements with their properties for VLM input.
 *
 * This is Layer 2 of the execution pipeline.
 *
 * @param accessibilityService The accessibility service wrapper
 */
class SemanticTreeBuilder(
    private val accessibilityService: AccessibilityServiceWrapper
) {
    
    companion object {
        private const val TAG = "SemanticTreeBuilder"
        
        // Maximum depth to traverse (prevents infinite loops)
        private const val MAX_DEPTH = 50
        
        // Maximum elements to include (prevents memory issues)
        private const val MAX_ELEMENTS = 500
        
        // Classes that indicate WebView or custom rendering
        private val WEBVIEW_INDICATOR_CLASSES = setOf(
            "android.webkit.WebView",
            "org.chromium.webchild.WebView",
            "com.facebook.litho.LithoView",
            "com.facebook.react.views.view.ReactViewGroup",
            "kotlinx.coroutines.slidingPane.SlidingPaneLayout"
        )
        
        // Classes that are typically containers and don't need individual reporting
        private val CONTAINER_CLASSES = setOf(
            "android.widget.FrameLayout",
            "android.widget.LinearLayout",
            "android.widget.RelativeLayout",
            "android.widget.GridLayout",
            "android.widget.TableLayout",
            "androidx.constraintlayout.widget.ConstraintLayout",
            "androidx.recyclerview.widget.RecyclerView",
            "android.widget.AbsListView",
            "android.widget.ScrollView",
            "android.widget.HorizontalScrollView",
            "android.widget.ViewGroup"
        )
    }
    
    /**
     * Builds the semantic tree from the current screen.
     *
     * @param packageName Current package name (for tree metadata)
     * @param activityName Current activity name (if known)
     * @return SemanticTree or null if root is unavailable
     */
    fun build(packageName: String, activityName: String?): SemanticTree? {
        val root = accessibilityService.rootInActiveWindow ?: run {
            Log.w(TAG, "No root window available")
            return null
        }
        
        var screenWidth = 0
        var screenHeight = 0
        
        try {
            // Get display metrics from root
            accessibilityService.display?.let { display ->
                val size = android.graphics.Point()
                display.getRealSize(size)
                screenWidth = size.x
                screenHeight = size.y
            }
            
            // Extract all elements
            val elements = mutableListOf<SemanticElement>()
            var webViewDetected = false
            
            extractElementsRecursive(root, elements, 0, webViewDetected = { detected ->
                if (detected) webViewDetected = true
            })
            
            // Trim to max elements
            val trimmedElements = if (elements.size > MAX_ELEMENTS) {
                Log.w(TAG, "Element count ${elements.size} exceeds limit, trimming")
                elements.take(MAX_ELEMENTS)
            } else {
                elements
            }
            
            // Build hash for deduplication
            val hash = computeTreeHash(trimmedElements)
            
            return SemanticTree(
                packageName = packageName,
                activityName = activityName,
                elements = trimmedElements,
                timestamp = System.currentTimeMillis(),
                screenWidth = screenWidth,
                screenHeight = screenHeight
            )
            
        } finally {
            root.recycle()
        }
    }
    
    /**
     * Recursively extracts elements from the accessibility tree.
     */
    private fun extractElementsRecursive(
        node: AccessibilityNodeInfo,
        elements: MutableList<SemanticElement>,
        depth: Int,
        webViewDetected: (Boolean) -> Unit
    ) {
        if (depth > MAX_DEPTH) return
        if (elements.size >= MAX_ELEMENTS) return
        
        // Check for WebView
        val className = node.className?.toString() ?: ""
        if (WEBVIEW_INDICATOR_CLASSES.any { className.contains(it, ignoreCase = true) }) {
            webViewDetected(true)
        }
        
        // Skip pure containers - they don't have meaningful content
        val isContainer = CONTAINER_CLASSES.any { className == it }
        val hasText = !node.text.isNullOrEmpty()
        val hasContentDescription = !node.contentDescription.isNullOrEmpty()
        val hasResourceId = !node.viewIdResourceName.isNullOrEmpty()
        val isInteractive = node.isClickable || node.isFocusable || node.isLongClickable
        
        // Include if: not a container OR has meaningful content OR is interactive
        val shouldInclude = !isContainer || hasText || hasContentDescription || hasResourceId || isInteractive
        
        if (shouldInclude) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            
            val element = SemanticElement(
                resourceId = node.viewIdResourceName ?: "",
                className = className,
                text = node.text?.toString()?.takeIf { it.isNotBlank() },
                contentDescription = node.contentDescription?.toString()?.takeIf { it.isNotBlank() },
                boundsInScreen = bounds,
                isClickable = node.isClickable,
                isScrollable = node.isScrollable,
                isEditable = node.isEditable,
                isCheckable = node.isCheckable,
                isChecked = node.isChecked,
                depth = depth,
                hash = computeElementHash(node, bounds)
            )
            
            elements.add(element)
        }
        
        // Recurse into children
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                extractElementsRecursive(child, elements, depth + 1, webViewDetected)
            } finally {
                child.recycle()
            }
        }
    }
    
    /**
     * Computes a hash for deduplication across captures.
     */
    private fun computeElementHash(node: AccessibilityNodeInfo, bounds: Rect): String {
        val input = buildString {
            append(node.viewIdResourceName ?: "")
            append(node.text ?: "")
            append(node.contentDescription ?: "")
            append(bounds.left)
            append(bounds.top)
            append(bounds.right)
            append(bounds.bottom)
        }
        
        return try {
            val md = MessageDigest.getInstance("MD5")
            val digest = md.digest(input.toByteArray())
            digest.joinToString("") { "%02x".format(it) }.take(8)
        } catch (e: Exception) {
            input.hashCode().toString(16)
        }
    }
    
    /**
     * Computes a hash for the entire tree.
     */
    private fun computeTreeHash(elements: List<SemanticElement>): String {
        if (elements.isEmpty()) return ""
        
        val input = elements.joinToString("|") { "${it.resourceId}:${it.text}:${it.hash}" }
        
        return try {
            val md = MessageDigest.getInstance("MD5")
            val digest = md.digest(input.toByteArray())
            digest.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            input.hashCode().toString(16)
        }
    }
    
    /**
     * Checks if the current screen contains WebView or custom rendering.
     */
    fun detectWebViewContent(): Boolean {
        val root = accessibilityService.rootInActiveWindow ?: return false
        
        try {
            return hasWebViewRecursive(root)
        } finally {
            root.recycle()
        }
    }
    
    private fun hasWebViewRecursive(node: AccessibilityNodeInfo): Boolean {
        val className = node.className?.toString() ?: ""
        
        if (WEBVIEW_INDICATOR_CLASSES.any { className.contains(it, ignoreCase = true) }) {
            return true
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                if (hasWebViewRecursive(child)) {
                    return true
                }
            } finally {
                child.recycle()
            }
        }
        
        return false
    }
    
    /**
     * Gets statistics about the current accessibility tree.
     */
    fun getTreeStats(): TreeStats? {
        val root = accessibilityService.rootInActiveWindow ?: return null
        
        try {
            var totalNodes = 0
            var clickableNodes = 0
            var editableNodes = 0
            var webViewNodes = 0
            
            countNodesRecursive(root, { node, _: Int ->
                totalNodes++
                if (node.isClickable) clickableNodes++
                if (node.isEditable) editableNodes++
                
                val className = node.className?.toString() ?: ""
                if (WEBVIEW_INDICATOR_CLASSES.any { className.contains(it, ignoreCase = true) }) {
                    webViewNodes++
                }
            })
            
            return TreeStats(
                totalNodes = totalNodes,
                clickableNodes = clickableNodes,
                editableNodes = editableNodes,
                webViewNodes = webViewNodes
            )
        } finally {
            root.recycle()
        }
    }
    
    private fun countNodesRecursive(
        node: AccessibilityNodeInfo,
        visitor: (AccessibilityNodeInfo, Int) -> Unit,
        depth: Int = 0
    ) {
        if (depth > MAX_DEPTH) return
        
        visitor(node, depth)
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                countNodesRecursive(child, visitor, depth + 1)
            } finally {
                child.recycle()
            }
        }
    }
}

/**
 * Statistics about the accessibility tree.
 */
data class TreeStats(
    val totalNodes: Int,
    val clickableNodes: Int,
    val editableNodes: Int,
    val webViewNodes: Int
) {
    val hasWebView: Boolean get() = webViewNodes > 0
    val hasInteractiveElements: Boolean get() = clickableNodes > 0 || editableNodes > 0
}
