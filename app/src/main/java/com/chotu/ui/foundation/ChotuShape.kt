package com.chotu.ui.foundation

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Chotu Design System - Shape Definitions
 * 
 * Based on UI.md v3.0 specifications
 * All shapes use rounded corners to match the warm, approachable design language
 */
object ChotuShape {
    
    /**
     * Small: 12dp corner radius
     * Usage: Small chips, tags, compact cards
     */
    val Small = RoundedCornerShape(12.dp)
    
    /**
     * Medium: 28dp corner radius
     * Usage: Cards (default), standard containers
     */
    val Medium = RoundedCornerShape(28.dp)
    
    /**
     * Large: 28dp corner radius
     * Usage: Buttons, sheets, large containers
     */
    val Large = RoundedCornerShape(28.dp)
    
    /**
     * Full: Circle shape
     * Usage: FABs, circular avatars, icon buttons
     */
    val Full = androidx.compose.foundation.shape.CircleShape
    
    // ==========================================================================
    // SPECIALIZED SHAPES
    // ==========================================================================
    
    /**
     * Top corners only rounded (for bottom sheets)
     * Usage: Bottom sheet modals
     */
    val TopOnly = RoundedCornerShape(
        topStart = 28.dp,
        topEnd = 28.dp,
        bottomStart = 0.dp,
        bottomEnd = 0.dp
    )
    
    /**
     * Bottom corners only rounded (for inverted sheets)
     * Usage: Special dropdown panels
     */
    val BottomOnly = RoundedCornerShape(
        topStart = 0.dp,
        topEnd = 0.dp,
        bottomStart = 28.dp,
        bottomEnd = 28.dp
    )
    
    /**
     * Extra small corners for subtle rounding
     * Usage: Divider accents, minimal containers
     */
    val Minimal = RoundedCornerShape(6.dp)
    
    // ==========================================================================
    // COMPONENT-SPECIFIC SHAPES
    // ==========================================================================
    
    /** Shape for ClayButton components */
    val ButtonShape = Large
    
    /** Shape for ClayCard components */
    val CardShape = Medium
    
    /** Shape for GlassSurface containers */
    val SurfaceShape = Medium
    
    /** Shape for input fields */
    val InputFieldShape = RoundedCornerShape(16.dp)
    
    /** Shape for navigation bar */
    val NavigationShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}
