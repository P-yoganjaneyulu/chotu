package com.chotu.platform.execution

import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject

/**
 * Represents the complete semantic tree of a screen capture.
 * Contains all UI elements extracted from AccessibilityService.
 *
 * @property packageName Package name of the foreground app
 * @property activityName Optional activity name (may be null for some apps)
 * @property elements List of all UI elements in the tree
 * @property timestamp Capture timestamp in milliseconds
 * @property screenWidth Current screen width in pixels
 * @property screenHeight Current screen height in pixels
 * @property rawJson Raw JSON representation (may be null, computed lazily)
 */
data class SemanticTree(
    val packageName: String,
    val activityName: String?,
    val elements: List<SemanticElement>,
    val timestamp: Long,
    val screenWidth: Int,
    val screenHeight: Int,
    val rawJson: String? = null
) {
    /**
     * Returns the number of elements in the tree.
     */
    val elementCount: Int get() = elements.size

    /**
     * Returns whether the tree is effectively empty (< 3 elements).
     * Used for screenshot fallback decision.
     */
    val isSparse: Boolean get() = elements.size < 3

    /**
     * Returns whether all elements have obfuscated resource IDs.
     * Indicates heavy app obfuscation (R8/ProGuard).
     */
    val allIdsObfuscated: Boolean
        get() = elements.isNotEmpty() && elements.all { it.hasObfuscatedId }

    /**
     * Finds element at given screen coordinates.
     * Returns the topmost (highest z-index) element at those coordinates.
     */
    fun findElementAt(x: Int, y: Int): SemanticElement? {
        return elements
            .filter { it.boundsInScreen.contains(x, y) }
            .maxByOrNull { it.depth }
    }

    /**
     * Finds element by exact resource ID match.
     */
    fun findElementById(resourceId: String): SemanticElement? {
        return elements.find { it.resourceId == resourceId }
    }

    /**
     * Finds element by text content (case-insensitive partial match).
     */
    fun findElementByText(text: String, ignoreCase: Boolean = true): SemanticElement? {
        return elements.find { element ->
            element.text?.let { t ->
                if (ignoreCase) t.lowercase().contains(text.lowercase())
                else t.contains(text)
            } ?: false
        }
    }

    /**
     * Finds element by content description (case-insensitive partial match).
     */
    fun findElementByDescription(description: String, ignoreCase: Boolean = true): SemanticElement? {
        return elements.find { element ->
            element.contentDescription?.let { d ->
                if (ignoreCase) d.lowercase().contains(description.lowercase())
                else d.contains(description)
            } ?: false
        }
    }

    /**
     * Finds all elements matching a query string.
     */
    fun findAllMatching(query: String, ignoreCase: Boolean = true): List<SemanticElement> {
        return elements.filter { it.matches(query, ignoreCase) }
    }

    /**
     * Finds clickable elements.
     */
    fun findClickable(): List<SemanticElement> = elements.filter { it.isClickable }

    /**
     * Finds editable elements.
     */
    fun findEditable(): List<SemanticElement> = elements.filter { it.isEditable }

    /**
     * Finds scrollable containers.
     */
    fun findScrollable(): List<SemanticElement> = elements.filter { it.isScrollable }

    /**
     * Returns whether screenshot fallback should be used.
     * Criteria from research: empty tree, sparse tree, or all obfuscated IDs.
     */
    fun shouldFallbackToScreenshot(): Boolean {
        return when {
            elements.isEmpty() -> true
            isSparse -> true
            allIdsObfuscated -> false // Still use tree, just with text matching
            else -> false
        }
    }

    /**
     * Converts to compact JSON for VLM transmission.
     * Target size: ~5-30KB for typical screen.
     */
    fun toCompactJson(): String {
        if (rawJson != null) return rawJson

        return buildString {
            append("{")
            append("\"pkg\":\"$packageName\",")
            if (!activityName.isNullOrBlank()) append("\"act\":\"$activityName\",")
            append("\"w\":$screenWidth,")
            append("\"h\":$screenHeight,")
            append("\"ts\":$timestamp,")
            append("\"els\":[")
            
            elements.forEachIndexed { index, element ->
                if (index > 0) append(",")
                append(element.toCompactJson())
            }
            
            append("]}")
        }
    }

    /**
     * Converts to full JSON with detailed element information.
     */
    fun toFullJson(): String {
        return JSONObject().apply {
            put("packageName", packageName)
            if (activityName != null) put("activityName", activityName)
            put("screenWidth", screenWidth)
            put("screenHeight", screenHeight)
            put("timestamp", timestamp)
            put("elementCount", elements.size)

            val elementsArray = JSONArray()
            elements.forEach { element ->
                elementsArray.put(JSONObject().apply {
                    put("resourceId", element.resourceId)
                    put("className", element.className)
                    if (element.text != null) put("text", element.text)
                    if (element.contentDescription != null) put("contentDescription", element.contentDescription)
                    put("bounds", JSONObject().apply {
                        put("left", element.boundsInScreen.left)
                        put("top", element.boundsInScreen.top)
                        put("right", element.boundsInScreen.right)
                        put("bottom", element.boundsInScreen.bottom)
                    })
                    put("isClickable", element.isClickable)
                    put("isScrollable", element.isScrollable)
                    put("isEditable", element.isEditable)
                    put("isCheckable", element.isCheckable)
                    put("isChecked", element.isChecked)
                    put("depth", element.depth)
                    put("centerX", element.centerX)
                    put("centerY", element.centerY)
                })
            }
            put("elements", elementsArray)
        }.toString(2)
    }

    /**
     * Estimates JSON payload size in bytes.
     */
    fun estimatedJsonSize(): Int = toCompactJson().toByteArray().size

    companion object {
        /**
         * Creates an empty semantic tree.
         */
        fun empty(): SemanticTree = SemanticTree(
            packageName = "",
            activityName = null,
            elements = emptyList(),
            timestamp = 0L,
            screenWidth = 0,
            screenHeight = 0
        )

        /**
         * Creates from raw JSON string.
         */
        fun fromJson(json: String): SemanticTree? {
            return try {
                val obj = JSONObject(json)
                val elementsArray = obj.optJSONArray("els") ?: return null
                
                val elements = mutableListOf<SemanticElement>()
                for (i in 0 until elementsArray.length()) {
                    val elemObj = elementsArray.getJSONObject(i)
                    val boundsObj = elemObj.optJSONObject("b") ?: elemObj.optJSONArray("bounds")
                    
                    val bounds = if (boundsObj is JSONObject) {
                        Rect(
                            boundsObj.optInt("x1", boundsObj.optInt("left", 0)),
                            boundsObj.optInt("y1", boundsObj.optInt("top", 0)),
                            boundsObj.optInt("x2", boundsObj.optInt("right", 0)),
                            boundsObj.optInt("y2", boundsObj.optInt("bottom", 0))
                        )
                    } else if (boundsObj is JSONArray) {
                        Rect(
                            boundsObj.optInt(0, 0),
                            boundsObj.optInt(1, 0),
                            boundsObj.optInt(2, 0),
                            boundsObj.optInt(3, 0)
                        )
                    } else {
                        Rect()
                    }

                    elements.add(SemanticElement(
                        resourceId = elemObj.optString("resource_id", elemObj.optString("id", "")),
                        className = elemObj.optString("class", elemObj.optString("className", "")),
                        text = elemObj.optString("text", null).takeIf { it.isNotBlank() },
                        contentDescription = elemObj.optString("description", elemObj.optString("contentDescription", null))
                            .takeIf { it.isNotBlank() },
                        boundsInScreen = bounds,
                        isClickable = elemObj.optBoolean("clickable", elemObj.optBoolean("c", false)),
                        isScrollable = elemObj.optBoolean("scrollable", elemObj.optBoolean("s", false)),
                        isEditable = elemObj.optBoolean("editable", elemObj.optBoolean("e", false)),
                        isCheckable = elemObj.optBoolean("checkable", false),
                        isChecked = elemObj.optBoolean("checked", false),
                        depth = elemObj.optInt("depth", 0),
                        hash = ""
                    ))
                }

                SemanticTree(
                    packageName = obj.optString("pkg", obj.optString("packageName", "")),
                    activityName = obj.optString("act", obj.optString("activityName", null))
                        .takeIf { it.isNotBlank() },
                    elements = elements,
                    timestamp = obj.optLong("ts", obj.optLong("timestamp", System.currentTimeMillis())),
                    screenWidth = obj.optInt("w", obj.optInt("screenWidth", 1080)),
                    screenHeight = obj.optInt("h", obj.optInt("screenHeight", 1920)),
                    rawJson = json
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}
