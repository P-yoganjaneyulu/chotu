package com.chotu.ui.tree.mapping

import android.view.accessibility.AccessibilityNodeInfo
import com.chotu.ui.tree.model.ElementType
import android.text.InputType

/**
 * Classifies AccessibilityNodeInfo objects into ElementType categories.
 * Analyzes node properties to determine semantic element type.
 */
object ElementClassifier {
    
    /**
     * Classifies an AccessibilityNodeInfo into an ElementType.
     *
     * @param node The accessibility node to classify
     * @return The determined ElementType
     */
    fun classify(node: AccessibilityNodeInfo): ElementType {
        // Check class name
        val className = node.className?.toString() ?: ""
        val type = ElementType.fromClassName(className)
        if (type != ElementType.UNKNOWN) return type
        
        // Infer type from other attributes
        return when {
            // Checkable items
            node.isCheckable -> when {
                node.isChecked == true -> ElementType.SWITCH
                inferRadioButton(node) -> ElementType.RADIO
                else -> ElementType.CHECKBOX
            }
            
            // Text input fields
            isTextInputField(node) -> ElementType.INPUT_TEXT
            
            // Container detection based on child count and clickability
            node.childCount > 0 && !node.isClickable -> ElementType.CONTAINER
            
            // List item detection
            inferListItem(node) -> ElementType.LIST_ITEM
            
            // Grid item detection  
            inferGridItem(node) -> ElementType.GRID_ITEM
            
            // Image detection
            node.text == null && node.contentDescription != null -> ElementType.IMAGE
            
            // Tab detection
            inferTab(node) -> ElementType.TAB
            
            // Menu item detection
            inferMenuItem(node) -> ElementType.MENU_ITEM
            
            // Button detection based on clickability
            node.isClickable -> ElementType.BUTTON
            
            // Default to container for layout elements
            node.childCount > 0 -> ElementType.CONTAINER
            
            // Text detection
            !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank() -> ElementType.TEXT
            
            else -> ElementType.UNKNOWN
        }
    }

    /**
     * Checks if the node is a text input field based on input type.
     */
    private fun isTextInputField(node: AccessibilityNodeInfo): Boolean {
        // Check standard EditText indicators
        if (node.isEditable && node.isFocusable) return true
        
        // Check input type (requires API 21+)
        return try {
            val inputType = node.inputType
            val textType = InputType.TYPE_MASK_CLASS
            val variation = InputType.TYPE_MASK_VARIATION
            
            (inputType and textType) == InputType.TYPE_CLASS_TEXT ||
            (inputType and textType) == InputType.TYPE_CLASS_NUMBER ||
            (inputType and textType) == InputType.TYPE_CLASS_PHONE ||
            (inputType and textType) == InputType.TYPE_CLASS_DATETIME ||
            (inputType and variation) == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            (inputType and variation) == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            (inputType and variation) == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Attempts to infer if a node is a radio button.
     */
    private fun inferRadioButton(node: AccessibilityNodeInfo): Boolean {
        // Check content description for radio-related text
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""
        
        if (desc.contains("radio") || text.contains("radio")) return true
        if (desc.contains("option") || text.contains("option")) return true
        
        // Radio buttons typically have specific text patterns
        val combined = "$desc $text"
        return combined.matches(Regex(".*\\b[a-z]+\\d+\\b.*")) // e.g., "option 1", "choice 2"
    }

    /**
     * Attempts to infer if a node is a list item.
     */
    private fun inferListItem(node: AccessibilityNodeInfo): Boolean {
        // Check view ID resource name
        val viewId = node.viewIdResourceName?.toString()?.lowercase() ?: ""
        if (viewId.contains("list") && viewId.contains("item")) return true
        if (viewId.contains("item") && viewId.contains("container")) return true
        
        // Check if it has multiple children that look like list content
        if (node.childCount in 1..5) {
            var hasTextChild = false
            var hasIconChild = false
            
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                try {
                    if (!child.text.isNullOrBlank()) hasTextChild = true
                    val childClass = child.className?.toString()?.lowercase() ?: ""
                    if (childClass.contains("image")) hasIconChild = true
                } finally {
                    child.recycle()
                }
            }
            
            // List items typically have text and/or icons
            if (hasTextChild && hasIconChild) return true
        }
        
        return false
    }

    /**
     * Attempts to infer if a node is a grid item.
     */
    private fun inferGridItem(node: AccessibilityNodeInfo): Boolean {
        val viewId = node.viewIdResourceName?.toString()?.lowercase() ?: ""
        return viewId.contains("grid") && viewId.contains("item")
    }

    /**
     * Attempts to infer if a node is a tab.
     */
    private fun inferTab(node: AccessibilityNodeInfo): Boolean {
        val viewId = node.viewIdResourceName?.toString()?.lowercase() ?: ""
        val className = node.className?.toString()?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        
        return viewId.contains("tab") ||
               className.contains("tab") ||
               desc.contains("tab")
    }

    /**
     * Attempts to infer if a node is a menu item.
     */
    private fun inferMenuItem(node: AccessibilityNodeInfo): Boolean {
        val viewId = node.viewIdResourceName?.toString()?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        
        return viewId.contains("menu") ||
               viewId.contains("action") ||
               desc.contains("menu")
    }
}
