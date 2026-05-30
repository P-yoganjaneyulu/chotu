package com.chotu.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Chotu Haptic Feedback System
 * 
 * SENIOR DESIGN PRINCIPLE:
 * Haptics add "texture" to interactions, not just feedback.
 * Each state has a unique tactile signature.
 * 
 * Based on UI.md v3.0 specifications with senior-level enhancements
 */
object ChotuHaptics {
    
    // Class-level CoroutineScope for haptic patterns (replaces per-call scope)
    private val hapticScope = CoroutineScope(Dispatchers.Main)
    
    /**
     * Haptic patterns for different interactions
     */
    enum class HapticPattern(val durationMs: Int) {
        SUCCESS_DOUBLE_TAP(50),    // Two quick pulses (celebration)
        ERROR_LONG_PRESS(200),     // Sustained heavy vibration (warning)
        PRIMARY_HEAVY(50),         // Weighty confirmation (saffron buttons)
        SECONDARY_LIGHT(20),       // Subtle tick (secondary buttons)
        GHOST_TICK(15)             // Very light tick (ghost buttons)
    }
    
    /**
     * Get vibrator instance
     */
    @Composable
    fun provideVibrator(): Vibrator? {
        val context = LocalContext.current
        return remember {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vibratorManager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            } catch (e: SecurityException) {
                // Vibration permission denied
                null
            } catch (e: Exception) {
                // Other errors
                null
            }
        }
    }
    
    /**
     * Trigger haptic pattern
     * 
     * @param pattern The haptic pattern to use
     * @param vibrator The vibrator service (optional, will be provided if null)
     */
    fun trigger(pattern: HapticPattern, vibrator: Vibrator? = null) {
        vibrator ?: return
        
        when (pattern) {
            HapticPattern.SUCCESS_DOUBLE_TAP -> {
                // ✨ SENIOR: Double-tap celebration
                // Pattern: [ON 50ms, OFF 30ms, ON 50ms]
                triggerDoubleTap(vibrator)
            }
            
            HapticPattern.ERROR_LONG_PRESS -> {
                // ✨ SENIOR: Long-press warning
                // Pattern: Sustained 200ms heavy vibration
                vibrator.vibrateOneShot(200)
            }
            
            HapticPattern.PRIMARY_HEAVY -> {
                vibrator.vibrateOneShot(50)
            }
            
            HapticPattern.SECONDARY_LIGHT -> {
                vibrator.vibrateOneShot(20)
            }
            
            HapticPattern.GHOST_TICK -> {
                vibrator.vibrateOneShot(15)
            }
        }
    }
    
    /**
     * Trigger success double-tap pattern
     * Two quick pulses to create joyful texture
     */
    private fun triggerDoubleTap(vibrator: Vibrator) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // API 29+: Use predefined effects
            val vibrationEffect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
            vibrator.vibrate(vibrationEffect)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // API 26-28: Use one-shot for double-click effect
            vibrator.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            // Fallback: Manual double-tap simulation
            vibrator.vibrateOneShot(50)
            
            // Second tap after 80ms (50ms on + 30ms off) - use class-level scope
            hapticScope.launch {
                delay(80)
                vibrator.vibrateOneShot(50)
            }
        }
    }
    
    /**
     * Helper extension function
     */
    private fun Vibrator.vibrateOneShot(durationMs: Int) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrate(VibrationEffect.createOneShot(durationMs.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrate(durationMs.toLong())
            }
        } catch (e: SecurityException) {
            // Silently fail - don't interrupt UX
        }
    }
}

/**
 * Extension function for Vibrator with SDK compatibility
 */
fun Vibrator.vibrateCompat(durationMs: Int, amplitude: Int = VibrationEffect.DEFAULT_AMPLITUDE) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrate(VibrationEffect.createOneShot(durationMs.toLong(), amplitude))
        } else {
            @Suppress("DEPRECATION")
            vibrate(durationMs.toLong())
        }
    } catch (e: SecurityException) {
        // Permission denied - silently fail
    }
}
