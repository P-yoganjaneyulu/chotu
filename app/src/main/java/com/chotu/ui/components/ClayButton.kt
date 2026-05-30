package com.chotu.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chotu.ui.foundation.ChotuColors
import com.chotu.ui.foundation.ChotuShape
import com.chotu.ui.foundation.ChotuSpacing
import com.chotu.ui.foundation.ChotuType

/**
 * ClayButton - 3D Claymorphic Button with Haptic Feedback
 * 
 * Implements the "Claymorphism" design language:
 * - 3D-inflated appearance with layered shadows
 * - Press animation with scale physics (1.0 → 0.95)
 * - Haptic feedback on click (texture, not just feedback)
 * - 3 variants: Primary (Saffron), Secondary (MidnightBlue), Ghost
 * 
 * SENIOR DESIGN PRINCIPLE:
 * Haptics add "texture" to interactions. Each button type has unique tactile signature.
 * 
 * Based on UI.md v3.0 specifications
 */

enum class ButtonVariant { 
    Primary,   // Saffron fill, white text, heavy haptic
    Secondary, // MidnightBlue fill, white text, medium haptic
    Ghost      // Transparent fill, Saffron text, light tick
}

@Composable
fun ClayButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    enabled: Boolean = true,
    contentDescription: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = ChotuSpacing.LG, vertical = ChotuSpacing.SM),
    content: @Composable () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    val context = LocalContext.current
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    
    // ✨ SENIOR-LEVEL DETAIL: "Squish" animation with bounce
    // Scale 1.0 → 0.95 down, spring(500, 0.7) up with 1.02 bounce
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed && enabled -> 0.95f
            !enabled -> 0.98f
            else -> 1.0f
        },
        animationSpec = spring(
            stiffness = 500f,
            dampingRatio = 0.7f
        ),
        label = "buttonScale"
    )
    
    // Determine colors based on variant
    val backgroundColor = when (variant) {
        ButtonVariant.Primary -> ChotuColors.CHOTU_SAFFRON
        ButtonVariant.Secondary -> ChotuColors.SURFACE_CLAY
        ButtonVariant.Ghost -> Color.Transparent
    }
    
    val textColor = when (variant) {
        ButtonVariant.Primary -> Color.White
        ButtonVariant.Secondary -> Color.White
        ButtonVariant.Ghost -> ChotuColors.CHOTU_SAFFRON
    }
    
    val hasShadow = when (variant) {
        ButtonVariant.Primary -> true
        ButtonVariant.Secondary -> true
        ButtonVariant.Ghost -> false
    }
    
    val borderColor = when (variant) {
        ButtonVariant.Primary -> Color.Transparent
        ButtonVariant.Secondary -> Color.Transparent
        ButtonVariant.Ghost -> ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.3f)
    }
    
    Box(
        modifier = modifier
            .scale(scale)
            .alpha(if (enabled) 1f else 0.38f)
            .defaultMinSize(minHeight = ChotuSpacing.ButtonMinHeight)
            .clip(ChotuShape.Large)
            .then(
                if (hasShadow && enabled) {
                    Modifier.then(
                        // Shadow Layer 1: Warm saffron glow
                        Modifier.clayShadow(
                            color = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.15f),
                            offsetX = 0.dp,
                            offsetY = 8.dp,
                            blurRadius = 16.dp,
                            shape = ChotuShape.Large
                        )
                    )
                    .then(
                        // Shadow Layer 2: Base shadow
                        Modifier.clayShadow(
                            color = Color.Black.copy(alpha = 0.40f),
                            offsetX = 0.dp,
                            offsetY = 2.dp,
                            blurRadius = 4.dp,
                            shape = ChotuShape.Large
                        )
                    )
                } else {
                    Modifier
                }
            )
            .background(
                color = backgroundColor,
                shape = ChotuShape.Large
            )
            .then(
                // Border for Ghost variant
                if (variant == ButtonVariant.Ghost) {
                    Modifier.border(
                        width = 1.dp,
                        color = borderColor,
                        shape = ChotuShape.Large
                    )
                } else {
                    Modifier
                }
            )
            .then(
                // Inner top highlight (clay effect)
                if (variant != ButtonVariant.Ghost) {
                    Modifier.border(
                        width = 1.dp,
                        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.2f), // Top edge
                                Color.Transparent
                            )
                        ),
                        shape = ChotuShape.Large
                    )
                } else {
                    Modifier
                }
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null // No ripple - clay is matte
            ) {
                // ✨ CRITICAL: Trigger haptic feedback on click
                vibrator?.triggerHaptic(variant)
                onClick()
            }
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * Haptic feedback trigger
 * SENIOR DESIGN PRINCIPLE: Different patterns for different variants
 */
private fun Vibrator.triggerHaptic(variant: ButtonVariant) {
    when (variant) {
        ButtonVariant.Primary -> {
            // Heavy tactile confirmation (50ms)
            triggerHapticPattern(50)
        }
        ButtonVariant.Secondary -> {
            // Medium feedback (40ms)
            triggerHapticPattern(40)
        }
        ButtonVariant.Ghost -> {
            // Light "tick" (20ms)
            triggerHapticPattern(20)
        }
    }
}

/**
 * Trigger haptic pattern with duration
 */
private fun Vibrator.triggerHapticPattern(durationMs: Int) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrate(VibrationEffect.createOneShot(durationMs.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrate(durationMs.toLong())
        }
    } catch (e: SecurityException) {
        // Haptic permission denied - silently fail
        // Don't interrupt user experience
    }
}

/**
 * Helper data class
 */
private data class Quad<T>(
    val first: T,
    val second: T,
    val third: T,
    val fourth: T
)

/**
 * Custom shadow extension function (shared with ClayCard)
 */
private fun Modifier.clayShadow(
    color: Color,
    offsetX: androidx.compose.ui.unit.Dp = 0.dp,
    offsetY: androidx.compose.ui.unit.Dp = 0.dp,
    blurRadius: androidx.compose.ui.unit.Dp = 0.dp,
    shape: androidx.compose.ui.graphics.Shape = ChotuShape.Large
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
 * Icon Button variant - Circular clay button
 */
@Composable
fun ClayIconButton(
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = ChotuSpacing.IconButtonSize,
    contentDescription: String? = null
) {
    ClayButton(
        text = "", // Empty text for icon button
        onClick = onClick,
        modifier = modifier,
        variant = variant,
        enabled = enabled,
        contentPadding = PaddingValues(0.dp),
        contentDescription = contentDescription
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .padding(ChotuSpacing.SM),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
    }
}

@Preview
@Composable
fun ClayButtonPreview() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ChotuColors.SURFACE_VOID)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ClayButton(
            text = "Primary Button",
            onClick = { },
            variant = ButtonVariant.Primary
        )
        
        ClayButton(
            text = "Secondary Button",
            onClick = { },
            variant = ButtonVariant.Secondary
        )
        
        ClayButton(
            text = "Ghost Button",
            onClick = { },
            variant = ButtonVariant.Ghost
        )
        
        ClayButton(
            text = "Disabled Button",
            onClick = { },
            enabled = false
        )
    }
}
