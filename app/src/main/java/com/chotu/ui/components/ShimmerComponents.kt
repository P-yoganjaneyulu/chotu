package com.chotu.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.chotu.ui.foundation.ChotuColors

/**
 * Shimmer loading effect - a skeletal placeholder animation
 * that pulses while content is loading.
 * 
 * Uses native Compose animation - no external dependency required.
 */

// Shimmer colors using Chotu theme
private val ShimmerBase = ChotuColors.SAND.copy(alpha = 0.3f)
private val ShimmerHighlight = ChotuColors.SAND.copy(alpha = 0.6f)

/**
 * Creates a horizontal brush for the shimmer effect
 */
private fun shimmerBrush(): Brush {
    return Brush.linearGradient(
        colors = listOf(ShimmerBase, ShimmerHighlight, ShimmerBase),
        start = Offset.Zero,
        end = Offset(x = 1000f, y = 0f)
    )
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    width: androidx.compose.ui.unit.Dp = 200.dp,
    height: androidx.compose.ui.unit.Dp = 16.dp
) {
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(4.dp))
            .background(shimmerBrush())
    )
}

@Composable
fun ShimmerSessionCard() {
    Column(modifier = Modifier.padding(16.dp)) {
        ShimmerBox(width = 150.dp, height = 20.dp)
        Spacer(modifier = Modifier.height(8.dp))
        ShimmerBox(width = 100.dp, height = 14.dp)
        Spacer(modifier = Modifier.height(4.dp))
        ShimmerBox(width = 80.dp, height = 12.dp)
    }
}

@Composable
fun ShimmerSessionDetailHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            ShimmerBox(width = 120.dp, height = 24.dp)
            Spacer(modifier = Modifier.height(8.dp))
            ShimmerBox(width = 80.dp, height = 14.dp)
        }
        ShimmerBox(width = 60.dp, height = 24.dp)
    }
}

@Composable
fun ShimmerLogLine() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        ShimmerBox(width = 80.dp, height = 12.dp)
        Spacer(modifier = Modifier.width(8.dp))
        ShimmerBox(width = 60.dp, height = 12.dp)
        Spacer(modifier = Modifier.width(8.dp))
        ShimmerBox(width = 150.dp, height = 12.dp)
    }
}

@Composable
fun ShimmerList(count: Int = 3) {
    Column(modifier = Modifier.fillMaxWidth()) {
        repeat(count) {
            ShimmerSessionCard()
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/**
 * Loading indicator with shimmer effect
 */
@Composable
fun ShimmerLoadingIndicator(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerAlpha"
    )
    
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ShimmerBase.copy(alpha = alpha))
    )
}