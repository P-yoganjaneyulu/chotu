package com.chotu.ui.foundation

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Visual Architecture Elevation Specifications
 * Based on Material Design 3 with Claymorphism customizations
 */
object ChotuElevation {
    // Card elevations
    val CardResting: Dp = 1.dp
    val CardElevated: Dp = 3.dp
    
    // Interactive components
    val FAB: Dp = 6.dp
    val Button: Dp = 2.dp
    
    // Overlays and modals
    val BottomSheet: Dp = 8.dp
    val BottomPill: Dp = 8.dp
    val Dialog: Dp = 24.dp
    
    // Navigation
    val NavigationDrawer: Dp = 16.dp
    
    // Subtle elevation
    val Subtle: Dp = 2.dp
    val None: Dp = 0.dp
}
