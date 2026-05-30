package com.chotu.ui.tree.mapping

import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.ui.tree.model.NormalizedBounds
import java.security.MessageDigest

/**
 * Generates stable, unique IDs for UI elements based on their attributes.
 * Uses SHA-256 hashing to create reproducible identifiers that work even
 * without viewIdResourceName.
 */
object ElementIdGenerator {
    private const val HASH_ALGORITHM = "SHA-256"

    /**
     * Generates a unique, stable ID for an AccessibilityNodeInfo.
     * The ID is deterministic based on element attributes.
     *
     * @param node The accessibility node to generate ID for
     * @param screenWidth Current screen width for bounds normalization
     * @param screenHeight Current screen height for bounds normalization
     * @return SHA-256 hash string as the element ID
     */
    fun generate(
        node: AccessibilityNodeInfo,
        screenWidth: Int,
        screenHeight: Int
    ): String {
        val components = buildString {
            // Use viewId if available (most stable identifier)
            node.viewIdResourceName?.let {
                append("id:$it")
                append("|")
            }
            
            // Include class name for disambiguation
            node.className?.toString()?.let {
                append("class:$it")
                append("|")
            }
            
            // Include text content if present
            node.text?.toString()?.take(100)?.let {
                append("text:$it")
                append("|")
            }
            
            // Include content description if present
            node.contentDescription?.toString()?.take(100)?.let {
                append("desc:$it")
                append("|")
            }
            
            // Include normalized bounds for position-based matching
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            append("bounds:${bounds.left / screenWidth},")
            append("${bounds.top / screenHeight},")
            append("${bounds.right / screenWidth},")
            append("${bounds.bottom / screenHeight}")
        }
        
        return hashString(components)
    }

    /**
     * Generates an ID from element attributes directly (for ParsedUIElement creation).
     *
     * @param className The Android view class name
     * @param resourceName The view ID resource name (may be null)
     * @param text The text content (may be null)
     * @param contentDescription The content description (may be null)
     * @param bounds The normalized bounds
     * @return SHA-256 hash string as the element ID
     */
    fun generateFromAttributes(
        className: String,
        resourceName: String?,
        text: String?,
        contentDescription: String?,
        bounds: NormalizedBounds
    ): String {
        val components = buildString {
            resourceName?.let {
                append("id:$it")
                append("|")
            }
            
            append("class:$className")
            append("|")
            
            text?.take(100)?.let {
                append("text:$it")
                append("|")
            }
            
            contentDescription?.take(100)?.let {
                append("desc:$it")
                append("|")
            }
            
            append("bounds:${bounds.left},")
            append("${bounds.top},")
            append("${bounds.right},")
            append("${bounds.bottom}")
        }
        
        return hashString(components)
    }

    /**
     * Computes SHA-256 hash of the input string.
     */
    private fun hashString(input: String): String {
        val digest = MessageDigest.getInstance(HASH_ALGORITHM)
        val hashBytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Generates a screen fingerprint hash from element data.
     * Used for detecting screen changes.
     *
     * @param elements The list of elements to generate hash from
     * @return Hash string representing the screen layout
     */
    fun generateScreenFingerprint(elements: List<ElementFingerprint>): String {
        val relevantData = elements
            .filter { it.isVisible && (it.isInteractive || it.hasText) }
            .sortedBy { it.id }
            .joinToString("|") { "${it.id}:${it.type}:${it.bounds.left},${it.bounds.top}" }
        
        return hashString(relevantData)
    }

    /**
     * Data class for screen fingerprint generation.
     */
    data class ElementFingerprint(
        val id: String,
        val type: String,
        val bounds: NormalizedBounds,
        val isVisible: Boolean,
        val isInteractive: Boolean,
        val hasText: Boolean
    )
}
