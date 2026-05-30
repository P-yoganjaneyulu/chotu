package com.chotu.ui.foundation

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Chotu Design System - Typography
 * 
 * Based on UI.md v3.0 specifications
 * 
 * Font families are selected at runtime based on user language:
 * - English: Plus Jakarta Sans
 * - Hindi: Noto Sans Devanagari
 * - Telugu: Noto Sans Telugu
 * - Tamil: Noto Sans Tamil
 * 
 * Note: Native scripts (Telugu, Tamil) are taller than Latin.
 * We apply 1.2x line height to prevent clipping on Claymorphic cards.
 */
object ChotuType {
    
    // ==========================================================================
    // FONT FAMILIES
    // ==========================================================================
    
    /** Latin/English font - Plus Jakarta Sans (falls back to system default) */
    val FontFamilyLatin = FontFamily.Default
    
    /** Hindi font - Noto Sans Devanagari (system font) */
    val FontFamilyDevanagari = FontFamily.SansSerif
    
    /** Telugu font - Noto Sans Telugu (system font) */
    val FontFamilyTelugu = FontFamily.SansSerif
    
    /** Tamil font - Noto Sans Tamil (system font) */
    val FontFamilyTamil = FontFamily.SansSerif
    
    /**
     * Check if the language needs extra line height (taller scripts)
     */
    private fun needsExtraLineHeight(languageCode: String): Boolean {
        return languageCode in listOf("te", "ta", "hi")
    }
    
    /**
     * Get the appropriate font family for the user's language
     * 
     * @param languageCode The ISO 639-1 language code ("en", "hi", "te", "ta")
     * @return The appropriate FontFamily for the language
     */
    fun getFontFamilyForLanguage(languageCode: String): FontFamily {
        return when (languageCode.lowercase()) {
            "en" -> FontFamilyLatin
            "hi" -> FontFamilyDevanagari
            "te" -> FontFamilyTelugu
            "ta" -> FontFamilyTamil
            else -> FontFamilyLatin // Default to English
        }
    }
    
    // ==========================================================================
    // BASE TEXT STYLES (without font family)
    // ==========================================================================
    
    private val DisplayBase = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        letterSpacing = (-0.5).sp
    )
    
    private val HeadlineBase = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp
    )
    
    private val TitleBase = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp
    )
    
    private val BodyBase = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp
    )
    
    private val CaptionBase = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp
    )
    
    // ==========================================================================
    // TEXT STYLES WITH INDIAN SCRIPT SUPPORT
    // 
    // Each style comes in two variants:
    // - English (Latin): standard line height
    // - Indian scripts (Hindi/Telugu/Tamil): 1.2x line height to prevent clipping
    // ==========================================================================
    
    /**
     * Display - Large headings, hero text
     * Usage: Main titles, welcome screens
     */
    val Display = DisplayBase.copy(
        fontFamily = FontFamilyLatin,
        lineHeight = 40.sp
    )
    
    /**
     * Display for Hindi (Devanagari) - with extra line height
     */
    val DisplayHindi = DisplayBase.copy(
        fontFamily = FontFamilyDevanagari,
        lineHeight = (40 * 1.2).sp
    )
    
    /**
     * Display for Telugu - with extra line height (tall script)
     */
    val DisplayTelugu = DisplayBase.copy(
        fontFamily = FontFamilyTelugu,
        lineHeight = (40 * 1.2).sp
    )
    
    /**
     * Display for Tamil - with extra line height (tall script)
     */
    val DisplayTamil = DisplayBase.copy(
        fontFamily = FontFamilyTamil,
        lineHeight = (40 * 1.2).sp
    )
    
    /**
     * Headline - Section headers
     * Usage: Screen titles, card headers
     */
    val Headline = HeadlineBase.copy(
        fontFamily = FontFamilyLatin,
        lineHeight = 28.sp
    )
    
    /**
     * Headline for Hindi - with extra line height
     */
    val HeadlineHindi = HeadlineBase.copy(
        fontFamily = FontFamilyDevanagari,
        lineHeight = (28 * 1.2).sp
    )
    
    /**
     * Headline for Telugu - with extra line height
     */
    val HeadlineTelugu = HeadlineBase.copy(
        fontFamily = FontFamilyTelugu,
        lineHeight = (28 * 1.2).sp
    )
    
    /**
     * Headline for Tamil - with extra line height
     */
    val HeadlineTamil = HeadlineBase.copy(
        fontFamily = FontFamilyTamil,
        lineHeight = (28 * 1.2).sp
    )
    
    /**
     * Title - Subheadings
     * Usage: Card titles, section labels
     */
    val Title = TitleBase.copy(
        fontFamily = FontFamilyLatin,
        lineHeight = 24.sp
    )
    
    /**
     * Title for Hindi - with extra line height
     */
    val TitleHindi = TitleBase.copy(
        fontFamily = FontFamilyDevanagari,
        lineHeight = (24 * 1.2).sp
    )
    
    /**
     * Title for Telugu - with extra line height
     */
    val TitleTelugu = TitleBase.copy(
        fontFamily = FontFamilyTelugu,
        lineHeight = (24 * 1.2).sp
    )
    
    /**
     * Title for Tamil - with extra line height
     */
    val TitleTamil = TitleBase.copy(
        fontFamily = FontFamilyTamil,
        lineHeight = (24 * 1.2).sp
    )
    
    /**
     * Body - Primary content text
     * Usage: Paragraphs, descriptions
     */
    val Body = BodyBase.copy(
        fontFamily = FontFamilyLatin,
        lineHeight = 22.sp
    )
    
    /**
     * Body for Hindi - with extra line height
     */
    val BodyHindi = BodyBase.copy(
        fontFamily = FontFamilyDevanagari,
        lineHeight = (22 * 1.2).sp
    )
    
    /**
     * Body for Telugu - with extra line height (critical for Claymorphic cards)
     */
    val BodyTelugu = BodyBase.copy(
        fontFamily = FontFamilyTelugu,
        lineHeight = (22 * 1.2).sp
    )
    
    /**
     * Body for Tamil - with extra line height (critical for Claymorphic cards)
     */
    val BodyTamil = BodyBase.copy(
        fontFamily = FontFamilyTamil,
        lineHeight = (22 * 1.2).sp
    )
    
    /**
     * Caption - Small supporting text
     * Usage: Timestamps, metadata, hints
     */
    val Caption = CaptionBase.copy(
        fontFamily = FontFamilyLatin,
        lineHeight = 16.sp
    )
    
    /**
     * Caption for Hindi - with extra line height
     */
    val CaptionHindi = CaptionBase.copy(
        fontFamily = FontFamilyDevanagari,
        lineHeight = (16 * 1.2).sp
    )
    
    /**
     * Caption for Telugu - with extra line height
     */
    val CaptionTelugu = CaptionBase.copy(
        fontFamily = FontFamilyTelugu,
        lineHeight = (16 * 1.2).sp
    )
    
    /**
     * Caption for Tamil - with extra line height
     */
    val CaptionTamil = CaptionBase.copy(
        fontFamily = FontFamilyTamil,
        lineHeight = (16 * 1.2).sp
    )
    
    // ==========================================================================
    // HELPER FUNCTIONS
    // ==========================================================================
    
    /**
     * Get the appropriate text style based on language
     * This is what ChotuTypographyProvider calls
     */
    fun getDisplayStyle(languageCode: String): TextStyle {
        return when (languageCode.lowercase()) {
            "hi" -> DisplayHindi
            "te" -> DisplayTelugu
            "ta" -> DisplayTamil
            else -> Display
        }
    }
    
    fun getHeadlineStyle(languageCode: String): TextStyle {
        return when (languageCode.lowercase()) {
            "hi" -> HeadlineHindi
            "te" -> HeadlineTelugu
            "ta" -> HeadlineTamil
            else -> Headline
        }
    }
    
    fun getTitleStyle(languageCode: String): TextStyle {
        return when (languageCode.lowercase()) {
            "hi" -> TitleHindi
            "te" -> TitleTelugu
            "ta" -> TitleTamil
            else -> Title
        }
    }
    
    fun getBodyStyle(languageCode: String): TextStyle {
        return when (languageCode.lowercase()) {
            "hi" -> BodyHindi
            "te" -> BodyTelugu
            "ta" -> BodyTamil
            else -> Body
        }
    }
    
    fun getCaptionStyle(languageCode: String): TextStyle {
        return when (languageCode.lowercase()) {
            "hi" -> CaptionHindi
            "te" -> CaptionTelugu
            "ta" -> CaptionTamil
            else -> Caption
        }
    }
    
    /**
     * Create a localized text style with the appropriate font family
     * 
     * @param baseStyle The base text style (Display, Headline, etc.)
     * @param languageCode The user's language code
     * @return A new TextStyle with the appropriate font family and line height
     */
    fun localizeTextStyle(baseStyle: TextStyle, languageCode: String): TextStyle {
        return when (baseStyle) {
            Display -> getDisplayStyle(languageCode)
            Headline -> getHeadlineStyle(languageCode)
            Title -> getTitleStyle(languageCode)
            Body -> getBodyStyle(languageCode)
            Caption -> getCaptionStyle(languageCode)
            else -> baseStyle.copy(fontFamily = getFontFamilyForLanguage(languageCode))
        }
    }
}
