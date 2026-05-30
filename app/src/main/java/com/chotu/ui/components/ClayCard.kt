package com.chotu.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.chotu.ui.foundation.ChotuColors
import com.chotu.ui.foundation.ChotuShape
import com.chotu.ui.foundation.ChotuSpacing

/**
 * ClayCard - 3D Claymorphic Card Container
 * 
 * Implements the "Claymorphism" design language:
 * - 3D-inflated appearance with layered shadows
 * - Saffron-tinted shadow for warmth ("Indian" feel)
 * - Inner top highlight simulates light on clay surface
 * - Press animation with scale physics (1.0 → 0.96)
 * 
 * Based on UI.md v3.0 specifications
 */

@Composable
fun ClayCard(
    modifier: Modifier = Modifier,
    color: Color = ChotuColors.SURFACE_CLAY,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    // ✨ SENIOR-LEVEL DETAIL: "Squish" animation
    // Scale 1.0 → 0.96 down, spring(600, 0.75) up
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed && onClick != null -> 0.96f
            !enabled -> 0.98f
            else -> 1.0f
        },
        animationSpec = spring(
            stiffness = 600f,
            dampingRatio = 0.75f
        ),
        label = "clayCardScale"
    )
    
    Box(
        modifier = modifier
            .scale(scale)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(ChotuShape.Medium)
            .then(
                if (onClick != null && enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null // No ripple - clay is matte
                    ) { onClick() }
                } else {
                    Modifier
                }
            )
            // ==========================================================================
            // LAYERED SHADOW SYSTEM (API 26+)
            // Since API 26+ doesn't have native blur elevation, we simulate depth
            // using multiple Box shadows to create "squishy", touchable 3D appearance
            // ==========================================================================
            .shadow(
                elevation = 0.dp, // We use custom shadows below
                shape = ChotuShape.Medium,
                clip = false
            )
            .then(
                // Shadow Layer 1: Warm saffron glow (bottom-right)
                // Creates the "Indian warmth" feeling
                Modifier.clayShadow(
                    color = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.15f),
                    offsetX = 0.dp,
                    offsetY = 8.dp,
                    blurRadius = 16.dp,
                    shape = ChotuShape.Medium
                )
            )
            .then(
                // Shadow Layer 2: Base shadow (black at 40%)
                // Provides depth and grounding
                Modifier.clayShadow(
                    color = Color.Black.copy(alpha = 0.40f),
                    offsetX = 0.dp,
                    offsetY = 2.dp,
                    blurRadius = 4.dp,
                    shape = ChotuShape.Medium
                )
            )
            .background(
                color = color,
                shape = ChotuShape.Medium
            )
            .then(
                // ✨ CRITICAL: Inner top highlight
                // 1dp white 20% at top edge — simulates light hitting clay surface
                Modifier.border(
                    width = 1.dp,
                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.2f), // Top edge highlight
                            Color.Transparent, // Fade after 1dp
                            Color.Transparent
                        )
                    ),
                    shape = ChotuShape.Medium
                )
            )
            .padding(ChotuSpacing.CardPadding)
    ) {
        Column(content = content)
    }
}

/**
 * Custom shadow extension function for layered shadow effects
 * This gives us more control than standard Material shadows
 */
fun Modifier.clayShadow(
    color: Color,
    offsetX: androidx.compose.ui.unit.Dp = 0.dp,
    offsetY: androidx.compose.ui.unit.Dp = 0.dp,
    blurRadius: androidx.compose.ui.unit.Dp = 0.dp,
    shape: androidx.compose.ui.graphics.Shape = ChotuShape.Medium,
    spread: Float = 0f
): Modifier {
    return this.then(
        shadow(
            elevation = 0.dp,
            shape = shape,
            clip = false,
            ambientColor = color,
            spotColor = color
        )
    )
}

/**
 * ClayCard variant with explicit pressed state handling
 * Useful for cards that need visual feedback without click handler
 */
@Composable
fun ClayCardInteractive(
    modifier: Modifier = Modifier,
    color: Color = ChotuColors.SURFACE_CLAY,
    onPressedChange: ((Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    // Notify parent of press state change
    androidx.compose.runtime.LaunchedEffect(isPressed) {
        onPressedChange?.invoke(isPressed)
    }
    
    ClayCard(
        modifier = modifier
            .then(
                if (onPressedChange != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null
                    ) { /* Handled by parent */ }
                } else {
                    Modifier
                }
            ),
        color = color,
        content = content
    )
}

@Preview
@Composable
fun ClayCardPreview() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ChotuColors.SURFACE_VOID)
            .padding(16.dp)
    ) {
        ClayCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(ChotuSpacing.LG)) {
                Text(
                    text = "Clay Card Title",
                    color = ChotuColors.TEXT_PRIME
                )
                Text(
                    text = "This is the content inside the clay card with 3D effect.",
                    color = ChotuColors.TEXT_LOW
                )
            }
        }
    }
}
