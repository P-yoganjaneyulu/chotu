package com.chotu.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.chotu.ui.foundation.*
import com.chotu.voice.PreferencesManager

/**
 * SplashScreen - Chotu Entry Point
 * 
 * Based on UI.md v3.0 specifications:
 * - Full screen CHOTU_TERRACOTTA (#F06A37) background
 * - Chotu logo image (120dp), centered
 * - Soft saffron radial glow behind, blurred 40dp
 * - "Chotu" text below logo (Display style)
 * - Static, no animation, 500ms then fade to next screen
 * 
 * CRITICAL: Uses CHOTU_TERRACOTTA (#F06A37) for brand identity
 */

@Composable
fun SplashScreen(
    preferencesManager: PreferencesManager,
    onComplete: () -> Unit
) {
    var showSplash by remember { mutableStateOf(true) }
    
    // Auto-navigate after 500ms - faster transition
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(500) // 500ms - quick branding moment
        showSplash = false
        kotlinx.coroutines.delay(200) // Wait for fade animation
        onComplete()
    }
    
    // Fade out animation - starts at 1f, animates to 0f
    val alpha by animateFloatAsState(
        targetValue = if (showSplash) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "splashFade"
    )
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ChotuColors.CHOTU_TERRACOTTA)
            .alpha(alpha),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // ==========================================================================
            // CHOTU LOGO (120dp with saffron glow)
            // ==========================================================================
            Box(
                modifier = Modifier
                    .size(160.dp),
                contentAlignment = Alignment.Center
            ) {
                // Saffron radial glow - no blur, full opacity for GPU-friendly effect
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .background(
                            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                colors = listOf(
                                    ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.6f),
                                    ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.0f)
                                )
                            ),
                            shape = ChotuShape.Full
                        )
                )
                
                // Logo icon - placed on top of gradient
                Icon(
                    imageVector = Icons.Filled.Home,
                    contentDescription = "Logo",
                    modifier = Modifier.size(120.dp),
                    tint = ChotuColors.WHITE
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // ==========================================================================
            // APP NAME (Display style, White for contrast on orange)
            // ==========================================================================
            // TODO: Replace with localized string when available
            androidx.compose.material3.Text(
                text = "Chotu",
                style = ChotuTypography.display(),
                color = ChotuColors.WHITE
            )
        }
    }
}

@Preview
@Composable
fun SplashScreenPreview() {
    // Preview requires context - not available in compose preview
    // Use device/emulator to test
}
