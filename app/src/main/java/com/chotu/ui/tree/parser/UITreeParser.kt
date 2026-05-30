package com.chotu.ui.tree.parser

import com.chotu.platform.AccessibilityController
import com.chotu.ui.tree.cache.CacheInfo
import com.chotu.ui.tree.cache.UITreeCache
import com.chotu.ui.tree.mapping.ElementClassifier
import com.chotu.ui.tree.mapping.ElementIdGenerator
import com.chotu.ui.tree.mapping.VisualPositionMapper
import com.chotu.ui.tree.model.ElementType
import com.chotu.ui.tree.model.NormalizedBounds
import com.chotu.ui.tree.model.ParsedScreen
import com.chotu.ui.tree.model.ParsedUIElement
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Main entry point for parsing UI trees from the accessibility hierarchy.
 * Converts raw AccessibilityNodeInfo trees into structured ParsedScreen objects.
 *
 * Features:
 * - BFS traversal for consistent ordering
 * - Automatic element classification
 * - Stable ID generation based on element attributes
 * - Caching to avoid redundant parsing
 * - Element lookup by ID, text, or content description
 */
@Singleton
class UITreeParser @Inject constructor(
    private val accessibilityController: AccessibilityController
) {
    private val cache = UITreeCache()
    private val positionMapper: VisualPositionMapper
    private val screenWidth: Int
    private val screenHeight: Int

    init {
        // Get display size for coordinate mapping
        val size = accessibilityController.getDisplaySize() ?: DEFAULT_DISPLAY_SIZE
        screenWidth = size.first
        screenHeight = size.second
        positionMapper = VisualPositionMapper(screenWidth, screenHeight)
    }

    /**
     * Parses the current screen into a structured ParsedScreen.
     * Results are cached to avoid redundant parsing.
     *
     * @return ParsedScreen if successful, null if no active window
     */
    suspend fun parseCurrentScreen(): ParsedScreen? = withContext(Dispatchers.IO) {
        val packageName = accessibilityController.getPackageName() ?: return@withContext null
        
        // Check cache first
        cache.get(packageName)?.let { return@withContext it }
        
        // Get root node
        val root = accessibilityController.getCurrentScreen()
            ?: return@withContext null
        
        try {
            val screen = parseRootNode(root, packageName)
            
            // Cache the result
            cache.put(packageName, screen)
            
            screen
        } finally {
            root.recycle()
        }
    }

    /**
     * Parses the current screen along with a screenshot.
     * Useful for VLM integration where both tree and image are needed.
     *
     * @return Pair of ParsedScreen and screenshot bytes, or null
     */
    suspend fun parseWithScreenshot(): Pair<ParsedScreen, ByteArray?>? = withContext(Dispatchers.IO) {
        val screen = parseCurrentScreen() ?: return@withContext null
        
        // Screenshot capture would be done via accessibility service
        // For now, return without screenshot - integration point for future
        val screenshotHash = generateScreenHash(screen.elements)
        
        val screenWithHash = screen.copy(screenshotHash = screenshotHash)
        Pair(screenWithHash, null)
    }

    /**
     * Finds an element by its unique ID.
     *
     * @param screen The parsed screen to search
     * @param id The element ID (SHA-256 hash)
     * @return The matching element or null
     */
    fun findElementById(screen: ParsedScreen, id: String): ParsedUIElement? =
        screen.findById(id)

    /**
     * Finds an element by text content.
     *
     * @param screen The parsed screen to search
     * @param text The text to match
     * @param ignoreCase Whether to perform case-insensitive matching
     * @return The first matching element or null
     */
    fun findElementByText(
        screen: ParsedScreen,
        text: String,
        ignoreCase: Boolean = true
    ): ParsedUIElement? = screen.findByText(text, ignoreCase)

    /**
     * Finds an element by content description.
     *
     * @param screen The parsed screen to search
     * @param description The content description to match
     * @param ignoreCase Whether to perform case-insensitive matching
     * @return The first matching element or null
     */
    fun findElementByContentDescription(
        screen: ParsedScreen,
        description: String,
        ignoreCase: Boolean = true
    ): ParsedUIElement? = screen.findByContentDescription(description, ignoreCase)

    /**
     * Finds all elements matching a query string.
     * Performs partial matching on text, contentDescription, and resourceName.
     *
     * @param screen The parsed screen to search
     * @param query The query string
     * @return List of matching elements
     */
    fun findElementsMatching(
        screen: ParsedScreen,
        query: String
    ): List<ParsedUIElement> = screen.findAllMatching(query)

    /**
     * Invalidates the cache for a specific package.
     * Call this when the screen changes significantly.
     *
     * @param packageName The package to invalidate, or null to clear all
     */
    fun invalidateCache(packageName: String? = null) {
        if (packageName != null) {
            cache.invalidate(packageName)
        } else {
            cache.clear()
        }
    }

    /**
     * Gets the current cache statistics.
     */
    fun getCacheStats(): CacheInfo = cache.getStats()

    // ========================================================================
    // Private Implementation
    // ========================================================================

    /**
     * Parses the root node into a complete ParsedScreen.
     */
    private fun parseRootNode(root: AccessibilityNodeInfo, packageName: String): ParsedScreen {
        val elements = mutableListOf<ParsedUIElement>()
        val elementMap = mutableMapOf<String, ParsedUIElement>()
        
        // Track parent relationships for tree traversal
        val nodeQueue = ArrayDeque<Pair<AccessibilityNodeInfo, Pair<String?, Int>>>()
        nodeQueue.addLast(Pair(root, Pair(null, 0)))
        
        while (nodeQueue.isNotEmpty()) {
            val (node, parentInfo) = nodeQueue.removeFirst()
            val (parentId, siblingIndex) = parentInfo
            
            // Parse this node
            val element = parseNode(node, parentId, siblingIndex)
            
            if (element != null) {
                elements.add(element)
                elementMap[element.id] = element
            }
            
            // Add children to queue with updated sibling tracking
            var childIndex = 0
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { child ->
                    nodeQueue.addLast(Pair(child, Pair(element?.id, childIndex)))
                    childIndex++
                }
            }
            
            // Recycle processed node (except root which caller manages)
            if (node != root) {
                node.recycle()
            }
        }
        
        // Generate screen hash
        val screenHash = generateScreenHash(elements)
        
        return ParsedScreen(
            packageName = packageName,
            activityName = null, // Would need Activity recognition
            timestamp = System.currentTimeMillis(),
            screenHash = screenHash,
            elements = elements,
            elementCount = elements.size,
            screenshotHash = null
        )
    }

    /**
     * Parses a single AccessibilityNodeInfo into a ParsedUIElement.
     */
    private fun parseNode(
        node: AccessibilityNodeInfo,
        parentId: String?,
        siblingIndex: Int
    ): ParsedUIElement? {
        // Skip nodes without meaningful content
        if (isSkippableNode(node)) return null
        
        // Get bounds
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        
        // Skip nodes with invalid bounds
        if (bounds.isEmpty) return null
        
        // Normalize bounds
        val normalizedBounds = positionMapper.toNormalizedBounds(bounds)
        
        // Generate stable ID
        val elementId = ElementIdGenerator.generate(node, screenWidth, screenHeight)
        
        // Classify element type
        val elementType = ElementClassifier.classify(node)
        
        return ParsedUIElement(
            id = elementId,
            className = node.className?.toString() ?: "",
            resourceName = node.viewIdResourceName,
            text = node.text?.toString()?.take(500),
            contentDescription = node.contentDescription?.toString()?.take(500),
            bounds = normalizedBounds,
            isClickable = node.isClickable,
            isEditable = node.isEditable,
            isScrollable = isScrollable(node),
            elementType = elementType,
            parentId = parentId,
            siblingIndex = siblingIndex,
            depth = calculateDepth(node)
        )
    }

    /**
     * Determines if a node should be skipped during parsing.
     */
    private fun isSkippableNode(node: AccessibilityNodeInfo): Boolean {
        // Skip invisible nodes
        if (!node.isVisibleToUser) return true
        
        // Skip important-for-accessibility=false nodes that have no useful content
        if (!node.isImportantForAccessibility && 
            node.text.isNullOrBlank() && 
            node.contentDescription.isNullOrBlank() &&
            node.viewIdResourceName == null &&
            node.childCount == 0) {
            return true
        }
        
        return false
    }

    /**
     * Checks if a node is scrollable.
     */
    private fun isScrollable(node: AccessibilityNodeInfo): Boolean {
        // Check standard scrollable flag
        if (node.isScrollable) return true
        
        // Check for scroll actions (API 21+)
        return try {
            val actions = node.actionList
            actions.any { action ->
                action.id == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                action.id == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Calculates the depth of a node in the accessibility tree.
     */
    private fun calculateDepth(node: AccessibilityNodeInfo): Int {
        var depth = 0
        var parent = node.parent
        
        while (parent != null) {
            depth++
            val temp = parent
            parent = parent.parent
            temp.recycle()
        }
        
        return depth
    }

    /**
     * Generates a hash for the entire screen for change detection.
     */
    private fun generateScreenHash(elements: List<ParsedUIElement>): String {
        val relevantData = elements
            .filter { it.bounds.left >= 0 && it.bounds.top >= 0 }
            .sortedBy { it.id }
            .joinToString("|") { 
                "${it.id}:${it.elementType.name}:${it.bounds.left},${it.bounds.top}" 
            }
        
        return sha256(relevantData)
    }

    /**
     * Computes SHA-256 hash.
     */
    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val DEFAULT_DISPLAY_SIZE = Pair(1080, 1920)
    }
}

/**
 * Cache statistics for monitoring.
 */
data class CacheStats(
    val hits: Int = 0,
    val misses: Int = 0,
    val size: Int = 0,
    val maxSize: Int = 5
) {
    val hitRate: Float get() = if (hits + misses > 0) hits.toFloat() / (hits + misses) else 0f
}
