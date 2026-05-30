package com.chotu.macro.domain.model

/**
 * Enum representing the types of actions that can be recorded and played back.
 */
enum class ActionType {
    /** Tap/click action at specific coordinates */
    TAP,
    
    /** Swipe gesture from one point to another */
    SWIPE,
    
    /** Text input into an editable field */
    TYPE,
    
    /** Launch an application by package name */
    LAUNCH,
    
    /** Perform system back action */
    BACK,
    
    /** Perform system home action */
    HOME,
    
    /** Long press at specific coordinates */
    LONG_PRESS,
    
    /** Scroll action (up, down, left, right) */
    SCROLL,
    
    /** Wait/delay for a specific duration */
    WAIT;

    companion object {
        /**
         * Parses a string to ActionType, case-insensitive.
         * @param value String representation of the action type
         * @return The corresponding ActionType, or null if invalid
         */
        fun fromString(value: String): ActionType? {
            return entries.find { 
                it.name.equals(value, ignoreCase = true) 
            }
        }
    }
}
