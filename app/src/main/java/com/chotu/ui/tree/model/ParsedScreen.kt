package com.chotu.ui.tree.model

/**
 * Immutable representation of a parsed screen with all its UI elements.
 * Provides quick lookup maps and helper methods for element access.
 *
 * @param packageName The application package name
 * @param activityName The current activity name (may be null if unavailable)
 * @param timestamp Time when the screen was parsed (milliseconds since epoch)
 * @param screenHash Unique hash for screen change detection
 * @param elements List of all parsed UI elements in traversal order
 * @param elementCount Total number of elements
 * @param screenshotHash Optional hash of the associated screenshot
 */
data class ParsedScreen(
    val packageName: String,
    val activityName: String?,
    val timestamp: Long,
    val screenHash: String,
    val elements: List<ParsedUIElement>,
    val elementCount: Int,
    val screenshotHash: String?
) {
    /** Quick lookup map for finding elements by ID */
    private val elementMap: Map<String, ParsedUIElement> by lazy {
        elements.associateBy { it.id }
    }

    /** Groups elements by their type for filtering */
    val elementsByType: Map<ElementType, List<ParsedUIElement>> by lazy {
        elements.groupBy { it.elementType }
    }

    /** Returns only interactive elements (clickable, editable, or scrollable) */
    val interactiveElements: List<ParsedUIElement> by lazy {
        elements.filter { it.isInteractive }
    }

    /** Returns elements sorted by importance (larger bounds = more important) */
    val elementsByImportance: List<ParsedUIElement> by lazy {
        elements
            .filter { it.isInteractive }
            .sortedByDescending { it.bounds.area }
    }

    /** Finds element by ID, returns null if not found */
    fun findById(id: String): ParsedUIElement? = elementMap[id]

    /** Finds element by exact text match */
    fun findByText(text: String, ignoreCase: Boolean = true): ParsedUIElement? =
        elements.find { element ->
            if (ignoreCase) element.text?.equals(text, ignoreCase = true) == true
            else element.text == text
        }

    /** Finds element by exact content description match */
    fun findByContentDescription(description: String, ignoreCase: Boolean = true): ParsedUIElement? =
        elements.find { element ->
            if (ignoreCase) element.contentDescription?.equals(description, ignoreCase = true) == true
            else element.contentDescription == description
        }

    /** Finds element by resource name match */
    fun findByResourceName(resourceName: String): ParsedUIElement? =
        elements.find { it.resourceName == resourceName }

    /** Finds all elements matching a query string (partial match) */
    fun findAllMatching(query: String, ignoreCase: Boolean = true): List<ParsedUIElement> =
        elements.filter { it.matches(query, ignoreCase) }

    /** Finds elements by type */
    fun findByType(type: ElementType): List<ParsedUIElement> =
        elementsByType[type] ?: emptyList()

    /** Returns all clickable elements */
    fun findClickableElements(): List<ParsedUIElement> =
        elements.filter { it.isClickable }

    /** Returns all editable elements */
    fun findEditableElements(): List<ParsedUIElement> =
        elements.filter { it.isEditable }

    /** Generates a human-readable summary of the screen */
    fun toSummary(): ScreenSummary = ScreenSummary(
        packageName = packageName,
        activityName = activityName,
        totalElements = elementCount,
        interactiveCount = interactiveElements.size,
        primaryActions = elementsByImportance.take(10).map { 
            "${it.toDisplayName()} (${it.elementType.name.lowercase()})" 
        },
        elementTypes = elements.groupingBy { it.elementType }.eachCount(),
        timestamp = timestamp
    )

    companion object {
        /**
         * Creates an empty parsed screen for error cases.
         */
        fun empty(packageName: String): ParsedScreen = ParsedScreen(
            packageName = packageName,
            activityName = null,
            timestamp = System.currentTimeMillis(),
            screenHash = "",
            elements = emptyList(),
            elementCount = 0,
            screenshotHash = null
        )
    }
}

/**
 * Summary information about a parsed screen.
 */
data class ScreenSummary(
    val packageName: String,
    val activityName: String?,
    val totalElements: Int,
    val interactiveCount: Int,
    val primaryActions: List<String>,
    val elementTypes: Map<ElementType, Int>,
    val timestamp: Long
)
