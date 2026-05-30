package com.chotu.ui.foundation

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Chotu Design System - Spacing
 * 
 * Based on UI.md v3.0 specifications
 * All spacing values are in dp for consistent density-independent sizing
 */
object ChotuSpacing {
    
    /** Extra Small: 4dp */
    val XS: Dp = 4.dp
    
    /** Small: 8dp */
    val SM: Dp = 8.dp
    
    /** Medium: 16dp */
    val MD: Dp = 16.dp
    
    /** Large: 24dp */
    val LG: Dp = 24.dp
    
    /** Extra Large: 32dp */
    val XL: Dp = 32.dp
    
    /** Double Extra Large: 48dp */
    val XXL: Dp = 48.dp
    
    // ==========================================================================
    // COMMON SPACING PRESETS
    // ==========================================================================
    
    /** Tight spacing for compact layouts */
    object Tight {
        val Horizontal = XS
        val Vertical = XS
        val BetweenElements = SM
    }
    
    /** Standard spacing for most layouts */
    object Standard {
        val Horizontal = MD
        val Vertical = MD
        val BetweenElements = LG
    }
    
    /** Generous spacing for spacious layouts */
    object Generous {
        val Horizontal = LG
        val Vertical = LG
        val BetweenElements = XL
    }
    
    // ==========================================================================
    // SCREEN-SPECIFIC SPACING
    // ==========================================================================
    
    /** Screen edge padding */
    val ScreenEdgePadding: Dp = MD
    
    /** Card internal padding */
    val CardPadding: Dp = LG
    
    /** Button minimum height */
    val ButtonMinHeight: Dp = 56.dp
    
    /** Icon button size */
    val IconButtonSize: Dp = 48.dp
    
    /** Small icon size */
    val SmallIconSize: Dp = 24.dp
    
    /** Medium icon size */
    val MediumIconSize: Dp = 32.dp
    
    /** Large icon size */
    val LargeIconSize: Dp = 44.dp
}
