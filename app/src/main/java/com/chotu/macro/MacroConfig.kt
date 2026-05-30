package com.chotu.macro

/**
 * Constants and configuration for the macro system.
 */
object MacroConfig {
    
    /** Maximum number of macros that can be stored */
    const val MAX_MACRO_COUNT = 100
    
    /** Maximum steps per macro */
    const val MAX_STEPS_PER_MACRO = 1000
    
    /** Maximum length of macro name */
    const val MAX_NAME_LENGTH = 50
    
    /** Maximum length of macro description */
    const val MAX_DESCRIPTION_LENGTH = 200
    
    /** Minimum delay between recording steps (ms) */
    const val MIN_STEP_DELAY_MS = 100L
    
    /** Default swipe duration (ms) */
    const val DEFAULT_SWIPE_DURATION_MS = 300
    
    /** Default long press duration (ms) */
    const val DEFAULT_LONG_PRESS_DURATION_MS = 1000
    
    /** Maximum playback speed */
    const val MAX_PLAYBACK_SPEED = 3.0f
    
    /** Minimum playback speed */
    const val MIN_PLAYBACK_SPEED = 0.25f
    
    /** Default playback speed */
    const val DEFAULT_PLAYBACK_SPEED = 1.0f
    
    /** Event types to capture during recording */
    const val RECORDING_EVENT_TYPES = (
        android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
        0
    )
    
    /**
     * Storage keys for preferences
     */
    object Prefs {
        const val LAST_MACRO_ID = "last_macro_id"
        const val PLAYBACK_SPEED = "playback_speed"
        const val AUTO_SAVE_RECORDINGS = "auto_save_recordings"
        const val RECORDING_NOTIFICATIONS = "recording_notifications"
    }
}
