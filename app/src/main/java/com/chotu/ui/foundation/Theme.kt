package com.chotu.ui.foundation

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val LocalChotuColors = compositionLocalOf<ChotuColorsProvider> {
    error("No ChotuColors provided! Make sure to wrap your app with ChotuTheme.")
}

val LocalChotuTypography = compositionLocalOf<ChotuTypographyProvider> {
    error("No ChotuTypography provided!")
}

class ChotuColorsProvider(
    val colors: ChotuColors
)

class ChotuTypographyProvider(
    private val baseTypography: ChotuType,
    val currentLanguageCode: String
) {
    fun display(): TextStyle = ChotuType.localizeTextStyle(ChotuType.Display, currentLanguageCode)
    fun headline(): TextStyle = ChotuType.localizeTextStyle(ChotuType.Headline, currentLanguageCode)
    fun title(): TextStyle = ChotuType.localizeTextStyle(ChotuType.Title, currentLanguageCode)
    fun body(): TextStyle = ChotuType.localizeTextStyle(ChotuType.Body, currentLanguageCode)
    fun caption(): TextStyle = ChotuType.localizeTextStyle(ChotuType.Caption, currentLanguageCode)
}

/**
 * Chotu Theme with dark mode support.
 * 
 * @param darkTheme Whether to use dark color scheme. If not provided, follows system setting.
 * @param content Composable content to be themed
 */
@Composable
fun ChotuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = remember { ChotuColorsProvider(ChotuColors) }
    
    val typography = remember("en") {
        ChotuTypographyProvider(ChotuType, "en")
    }
    
    // Light color scheme - original Chotu colors
    val lightColorScheme = remember {
        lightColorScheme(
            primary = ChotuColors.CHOTU_SAFFRON,
            onPrimary = Color.White,
            primaryContainer = ChotuColors.PRIMARY_CONTAINER,
            onPrimaryContainer = ChotuColors.PRIMARY_ON_CONTAINER,
            secondary = ChotuColors.CHOTU_GOLD,
            onSecondary = ChotuColors.DEEP_ESPRESSO,
            secondaryContainer = ChotuColors.SECONDARY_CONTAINER,
            onSecondaryContainer = ChotuColors.DEEP_ESPRESSO,
            tertiary = ChotuColors.CHOTU_GOLD,
            tertiaryContainer = ChotuColors.TERTIARY_CONTAINER,
            background = ChotuColors.CREAM,
            onBackground = ChotuColors.DEEP_ESPRESSO,
            surface = ChotuColors.WHITE,
            onSurface = ChotuColors.DEEP_ESPRESSO,
            surfaceVariant = ChotuColors.SAND,
            onSurfaceVariant = ChotuColors.ESPRESSO,
            error = ChotuColors.STATUS_CORAL,
            onError = Color.White,
            errorContainer = ChotuColors.ERROR_CONTAINER
        )
    }
    
    // Dark color scheme - optimized for dark mode
    val darkColorScheme = remember {
        darkColorScheme(
            primary = ChotuColors.CHOTU_SAFFRON,          // Keep saffron as primary
            onPrimary = Color.White,
            primaryContainer = ChotuColors.CHOTU_SAFFRON.copy(alpha = 0.8f),
            onPrimaryContainer = Color.White,
            secondary = ChotuColors.CHOTU_GOLD,            // Keep gold as secondary
            onSecondary = ChotuColors.DEEP_ESPRESSO,
            secondaryContainer = ChotuColors.ESPRESSO,
            onSecondaryContainer = ChotuColors.SAND,
            tertiary = ChotuColors.CHOTU_GOLD,
            tertiaryContainer = ChotuColors.TERTIARY_CONTAINER,
            background = ChotuColors.DEEP_ESPRESSO,         // Dark background
            onBackground = ChotuColors.CREAM,               // Light text on dark
            surface = ChotuColors.ESPRESSO,                 // Dark surface
            onSurface = ChotuColors.CREAM,                  // Light text
            surfaceVariant = ChotuColors.ESPRESSO.copy(alpha = 0.7f),
            onSurfaceVariant = ChotuColors.SAND,            // Sand text for contrast
            error = ChotuColors.STATUS_CORAL,
            onError = Color.White,
            errorContainer = ChotuColors.ERROR_CONTAINER
        )
    }
    
    // Select color scheme based on theme
    val colorScheme = if (darkTheme) darkColorScheme else lightColorScheme
    
    CompositionLocalProvider(
        LocalChotuColors provides colors,
        LocalChotuTypography provides typography
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = androidx.compose.material3.Typography(
                displayLarge = typography.display(),
                headlineLarge = typography.headline(),
                titleLarge = typography.title(),
                bodyLarge = typography.body(),
                bodyMedium = typography.body().copy(fontSize = 14.sp),
                labelSmall = typography.caption()
            ),
            content = content
        )
    }
}

object ChotuTypography {
    @Composable
    fun display(): TextStyle = LocalChotuTypography.current.display()
    
    @Composable
    fun headline(): TextStyle = LocalChotuTypography.current.headline()
    
    @Composable
    fun title(): TextStyle = LocalChotuTypography.current.title()
    
    @Composable
    fun body(): TextStyle = LocalChotuTypography.current.body()
    
    @Composable
    fun caption(): TextStyle = LocalChotuTypography.current.caption()
}
