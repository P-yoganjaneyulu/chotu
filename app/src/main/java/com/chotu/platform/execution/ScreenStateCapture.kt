package com.chotu.platform.execution

import android.content.Context
import android.util.Log
import com.chotu.platform.AccessibilityServiceWrapper
import com.chotu.platform.execution.shizuku.ActivityIdentityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Main orchestrator for screen state capture.
 * 
 * Implements the complete capture pipeline:
 * 
 * Step 1: Get Activity Identity via Shizuku Binder IPC (Layer 1)
 * Step 2: Get Semantic Tree via AccessibilityService (Layer 2)
 * Step 3: Decide if Screenshot needed (Layer 3 - VLM Input)
 * 
 * Returns a complete ScreenState for VLM processing.
 *
 * @param context Application context
 * @param accessibilityService Accessibility service wrapper
 */
class ScreenStateCapture(
    private val context: Context,
    private val accessibilityService: AccessibilityServiceWrapper
) {
    
    companion object {
        private const val TAG = "ScreenStateCapture"
        
        // Thresholds for screenshot decision
        private const val MIN_ELEMENTS_FOR_NO_SCREENSHOT = 3
        private const val CACHE_DURATION_MS = 1000L // 1 second cache for screen state
        
        // Maximum retries for capture
        private const val MAX_RETRIES = 2
    }
    
    private val activityIdentityService = ActivityIdentityService()
    private val semanticTreeBuilder = SemanticTreeBuilder(accessibilityService)
    private val screenshotService = ScreenshotService(context)
    
    // Cache for rapid successive calls
    private var cachedState: ScreenState? = null
    private var cacheTimestamp: Long = 0
    
    /**
     * Captures the complete screen state.
     * 
     * This is the main entry point for VLM input generation.
     *
     * @param forceRefresh Force fresh capture (bypass cache)
     * @param requireScreenshot Force screenshot inclusion
     * @return Complete screen state ready for VLM processing
     */
    suspend fun capture(forceRefresh: Boolean = false, requireScreenshot: Boolean = false): ScreenState {
        // Check cache
        if (!forceRefresh && !requireScreenshot) {
            val cached = getCachedState()
            if (cached != null && !isCacheStale()) {
                return cached
            }
        }
        
        return withContext(Dispatchers.IO) {
            var lastError: Exception? = null
            
            repeat(MAX_RETRIES) { attempt ->
                try {
                    val state = captureInternal(requireScreenshot)
                    state?.let {
                        cacheState(it)
                        return@withContext it
                    }
                } catch (e: Exception) {
                    lastError = e
                    Log.w(TAG, "Capture attempt ${attempt + 1} failed: ${e.message}")
                }
            }
            
            Log.e(TAG, "All capture attempts failed", lastError)
            
            // Return minimal state on complete failure
            ScreenState.empty()
        }
    }
    
    /**
     * Internal capture logic with all steps.
     */
    private suspend fun captureInternal(requireScreenshot: Boolean): ScreenState? {
        // Step 1: Get Activity Identity (Shizuku Binder IPC)
        val identity = activityIdentityService.getCurrentActivity(forceRefresh = true)
        
        if (identity == null) {
            Log.w(TAG, "Failed to get activity identity")
        }
        
        // Step 2: Get Semantic Tree (AccessibilityService)
        val tree = semanticTreeBuilder.build(
            packageName = identity?.packageName ?: "",
            activityName = identity?.activityClass
        )
        
        if (tree == null) {
            Log.w(TAG, "Failed to get semantic tree")
        }
        
        // Step 3: Decide if screenshot needed
        val screenshot = decideScreenshot(tree, requireScreenshot)
        
        val activityIdentity = identity ?: ActivityIdentity.unknown()
        val semanticTree = tree ?: SemanticTree.empty()
        
        return ScreenState(
            identity = activityIdentity,
            semanticTree = semanticTree,
            screenshot = screenshot?.first,
            screenshotReason = screenshot?.second,
            captureTimestamp = System.currentTimeMillis()
        )
    }
    
    /**
     * Decides whether a screenshot is needed based on tree analysis.
     */
    private suspend fun decideScreenshot(
        tree: SemanticTree?,
        explicitRequest: Boolean
    ): Pair<ScreenshotData, ScreenshotReason>? {
        // If explicitly requested, take it
        if (explicitRequest) {
            val screenshot = screenshotService.captureScreenshot(ScreenshotReason.VLM_REQUESTED)
            return screenshot?.let { Pair(it, ScreenshotReason.VLM_REQUESTED) }
        }
        
        // If tree is null, try screenshot
        if (tree == null) {
            val screenshot = screenshotService.captureScreenshot(ScreenshotReason.FALLBACK)
            return screenshot?.let { Pair(it, ScreenshotReason.FALLBACK) }
        }
        
        // Check for sparse tree
        if (tree.elementCount < MIN_ELEMENTS_FOR_NO_SCREENSHOT) {
            val screenshot = screenshotService.captureScreenshot(ScreenshotReason.SPARSE_TREE)
            return screenshot?.let { Pair(it, ScreenshotReason.SPARSE_TREE) }
        }
        
        // Check for WebView content
        if (semanticTreeBuilder.detectWebViewContent()) {
            val screenshot = screenshotService.captureScreenshot(ScreenshotReason.WEBVIEW_DETECTED)
            return screenshot?.let { Pair(it, ScreenshotReason.WEBVIEW_DETECTED) }
        }
        
        // Check for game content (heuristic: many identical-sized buttons)
        if (hasGameContentPattern(tree)) {
            val screenshot = screenshotService.captureScreenshot(ScreenshotReason.GAME_CONTENT)
            return screenshot?.let { Pair(it, ScreenshotReason.GAME_CONTENT) }
        }
        
        // No screenshot needed
        return null
    }
    
    /**
     * Heuristic check for game content patterns.
     * Games often have many similar-sized clickable elements arranged in grids.
     */
    private fun hasGameContentPattern(tree: SemanticTree): Boolean {
        val clickableElements = tree.findClickable()
        
        if (clickableElements.size < 10) return false
        
        // Group by size (heuristic for game buttons)
        val sizeGroups = clickableElements.groupBy { 
            "${it.width}x${it.height}" 
        }
        
        // If any size group has many identical elements, likely a game
        return sizeGroups.any { (_, group) -> group.size >= 6 }
    }
    
    /**
     * Captures only the activity identity (fast path).
     */
    suspend fun captureIdentity(): ActivityIdentity? {
        return activityIdentityService.getCurrentActivity()
    }
    
    /**
     * Captures only the semantic tree (medium path).
     */
    suspend fun captureSemanticTree(): SemanticTree? {
        val identity = activityIdentityService.getCurrentActivity()
        return semanticTreeBuilder.build(
            packageName = identity?.packageName ?: "",
            activityName = identity?.activityClass
        )
    }
    
    /**
     * Captures only a screenshot.
     */
    suspend fun captureScreenshotOnly(reason: ScreenshotReason): ScreenshotData? {
        return screenshotService.captureScreenshot(reason)
    }
    
    /**
     * Gets statistics about the current screen.
     */
    fun getScreenStats(): ScreenStats? {
        val treeStats = semanticTreeBuilder.getTreeStats() ?: return null
        
        return ScreenStats(
            elementCount = treeStats.totalNodes,
            clickableCount = treeStats.clickableNodes,
            editableCount = treeStats.editableNodes,
            hasWebView = treeStats.hasWebView,
            hasScreenshot = cachedState?.hasScreenshot == true,
            cachedAt = if (cachedState != null) cacheTimestamp else 0
        )
    }
    
    /**
     * Invalidates all caches.
     */
    fun invalidateCache() {
        cachedState = null
        cacheTimestamp = 0
        activityIdentityService.invalidateCache()
    }
    
    private fun getCachedState(): ScreenState? = cachedState
    
    private fun isCacheStale(): Boolean {
        return System.currentTimeMillis() - cacheTimestamp > CACHE_DURATION_MS
    }
    
    private fun cacheState(state: ScreenState) {
        cachedState = state
        cacheTimestamp = System.currentTimeMillis()
    }
    
    /**
     * Checks if all prerequisites are available.
     */
    fun checkPrerequisites(): List<PrerequisiteStatus> {
        return listOf(
            PrerequisiteStatus(
                name = "AccessibilityService",
                available = accessibilityService.rootInActiveWindow != null,
                description = "Required for UI tree extraction"
            ),
            PrerequisiteStatus(
                name = "Shizuku",
                available = com.chotu.platform.execution.shizuku.ShizukuSystemService.hasPermission(),
                description = "Required for activity identity and shell commands"
            )
        )
    }
}

/**
 * Screen capture statistics.
 */
data class ScreenStats(
    val elementCount: Int,
    val clickableCount: Int,
    val editableCount: Int,
    val hasWebView: Boolean,
    val hasScreenshot: Boolean,
    val cachedAt: Long
)

/**
 * Status of a prerequisite for screen capture.
 */
data class PrerequisiteStatus(
    val name: String,
    val available: Boolean,
    val description: String
)
