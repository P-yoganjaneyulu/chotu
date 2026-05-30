package com.chotu.ui.tree.model

/**
 * Immutable representation of a parsed UI element from the accessibility tree.
 * Contains all relevant information for element identification and interaction.
 *
 * @param id SHA-256 hash based unique identifier for stable element matching
 * @param className The Android view class name (e.g., "android.widget.Button")
 * @param resourceName The view ID resource name (e.g., "com.app:id/submit_button")
 * @param text Primary text content of the element
 * @param contentDescription Accessibility content description
 * @param bounds Normalized bounds (0.0-1.0) relative to screen dimensions
 * @param isClickable Whether the element can be clicked
 * @param isEditable Whether the element accepts text input
 * @param isScrollable Whether the element can be scrolled
 * @param elementType Classification of the element's semantic type
 * @param parentId ID of the parent element in the hierarchy
 * @param siblingIndex Position among siblings (0-indexed)
 * @param depth Tree depth level (0 = root)
 */
data class ParsedUIElement(
    val id: String,
    val className: String,
    val resourceName: String?,
    val text: String?,
    val contentDescription: String?,
    val bounds: NormalizedBounds,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val elementType: ElementType,
    val parentId: String?,
    val siblingIndex: Int,
    val depth: Int
) {
    /**
     * Returns a human-readable display name for the element.
     * Prioritizes: text > contentDescription > resourceName > type.
     */
    fun toDisplayName(): String = when {
        !text.isNullOrBlank() -> text
        !contentDescription.isNullOrBlank() -> "[$contentDescription]"
        !resourceName.isNullOrBlank() -> "[${resourceName.substringAfterLast('/')}]"
        else -> "[${elementType.name.lowercase()}]"
    }

    /**
     * Checks if this element matches the given query string.
     * Performs case-insensitive partial matching on text, contentDescription,
     * and resourceName.
     */
    fun matches(query: String, ignoreCase: Boolean = true): Boolean {
        val q = if (ignoreCase) query.lowercase() else query
        return listOfNotNull(text, contentDescription, resourceName)
            .any { candidate -> 
                if (ignoreCase) candidate.lowercase().contains(q)
                else candidate.contains(q)
            }
    }

    /**
     * Checks if the element has any interactive capabilities.
     */
    val isInteractive: Boolean get() = isClickable || isEditable || isScrollable

    /**
     * Returns a unique identifier combining viewId and text for debugging.
     */
    fun toDebugString(): String = buildString {
        append("ParsedUIElement(")
        append("id=${id.take(8)}...")
        append(", type=$elementType")
        resourceName?.let { append(", id=$it") }
        text?.let { append(", text=\"$it\"") }
        append(")")
    }

    companion object {
        /** Maximum length for text matching queries */
        const val MAX_TEXT_LENGTH = 500
    }
}
