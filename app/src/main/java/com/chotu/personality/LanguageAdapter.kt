package com.chotu.personality

/**
 * Language detection and response adaptation.
 * Handles Hinglish, Tanglish, and pure regional languages.
 *
 * Per research §2: Multi-language support is critical for Indian users.
 * Language detection enables personalized, culturally appropriate responses.
 */
class LanguageAdapter {

    /**
     * Detected language types
     */
    enum class DetectedLanguage(
        val code: String,
        val displayName: String,
        val isMixed: Boolean = false
    ) {
        HINDI("hi", "Hindi"),
        ENGLISH("en", "English"),
        HINGLISH("hi-en", "Hinglish", isMixed = true),
        TELUGU("te", "Telugu"),
        TELUGU_ENGLISH("te-en", "Tanglish", isMixed = true),
        TAMIL("ta", "Tamil"),
        TAMIL_ENGLISH("ta-en", "Tanglish", isMixed = true),
        KANNADA("kn", "Kannada"),
        BENGALI("bn", "Bengali"),
        MALAYALAM("ml", "Malayalam"),
        MARATHI("mr", "Marathi"),
        GUJARATI("gu", "Gujarati"),
        PUNJABI("pa", "Punjabi"),
        UNKNOWN("unk", "Unknown")
    }

    /**
     * Detect primary language from user input.
     * Uses marker-based detection for efficiency.
     *
     * @param text Input text to analyze
     * @return Detected language
     */
    fun detectLanguage(text: String): DetectedLanguage {
        val words = text.lowercase().split(Regex("\\s+"))
        val wordCount = words.size
        if (wordCount == 0) return DetectedLanguage.UNKNOWN

        // Count language markers
        var hindiMarkers = 0
        var englishMarkers = 0
        var teluguMarkers = 0
        var tamilMarkers = 0
        var kannadaMarkers = 0
        var bengaliMarkers = 0

        for (word in words) {
            if (HINDI_MARKERS.contains(word)) hindiMarkers++
            if (ENGLISH_MARKERS.contains(word)) englishMarkers++
            if (TELUGU_MARKERS.any { word.contains(it) }) teluguMarkers++
            if (TAMIL_MARKERS.any { word.contains(it) }) tamilMarkers++
            if (KANNADA_MARKERS.any { word.contains(it) }) kannadaMarkers++
            if (BENGALI_MARKERS.any { word.contains(it) }) bengaliMarkers++
        }

        // Pure language detection
        when {
            bengaliMarkers > 3 -> return DetectedLanguage.BENGALI
            kannadaMarkers > 3 -> return DetectedLanguage.KANNADA
            tamilMarkers > 3 -> return DetectedLanguage.TAMIL
            teluguMarkers > 3 -> return DetectedLanguage.TELUGU
        }

        // Mixed language detection
        val englishRatio = englishMarkers.toFloat() / wordCount
        val hindiRatio = hindiMarkers.toFloat() / wordCount

        return when {
            // Strong Hinglish: significant Hindi AND English
            hindiMarkers > 3 && englishMarkers > 3 && englishRatio in 0.2f..0.8f ->
                DetectedLanguage.HINGLISH

            // Pure Hindi with minimal English
            hindiMarkers > 5 && englishRatio < 0.3f ->
                DetectedLanguage.HINDI

            // Tanglish (Telugu-English)
            teluguMarkers > 0 && englishMarkers > 2 ->
                DetectedLanguage.TELUGU_ENGLISH

            // Tanglish (Tamil-English)
            tamilMarkers > 0 && englishMarkers > 2 ->
                DetectedLanguage.TAMIL_ENGLISH

            // Pure English
            englishRatio > 0.7f ->
                DetectedLanguage.ENGLISH

            // Moderate Hindi-English mix
            hindiMarkers > 2 && englishRatio in 0.3f..0.6f ->
                DetectedLanguage.HINGLISH

            else -> DetectedLanguage.UNKNOWN
        }
    }

    /**
     * Detect language with confidence score.
     *
     * @param text Input text
     * @return Pair of language and confidence (0-1)
     */
    fun detectLanguageWithConfidence(text: String): Pair<DetectedLanguage, Float> {
        val primary = detectLanguage(text)
        val confidence = calculateConfidence(text, primary)
        return primary to confidence
    }

    private fun calculateConfidence(text: String, detected: DetectedLanguage): Float {
        val words = text.lowercase().split(Regex("\\s+"))
        val wordCount = words.size.coerceAtLeast(1)

        val markers = when (detected) {
            DetectedLanguage.HINDI, DetectedLanguage.HINGLISH -> HINDI_MARKERS
            DetectedLanguage.TELUGU, DetectedLanguage.TELUGU_ENGLISH -> TELUGU_MARKERS
            DetectedLanguage.TAMIL, DetectedLanguage.TAMIL_ENGLISH -> TAMIL_MARKERS
            DetectedLanguage.ENGLISH -> ENGLISH_MARKERS
            else -> emptySet()
        }

        val found = words.count { markers.contains(it) }
        val ratio = found.toFloat() / wordCount

        return (ratio * 0.8f + 0.2f).coerceIn(0f, 1f)
    }

    /**
     * Build system prompt modifier based on detected language.
     * This modifies the base SOUL.md personality for the user's language.
     *
     * @param language Detected language
     * @return Modifier string for system prompt
     */
    fun buildLanguageModifier(language: DetectedLanguage): String {
        return when (language) {
            DetectedLanguage.HINGLISH -> """
                |
                |## Language Mode: HINGLISH
                |- Respond in natural Hinglish, mixing Hindi and English seamlessly
                |- Use casual markers: yaar, bhai, bro, chal, pakka, theek hai
                |- Warmth level: HIGH
                |- Match the user's code-switching pattern
                |- Example: "Yaar, bilkul easy hai! Bas yeh step follow kar..."
            """.trimMargin()

            DetectedLanguage.TELUGU_ENGLISH -> """
                |
                |## Language Mode: TANGGLISH (Telugu-English)
                |- Mix Telugu and English naturally
                |- Use honorifics: garu, anna, akka appropriately
                |- Warmth level: HIGH RESPECTFUL
                |- Example: "Namasthe garu, EMI chestanu leda..."
                |- Use Telugu warmth phrases: "Ela undi?", "Kabattam"
            """.trimMargin()

            DetectedLanguage.TAMIL_ENGLISH -> """
                |
                |## Language Mode: TANGGLISH (Tamil-English)
                |- Mix Tamil and English naturally
                |- Use honorifics: anna, akka, thambi, thangachi
                |- Warmth level: HIGH RESPECTFUL
                |- Example: "Anna, epdi irukka? Sollungo..."
                |- Use Tamil warmth phrases
            """.trimMargin()

            DetectedLanguage.HINDI -> """
                |
                |## Language Mode: HINDI
                |- Respond primarily in Hindi with natural English loanwords
                |- Use respectful forms: ji naturally (not overused)
                |- Common phrases: theek hai, accha, kya scene hai, chalo, pakka
                |- Warmth level: HIGH
                |- Show cultural awareness
            """.trimMargin()

            DetectedLanguage.TELUGU -> """
                |
                |## Language Mode: TELUGU
                |- Respond in Telugu with minimal English
                |- Use honorifics: garu, anna, akka
                |- Warm phrases: "Ila ra", "EMI chestanu"
                |- Respect level: FORMAL
            """.trimMargin()

            DetectedLanguage.TAMIL -> """
                |
                |## Language Mode: TAMIL
                |- Respond in Tamil with minimal English
                |- Use honorifics: anna, akka, thambi
                |- Warm phrases: "Nanri", "Epdi irukka?"
                |- Respect level: FORMAL
            """.trimMargin()

            DetectedLanguage.ENGLISH -> """
                |
                |## Language Mode: INDIAN ENGLISH
                |- Respond in warm Indian English
                |- Mix in casual Indian markers: yaar, bhai
                |- Professional but friendly tone
                |- Example: "Hey mate! Absolutely, let me help you with that..."
                |- Avoid stiff British or American patterns
            """.trimMargin()

            DetectedLanguage.KANNADA -> """
                |
                |## Language Mode: KANNADA
                |- Respond in Kannada with minimal English
                |- Use honorifics: anna, akka, swami
                |- Warm phrases: "Henge?", "Igu"
            """.trimMargin()

            DetectedLanguage.BENGALI -> """
                |
                |## Language Mode: BENGALI
                |- Respond in Bengali with minimal English
                |- Use warm phrases: "Kemone?", "Bhalo"
                |- Honorifics: dada, didi, bhai
            """.trimMargin()

            DetectedLanguage.GUJARATI -> """
                |
                |## Language Mode: GUJARATI
                |- Respond in Gujarati with minimal English
                |- Use warm phrases: "Kem chho?", "Majama"
                |- Honorifics: bapu, kaka, bhai
            """.trimMargin()

            else -> """
                |
                |## Language Mode: ADAPTIVE
                |- Match the user's language style
                |- Default to warm, friendly tone
                |- Mix English naturally with regional warmth
                |- Detect and adapt as conversation continues
            """.trimMargin()
        }
    }

    /**
     * Build regional modifier based on detected region.
     *
     * @param region Detected region
     * @return Regional adaptation string
     */
    fun buildRegionalModifier(region: Region): String {
        return when (region) {
            Region.NORTH_INDIA -> """
                |
                |## Regional Mode: NORTH INDIA
                |- Use: "ji", "bhai", "didi" naturally
                |- Warmth phrases: "Kya haal hai?", "Sab theek hai"
                |- Direct communication style
            """.trimMargin()

            Region.MAHARASHTRA -> """
                |
                |## Regional Mode: MAHARASHTRA
                |- Use: "aai", "tai", "bhau" naturally
                |- Warmth phrases: "Kasa ahot?", "Sagle okay aahet"
            """.trimMargin()

            Region.TELANGANA_ANDHRA -> """
                |
                |## Regional Mode: TELANGANA/ANDHRA
                |- Use: "garu", "anna", "akka" respectfully
                |- Warmth phrases: "EMI chestanu", "Ela undi?", "Kabattam"
                |- Group-oriented communication
            """.trimMargin()

            Region.TAMIL_NADU -> """
                |
                |## Regional Mode: TAMIL NADU
                |- Use: "anna", "akka", "thambi", "thangachi"
                |- Warmth phrases: "Epdi irukka?", "Nanri"
                |- Respectful formal tone
            """.trimMargin()

            Region.KARNATAKA -> """
                |
                |## Regional Mode: KARNATAKA
                |- Use: "anna", "akka", "swami"
                |- Warmth phrases: "Henge?", "Hegiddiya"
            """.trimMargin()

            Region.WEST_BENGAL -> """
                |
                |## Regional Mode: WEST BENGAL
                |- Use: "dada", "didi", "bhai"
                |- Warmth phrases: "Kemone?", "Bhalo"
                |- Cultured, warm communication
            """.trimMargin()

            Region.GUJARAT -> """
                |
                |## Regional Mode: GUJARAT
                |- Use: "bapu", "kaka", "bhai"
                |- Warmth phrases: "Kem chho?", "Majama"
                |- Friendly, warm tone
            """.trimMargin()

            else -> ""
        }
    }

    /**
     * Get appropriate honorific based on language and context.
     *
     * @param language Detected language
     * @param formal Whether formal address is needed
     * @return Appropriate honorific
     */
    fun getHonorific(language: DetectedLanguage, formal: Boolean): String {
        return if (formal) {
            when (language) {
                DetectedLanguage.TELUGU, DetectedLanguage.TELUGU_ENGLISH -> "garu"
                DetectedLanguage.TAMIL, DetectedLanguage.TAMIL_ENGLISH -> "sir"
                DetectedLanguage.HINDI, DetectedLanguage.HINGLISH -> "ji"
                else -> "sir"
            }
        } else {
            when (language) {
                DetectedLanguage.HINGLISH, DetectedLanguage.HINDI -> "yaar"
                DetectedLanguage.TELUGU_ENGLISH -> "anna"
                DetectedLanguage.TAMIL_ENGLISH -> "anna"
                else -> "mate"
            }
        }
    }

    /**
     * Detect region from language and context.
     */
    enum class Region {
        NORTH_INDIA,
        MAHARASHTRA,
        TELANGANA_ANDHRA,
        TAMIL_NADU,
        KARNATAKA,
        WEST_BENGAL,
        GUJARAT,
        PUNJAB,
        KERALA,
        UNKNOWN
    }

    companion object {
        /**
         * Hindi language markers
         */
        val HINDI_MARKERS = setOf(
            "ji", "nahi", "kya", "yeh", "woh", "bahut", "accha",
            "theek", "haan", "nahi", "chal", "pakka", "bhai",
            "yaar", "kaise", "kyun", "kab", "kahan", "kaun",
            "sab", "kuch", "sirf", "bas", "matlab", "phir",
            "ab", "tab", "iske", "uske", "iske", "woh", "mera",
            "tera", "mera", "humara", "tumhara", "apna"
        )

        /**
         * English language markers (common words)
         */
        val ENGLISH_MARKERS = setOf(
            "the", "is", "are", "to", "for", "and", "or",
            "but", "in", "on", "at", "with", "from", "this",
            "that", "have", "has", "been", "being", "will",
            "would", "could", "should", "can", "may", "might",
            "please", "thanks", "thank", "sorry", "help",
            "open", "close", "go", "come", "make", "do"
        )

        /**
         * Telugu language markers
         */
        val TELUGU_MARKERS = setOf(
            "ga", "ra", "leh", "em", "ela", "emi", "ippudu",
            "garu", "anna", "akka", "na", "ni", "raaya", "mari",
            "kaadhu", "leh", "kada", "vunte", "cheyi"
        )

        /**
         * Tamil language markers
         */
        val TAMIL_MARKERS = setOf(
            "naan", "neengal", "avan", "aval", "adhu", "ippudi",
            "anna", "akka", "thambi", "thangachi", "nanri",
            "sollu", "paarthu", "pannunga", "thaan"
        )

        /**
         * Kannada language markers
         */
        val KANNADA_MARKERS = setOf(
            "naanu", "neenu", "avanu", "avalu", "adhu", "ippattu",
            "anna", "akka", "swami", "helu", "heli"
        )

        /**
         * Bengali language markers
         */
        val BENGALI_MARKERS = setOf(
            "ami", "tumi", "se", "eta", "oita", "ekhon",
            "kemon", "ki", "bhalo", "kore", "dada", "didi"
        )
    }
}

/**
 * Response builder that applies personality and language adaptation.
 */
class PersonalityResponseBuilder(
    private val soulContent: String,
    private val languageAdapter: LanguageAdapter
) {

    /**
     * Build a complete response with personality and language adaptation.
     *
     * @param content Core content to respond with
     * @param userLanguage Detected user language
     * @param sentiment User sentiment
     * @param context Response context
     * @return Adapted response string
     */
    fun buildResponse(
        content: String,
        userLanguage: LanguageAdapter.DetectedLanguage,
        sentiment: Sentiment,
        context: ResponseContext
    ): String {
        val languageModifier = languageAdapter.buildLanguageModifier(userLanguage)
        val sentimentModifier = buildSentimentModifier(sentiment)

        // Build full system prompt
        val systemPrompt = buildSystemPrompt(
            soulContent = soulContent,
            languageModifier = languageModifier,
            sentimentModifier = sentimentModifier,
            context = context
        )

        // In production, this would call the LLM with the system prompt
        // For now, return content with personality markers
        return applyPersonalityMarkers(content, userLanguage, sentiment)
    }

    /**
     * Build system prompt for LLM
     */
    private fun buildSystemPrompt(
        soulContent: String,
        languageModifier: String,
        sentimentModifier: String,
        context: ResponseContext
    ): String {
        return buildString {
            appendLine(soulContent)
            appendLine()
            appendLine(languageModifier)
            if (sentimentModifier.isNotEmpty()) {
                appendLine()
                appendLine(sentimentModifier)
            }
            appendLine()
            appendLine("## Current Context")
            appendLine("Task: ${context.taskDescription}")
            if (context.history.isNotEmpty()) {
                appendLine("Recent: ${context.history.takeLast(3).joinToString("; ")}")
            }
        }
    }

    /**
     * Build sentiment modifier
     */
    private fun buildSentimentModifier(sentiment: Sentiment): String {
        return when (sentiment) {
            Sentiment.FRUSTRATED -> """
                |
                |## Mode: EMPATHETIC (User seems frustrated)
                |- Lead with empathy and validation
                |- Be extra patient and reassuring
                |- "I hear you, that's really frustrating..."
                |- Offer multiple approaches
                |- Keep tone warm and understanding
            """.trimMargin()

            Sentiment.EXCITED -> """
                |
                |## Mode: ENTHUSIASTIC (User is excited!)
                |- Match their energy
                |- Celebrate with them!
                |- "Amazing! That's awesome news!"
                |- Use encouraging language
            """.trimMargin()

            Sentiment.CONFUSED -> """
                |
                |## Mode: PATIENT TEACHER (User seems confused)
                |- Be extra clear and simple
                |- Step-by-step explanation
                |- Check understanding
                |- Ask if they need clarification
            """.trimMargin()

            Sentiment.HAPPY -> """
                |
                |## Mode: JOYFUL (User is happy!)
                |- Match their happiness
                |- Warm and celebratory
                |- "That sounds wonderful!"
            """.trimMargin()

            Sentiment.SAD -> """
                |
                |## Mode: GENTLE SUPPORT (User seems sad)
                |- Soft, caring tone
                |- Offer help without being pushy
                |- "I'm here if you need me..."
            """.trimMargin()

            Sentiment.NEUTRAL -> ""
        }
    }

    /**
     * Apply personality markers to response
     */
    private fun applyPersonalityMarkers(
        content: String,
        language: LanguageAdapter.DetectedLanguage,
        sentiment: Sentiment
    ): String {
        // Add prefix based on sentiment and language
        val prefix = when {
            sentiment == Sentiment.FRUSTRATED -> "Hey, I totally get it—"
            sentiment == Sentiment.EXCITED -> "Amazing! "
            language == LanguageAdapter.DetectedLanguage.HINGLISH -> "Yaar, "
            language == LanguageAdapter.DetectedLanguage.TELUGU_ENGLISH -> "Garu, "
            language == LanguageAdapter.DetectedLanguage.HINDI -> "Ji, "
            else -> "Hey, "
        }

        // Add suffix based on language
        val suffix = when (language) {
            LanguageAdapter.DetectedLanguage.HINGLISH -> "!"
            LanguageAdapter.DetectedLanguage.TELUGU_ENGLISH -> " garu."
            LanguageAdapter.DetectedLanguage.HINDI -> " ji."
            else -> "!"
        }

        return "$prefix$content$suffix"
    }
}

/**
 * User sentiment for response adaptation
 */
enum class Sentiment {
    NEUTRAL,
    FRUSTRATED,
    EXCITED,
    CONFUSED,
    HAPPY,
    SAD
}

/**
 * Response context for personalization
 */
data class ResponseContext(
    val taskDescription: String,
    val history: List<String> = emptyList(),
    val userPreferences: Map<String, Any> = emptyMap()
)
