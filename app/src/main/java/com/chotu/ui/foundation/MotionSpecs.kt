package com.chotu.ui.foundation

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

/**
 * Chotu Design System - Motion Specifications
 * 
 * Based on UI.md v3.0 specifications with senior-level enhancements
 * 
 * SPRING PHYSICS PRESETS:
 * Each preset is tuned for specific interaction types
 */
object MotionSpecs {
    
    // ==========================================================================
    // SPRING PRESETS (Stiffness & Damping Ratio)
    // ==========================================================================
    
    /**
     * Snappy - For buttons, chips, quick interactions
     * High stiffness, low damping = fast response with slight bounce
     */
    val Snappy = spring<Float>(
        stiffness = Spring.StiffnessMediumLow, // ~600
        dampingRatio = 0.75f
    )
    
    /**
     * Standard - For cards, sheets, general animations
     * Balanced stiffness and damping = smooth but responsive
     */
    val Standard = spring<Float>(
        stiffness = Spring.StiffnessLow, // ~400
        dampingRatio = 0.80f
    )
    
    /**
     * Gentle - For overlays, backdrops, subtle transitions
     * Low stiffness, high damping = slow, smooth movement
     */
    val Gentle = spring<Float>(
        stiffness = Spring.StiffnessLow, // ~250
        dampingRatio = 0.85f
    )
    
    /**
     * Bouncy - For orb success celebrations, particle effects
     * Medium stiffness, very low damping = energetic bounce
     */
    val Bouncy = spring<Float>(
        stiffness = Spring.StiffnessMedium, // ~500
        dampingRatio = 0.65f
    )
    
    // ==========================================================================
    // SCREEN TRANSITION TIMINGS
    // ==========================================================================
    
    /** Enter animation duration (slide + fade) */
    const val TRANSITION_ENTER_MS = 300
    
    /** Exit animation duration (slide + fade) */
    const val TRANSITION_EXIT_MS = 250
    
    /** Back navigation enter duration */
    const val TRANSITION_BACK_ENTER_MS = 300
    
    /** Back navigation exit duration */
    const val TRANSITION_BACK_EXIT_MS = 250
    
    // ==========================================================================
    // MICRO ANIMATION TIMINGS
    // ==========================================================================
    
    /** Checkmark draw animation */
    const val CHECKMARK_DRAW_MS = 400
    
    /** Success particle burst */
    const val SUCCESS_PARTICLE_MS = 500
    
    /** Error shake animation */
    const val ERROR_SHAKE_MS = 400
    
    /** Progress dot fill */
    const val PROGRESS_DOT_MS = 300
    
    /** Chip selection scale + color shift */
    const val CHIP_SELECTION_MS = 200
    
    /** Language switch crossfade (instant but smooth) */
    const val LANGUAGE_SWITCH_MS = 150
    
    /** Number counter roll animation */
    const val NUMBER_ROLL_MS = 250
    
    // ==========================================================================
    // ORB STATE ANIMATION TIMINGS
    // ==========================================================================
    
    /** Idle breathing cycle (3 seconds, infinite) */
    const val ORB_IDLE_BREATHING_MS = 3000
    
    /** Listening pulse cycle (fast, 800ms) */
    const val ORB_LISTENING_PULSE_MS = 800
    
    /** Planning rotation (full 360° in 8 seconds) */
    const val ORB_PLANNING_ROTATION_MS = 8000
    
    /** Planning orbit dot (2 second orbit) */
    const val ORB_PLANNING_ORBIT_MS = 2000
    
    /** Success scale spring (energetic bounce) */
    const val ORB_SUCCESS_SCALE_MS = 500
    
    /** Error shake sequence */
    const val ORB_ERROR_SHAKE_MS = 400
    
    /** Blocked heavy pulse (slow, 1.5 seconds) */
    const val ORB_BLOCKED_PULSE_MS = 1500
    
    // ==========================================================================
    // ASSISTANT OVERLAY ANIMATIONS
    // ==========================================================================
    
    /** Overlay enter: backdrop fade + sheet spring + orb spring */
    const val OVERLAY_ENTER_MS = 400
    const val OVERLAY_ENTER_DELAY_MS = 50 // Orb starts 50ms after sheet
    
    /** Overlay exit: sheet ease + backdrop fade */
    const val OVERLAY_EXIT_MS = 250
    
    // ==========================================================================
    // HAPTIC PATTERN TIMINGS (Senior-Level Enhancement)
    // ==========================================================================
    
    /** SUCCESS - Double-tap celebration */
    object SuccessDoubleTap {
        const val FIRST_TAP_MS = 50
        const val GAP_MS = 30
        const val SECOND_TAP_MS = 50
        const val TOTAL_MS = FIRST_TAP_MS + GAP_MS + SECOND_TAP_MS
    }
    
    /** ERROR - Long-press warning */
    const val ErrorLongPressMs = 200
    
    /** PRIMARY button - Heavy confirmation */
    const val PrimaryHapticMs = 50
    
    /** SECONDARY button - Light tick */
    const val SecondaryHapticMs = 20
    
    /** GHOST button - Very light tick */
    const val GhostHapticMs = 15
    
    // ==========================================================================
    // BREATHING ANIMATION CONSTANTS (Senior-Level Enhancement)
    // ==========================================================================
    
    /** Random delay range to prevent synchronized breathing */
    const val BREATHING_RANDOM_DELAY_RANGE_MS = 2000
    
    /** Idle breathing scale range */
    const val BREATHING_IDLE_SCALE_MIN = 1.0f
    const val BREATHING_IDLE_SCALE_MAX = 1.05f
    
    /** Blocked breathing scale range (heavier) */
    const val BREATHING_BLOCKED_SCALE_MIN = 1.0f
    const val BREATHING_BLOCKED_SCALE_MAX = 1.08f
    
    // ==========================================================================
    // HELPER FUNCTIONS
    // ==========================================================================
    
    /**
     * Get spring spec for a specific animation type
     */
    fun getSpringFor(animationType: AnimationType) = when (animationType) {
        AnimationType.BUTTON -> Snappy
        AnimationType.CARD -> Standard
        AnimationType.SHEET -> Gentle
        AnimationType.OVERLAY -> Gentle
        AnimationType.ORB_SUCCESS -> Bouncy
        AnimationType.ORB_ERROR -> Snappy
        AnimationType.CHIP -> Snappy
    }
    
    enum class AnimationType {
        BUTTON,
        CARD,
        SHEET,
        OVERLAY,
        ORB_SUCCESS,
        ORB_ERROR,
        CHIP
    }
}
