package com.example.transapp.config

/**
 * Configuration file for API keys
 * Add your API keys here for each service
 */
object ApiKeys {

    // Default Gemini API Keys (App's free pool)
    val DEFAULT_GEMINI_KEYS = listOf(
        "AIzaSyCR8Ot0lwsNBHBfj2sfMshJcjCewe5xHwQ",
        "AIzaSyBAXSYvvIaqqC4pP3dTBeQjltGZiBp7LwE",
        "AIzaSyCeW0ApTSpZ0vWpjwCAy6-3g86RifquDo8",
        "AIzaSyDIsoP6AvTXmk_ap3t_9DDfGVNB_cosaB0",
        "AIzaSyB2C6NlCoddGd_RJo2DzSgJiwRiF80SdtQ"
    )

    // Default OpenRouter API Keys (App's free pool)
    val DEFAULT_OPENROUTER_KEYS = listOf(
        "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",
        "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",
        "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",
        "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"
    )

    // Google Translate API Key (if using paid version)
    const val GOOGLE_TRANSLATE_KEY = "YOUR_GOOGLE_TRANSLATE_KEY"

    // Key rotation tracking
    private var geminiKeyIndex = 0
    private var openRouterKeyIndex = 0

    /**
     * Get next Gemini API key in rotation
     */
    fun getNextGeminiKey(): String {
        if (DEFAULT_GEMINI_KEYS.isEmpty()) return ""
        val key = DEFAULT_GEMINI_KEYS[geminiKeyIndex]
        geminiKeyIndex = (geminiKeyIndex + 1) % DEFAULT_GEMINI_KEYS.size
        return key
    }

    /**
     * Get next OpenRouter API key in rotation
     */
    fun getNextOpenRouterKey(): String {
        if (DEFAULT_OPENROUTER_KEYS.isEmpty()) return ""
        val key = DEFAULT_OPENROUTER_KEYS[openRouterKeyIndex]
        openRouterKeyIndex = (openRouterKeyIndex + 1) % DEFAULT_OPENROUTER_KEYS.size
        return key
    }

    /**
     * Reset key rotation when encountering rate limits
     */
    fun resetKeyRotation() {
        geminiKeyIndex = 0
        openRouterKeyIndex = 0
    }
}
