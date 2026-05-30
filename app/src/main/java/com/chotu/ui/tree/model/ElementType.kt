package com.chotu.ui.tree.model

/**
 * Classification types for UI elements based on their semantic role.
 */
enum class ElementType {
    /** Standard clickable button element */
    BUTTON,
    
    /** Text input field */
    INPUT_TEXT,
    
    /** Toggle switch (on/off) */
    SWITCH,
    
    /** Checkbox selection element */
    CHECKBOX,
    
    /** Radio button selection element */
    RADIO,
    
    /** List item container */
    LIST_ITEM,
    
    /** Grid item container */
    GRID_ITEM,
    
    /** Tab navigation element */
    TAB,
    
    /** Menu item element */
    MENU_ITEM,
    
    /** Image or icon element */
    IMAGE,
    
    /** Text label element */
    TEXT,
    
    /** General container/layout element */
    CONTAINER,
    
    /** Unknown or unclassified element */
    UNKNOWN;

    companion object {
        /**
         * Determines element type from Android view class name.
         */
        fun fromClassName(className: CharSequence?): ElementType {
            if (className == null) return UNKNOWN
            
            val name = className.toString().substringAfterLast('.')
            
            return when (name.lowercase()) {
                // Buttons
                "button", "materialbutton" -> BUTTON
                "imagebutton" -> BUTTON
                
                // Input fields
                "edittext", "textview" -> INPUT_TEXT
                "autocompletetextview" -> INPUT_TEXT
                
                // Toggle controls
                "switch", "togglebutton", "materialswitch" -> SWITCH
                "checkbox", "radiobutton", "checkBox", "radioButton" -> when {
                    name.contains("check", ignoreCase = true) -> CHECKBOX
                    name.contains("radio", ignoreCase = true) -> RADIO
                    else -> UNKNOWN
                }
                
                // Containers
                "recyclerview", "listview", "gridview" -> CONTAINER
                "scrollview", "horizontalscrollview", "nestedscrollview" -> CONTAINER
                "linearlayout", "relativelayout", "constraintlayout", 
                "framelayout", "tablayout" -> CONTAINER
                
                // List/Grid items (typically identified by their role, not class)
                "listitem", "griditem" -> CONTAINER
                
                // Navigation
                "tab", "tabitem", "tablayout" -> TAB
                "menuitem", "navigationview", "drawerlayout" -> MENU_ITEM
                
                // Media
                "imageview", "textureview", "surfaceview", "videoview" -> IMAGE
                
                // Text
                "textview" -> TEXT
                
                else -> UNKNOWN
            }
        }
    }
}
