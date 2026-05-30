package com.chotu.util

/**
 * Language detection and mapping utility for Chotu voice engine.
 * Provides consistent language detection across STT and TTS engines.
 * 
 * Supported languages: English (en), Hindi (hi), Telugu (te), Tamil (ta),
 * Malayalam (ml), Kannada (kn), Bengali (bn), Gujarati (gu), Marathi (mr)
 */
object LanguageMapper {

    /**
     * Detects the language of the given text based on script/character analysis.
     * Falls back to English for Latin script text.
     * 
     * @param text The input text to analyze
     * @return ISO 639-1 language code (e.g., "en", "hi", "ta")
     */
    fun detectLanguage(text: String): String {
        if (text.isBlank()) return DEFAULT_LANGUAGE

        return when {
            // Bengali script range (Unicode block: U+0980–U+09FF)
            text.any { it in '\u0980'..'\u09FF' } -> "bn"
            
            // Kannada script range (Unicode block: U+0C80–U+0CFF)
            text.any { it in '\u0C80'..'\u0CFF' } -> "kn"
            
            // Malayalam script range (Unicode block: U+0D00–U+0D7F)
            text.any { it in '\u0D00'..'\u0D7F' } -> "ml"
            
            // Telugu script range (Unicode block: U+0C00–U+0C7F)
            text.any { it in '\u0C00'..'\u0C7F' } -> "te"
            
            // Tamil script range (Unicode block: U+0B80–U+0BFF)
            text.any { it in '\u0B80'..'\u0BFF' } -> "ta"
            
            // Devanagari script range (Hindi, Marathi - Unicode block: U+0900–U+097F)
            text.any { it in '\u0900'..'\u097F' } -> "hi"
            
            // Gujarati script range (Unicode block: U+0A80–U+0AFF)
            text.any { it in '\u0A80'..'\u0AFF' } -> "gu"
            
            // Gurmukhi script range (Punjabi - Unicode block: U+0A00–U+0A7F)
            text.any { it in '\u0A00'..'\u0A7F' } -> "pa"
            
            // Oriya script range (Odia - Unicode block: U+0B00–U+0B7F)
            text.any { it in '\u0B00'..'\u0B7F' } -> "or"
            
            // Chinese characters
            text.any { it in '\u4E00'..'\u9FFF' } -> "zh"
            
            // Japanese Hiragana/Katakana
            text.any { it in '\u3040'..'\u309F' || it in '\u30A0'..'\u30FF' } -> "ja"
            
            // Korean Hangul
            text.any { it in '\uAC00'..'\uD7AF' } -> "ko"
            
            // Arabic script
            text.any { it in '\u0600'..'\u06FF' } -> "ar"
            
            // Russian/Cyrillic
            text.any { it in '\u0400'..'\u04FF' } -> "ru"
            
            // Latin alphabet (English, Spanish, etc.)
            text.matches(Regex(".*[a-zA-Z].*")) -> "en"
            
            else -> DEFAULT_LANGUAGE
        }
    }

    /**
     * Maps language code variations to standard ISO 639-1 codes.
     * Handles both full names and code variants.
     * 
     * @param code The language code to normalize (e.g., "hin", "eng", "hindi")
     * @return Standardized ISO 639-1 code
     */
    fun normalizeCode(code: String): String {
        val lower = code.lowercase().trim()
        return LANGUAGE_ALIASES[lower] ?: lower.take(3)
    }

    /**
     * Maps a language code to Android Locale format.
     * 
     * @param code ISO 639-1 language code
     * @return Android locale string (e.g., "hi-IN", "en-US")
     */
    fun toLocaleCode(code: String): String {
        val normalized = normalizeCode(code)
        return LOCALE_MAP[normalized] ?: DEFAULT_LOCALE
    }

    /**
     * Maps a language code to Sarvam API language format.
     * 
     * @param code ISO 639-1 language code
     * @return Sarvam API language string (e.g., "hi-IN")
     */
    fun toSarvamCode(code: String): String {
        val normalized = normalizeCode(code)
        return SARVAM_MAP[normalized] ?: "en-IN"
    }

    /**
     * Checks if the given text contains any non-Latin script.
     * Useful for determining if local TTS engine is needed.
     * 
     * @param text The text to check
     * @return true if text contains non-Latin script
     */
    fun isNonLatinScript(text: String): Boolean {
        if (text.isBlank()) return false
        val latinPattern = Regex("^[a-zA-Z\\s.,!?]+$")
        return !latinPattern.matches(text)
    }

    /**
     * Gets the list of supported languages.
     * 
     * @return List of supported ISO 639-1 language codes
     */
    fun getSupportedLanguages(): List<String> = SUPPORTED_LANGUAGES

    private const val DEFAULT_LANGUAGE = "en"
    private const val DEFAULT_LOCALE = "en-US"

    // Language code aliases to normalize variations
    private val LANGUAGE_ALIASES = mapOf(
        "english" to "en",
        "eng" to "en",
        "hin" to "hi",
        "hindi" to "hi",
        "tel" to "te",
        "telugu" to "te",
        "tam" to "ta",
        "tamil" to "ta",
        "mal" to "ml",
        "malayalam" to "ml",
        "kan" to "kn",
        "kannada" to "kn",
        "ben" to "bn",
        "bengali" to "bn",
        "guj" to "gu",
        "gujarati" to "gu",
        "mar" to "mr",
        "marathi" to "mr",
        "pan" to "pa",
        "punjabi" to "pa",
        "ori" to "or",
        "odia" to "or",
        "chi" to "zh",
        "chinese" to "zh",
        "jpn" to "ja",
        "japanese" to "ja",
        "kor" to "ko",
        "korean" to "ko",
        "ara" to "ar",
        "arabic" to "ar",
        "rus" to "ru",
        "russian" to "ru"
    )

    // Android locale mapping
    private val LOCALE_MAP = mapOf(
        "hi" to "hi-IN",
        "en" to "en-IN",
        "te" to "te-IN",
        "ta" to "ta-IN",
        "ml" to "ml-IN",
        "kn" to "kn-IN",
        "bn" to "bn-IN",
        "gu" to "gu-IN",
        "mr" to "mr-IN",
        "pa" to "pa-IN",
        "or" to "or-IN",
        "zh" to "zh-CN",
        "ja" to "ja-JP",
        "ko" to "ko-KR",
        "ar" to "ar-SA",
        "ru" to "ru-RU"
    )

    // Sarvam API language mapping
    private val SARVAM_MAP = mapOf(
        "hi" to "hi-IN",
        "en" to "en-IN",
        "te" to "te-IN",
        "ta" to "ta-IN",
        "ml" to "ml-IN",
        "kn" to "kn-IN",
        "bn" to "bn-IN",
        "gu" to "gu-IN",
        "mr" to "mr-IN"
    )

    private val SUPPORTED_LANGUAGES = listOf(
        "en", "hi", "te", "ta", "ml", "kn", "bn", "gu", "mr"
    )
}
