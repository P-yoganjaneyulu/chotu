package com.chotu.platform.execution

import android.graphics.Rect

/**
 * Represents a single UI element extracted from the accessibility tree.
 * Contains minimal information needed for element identification and interaction.
 *
 * @property resourceId The view ID resource name (e.g., "com.app:id/submit_button")
 * @property className The Android view class name (e.g., "android.widget.Button")
 * @property text Primary text content of the element
 * @property contentDescription Accessibility content description (for icons/images)
 * @property boundsInScreen Absolute screen coordinates
 * @property isClickable Whether the element can receive click actions
 * @property isScrollable Whether the element can be scrolled
 * @property isEditable Whether the element accepts text input
 * @property isCheckable Whether the element has checked state (checkboxes, toggles)
 * @property isChecked Current checked state if applicable
 * @property depth Tree depth level (0 = root)
 * @property hash Stable hash for deduplication across captures
 */
data class SemanticElement(
    val resourceId: String,
    val className: String,
    val text: String?,
    val contentDescription: String?,
    val boundsInScreen: Rect,
    val isClickable: Boolean,
    val isScrollable: Boolean,
    val isEditable: Boolean,
    val isCheckable: Boolean,
    val isChecked: Boolean,
    val depth: Int,
    val hash: String
) {
    /**
     * Returns center X coordinate in pixels.
     */
    val centerX: Int get() = (boundsInScreen.left + boundsInScreen.right) / 2

    /**
     * Returns center Y coordinate in pixels.
     */
    val centerY: Int get() = (boundsInScreen.top + boundsInScreen.bottom) / 2

    /**
     * Returns width in pixels.
     */
    val width: Int get() = boundsInScreen.right - boundsInScreen.left

    /**
     * Returns height in pixels.
     */
    val height: Int get() = boundsInScreen.bottom - boundsInScreen.top

    /**
     * Checks if this element has a non-obfuscated resource ID.
     * Obfuscated IDs are single characters or UUID-like patterns from R8/ProGuard.
     */
    val hasObfuscatedId: Boolean
        get() {
            val id = resourceId.substringAfterLast("/")
            return id.length <= 2 ||
                    id.matches(Regex("^[a-z]$")) ||
                    id.matches(Regex(".*[0-9a-f]{8}-.*"))
        }

    /**
     * Returns a human-readable display name.
     * Priority: text > contentDescription > resourceName > className.
     */
    fun toDisplayName(): String = when {
        !text.isNullOrBlank() -> text
        !contentDescription.isNullOrBlank() -> "[$contentDescription]"
        resourceId.isNotBlank() -> "[${resourceId.substringAfterLast('/')}]"
        else -> "[${className.substringAfterLast('.')}]"
    }

    /**
     * Checks if this element matches the given query.
     * Performs case-insensitive partial matching on text, contentDescription, and resourceId.
     */
    fun matches(query: String, ignoreCase: Boolean = true): Boolean {
        val q = if (ignoreCase) query.lowercase() else query
        return listOfNotNull(text, contentDescription, resourceId)
            .any { candidate ->
                if (ignoreCase) candidate.lowercase().contains(q)
                else candidate.contains(q)
            }
    }

    /**
     * Returns whether this element can be interacted with.
     */
    val isInteractive: Boolean
        get() = isClickable || isEditable || isScrollable || isCheckable

    /**
     * Converts to compact JSON representation for VLM transmission.
     */
    fun toCompactJson(): String = buildString {
        append("{")
        if (resourceId.isNotBlank()) append("\"id\":\"$resourceId\",")
        append("\"cls\":\"${className.substringAfterLast('.')}\",")
        if (!text.isNullOrBlank()) append("\"txt\":\"${escapeJson(text)}\",")
        if (!contentDescription.isNullOrBlank()) append("\"desc\":\"${escapeJson(contentDescription)}\",")
        append("\"b\":[${boundsInScreen.left},${boundsInScreen.top},${boundsInScreen.right},${boundsInScreen.bottom}],")
        append("\"c\":$isClickable,")
        append("\"s\":$isScrollable,")
        append("\"e\":$isEditable")
        append("}")
    }

    private fun escapeJson(text: String): String = text
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t")

    companion object {
        /**
         * Empty element representing no match found.
         */
        val EMPTY = SemanticElement(
            resourceId = "",
            className = "",
            text = null,
            contentDescription = null,
            boundsInScreen = Rect(),
            isClickable = false,
            isScrollable = false,
            isEditable = false,
            isCheckable = false,
            isChecked = false,
            depth = -1,
            hash = ""
        )
    }
}
