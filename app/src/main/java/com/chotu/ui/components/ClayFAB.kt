package com.chotu.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chotu.ui.foundation.ChotuColors
import com.chotu.ui.foundation.ChotuElevation

/**
 * ClayFAB - Floating Action Button with Claymorphism styling
 * Uses 6dp elevation with saffron-tinted shadow for Indian warmth
 */
@Composable
fun ClayFAB(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    containerColor: Color = ChotuColors.CHOTU_SAFFRON,
    contentColor: Color = ChotuColors.WHITE
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(stiffness = 600f, dampingRatio = 0.6f),
        label = "fabScale"
    )
    
    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .shadow(
                elevation = ChotuElevation.FAB,
                shape = CircleShape,
                ambientColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.3f),
                spotColor = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.3f)
            )
            .clip(CircleShape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        containerColor.copy(alpha = 0.95f),
                        containerColor
                    )
                )
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(size * 0.45f)
        )
    }
}

/**
 * Small FAB variant
 */
@Composable
fun ClayFABSmall(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    containerColor: Color = ChotuColors.CHOTU_SAFFRON,
    contentColor: Color = ChotuColors.WHITE
) {
    ClayFAB(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        modifier = modifier,
        size = 40.dp,
        containerColor = containerColor,
        contentColor = contentColor
    )
}
