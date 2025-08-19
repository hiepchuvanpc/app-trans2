package com.example.transapp.utils

/**
 * Phiên bản đơn giản hóa của LanguageUtils
 * Chỉ hỗ trợ các ngôn ngữ hoạt động tốt nhất với OCR
 */
object LanguageUtils2 {
    
    /**
     * Map các mã ngôn ngữ tới tên hiển thị và mã cho các dịch vụ khác nhau
     */
    private val languageCodeMap = mapOf(
        // Tự động phát hiện
        "auto" to mapOf(
            "google" to "auto",
            "mlkit" to "auto",
            "display" to "Tự động"
        ),
        
        // Chỉ giữ lại các ngôn ngữ Latin hoạt động tốt với OCR
        "en" to mapOf(
            "google" to "en",
            "mlkit" to "en",
            "display" to "English"
        ),
        "vi" to mapOf(
            "google" to "vi",
            "mlkit" to "vi",
            "display" to "Tiếng Việt"
        ),
        "fr" to mapOf(
            "google" to "fr",
            "mlkit" to "fr",
            "display" to "Français"
        ),
        "de" to mapOf(
            "google" to "de",
            "mlkit" to "de",
            "display" to "Deutsch"
        ),
        "es" to mapOf(
            "google" to "es",
            "mlkit" to "es",
            "display" to "Español"
        ),
        "it" to mapOf(
            "google" to "it",
            "mlkit" to "it",
            "display" to "Italiano"
        ),
        "nl" to mapOf(
            "google" to "nl",
            "mlkit" to "nl",
            "display" to "Nederlands"
        ),
        "pt" to mapOf(
            "google" to "pt",
            "mlkit" to "pt", 
            "display" to "Português"
        ),
    )
    
    /**
     * Get language code for specific service
     */
    fun getLanguageCode(languageKey: String, service: String): String {
        return languageCodeMap[languageKey]?.get(service) ?: languageKey
    }
    
    /**
     * Get display name for language
     */
    fun getLanguageDisplayName(languageKey: String): String {
        return languageCodeMap[languageKey]?.get("display") ?: languageKey
    }
    
    /**
     * Get all supported languages
     */
    fun getSupportedLanguages(): List<Pair<String, String>> {
        return languageCodeMap.map { (key, value) ->
            key to (value["display"] ?: key)
        }
    }
    
    /**
     * Get all supported languages for source (including auto detect)
     */
    fun getSupportedSourceLanguages(): List<Pair<String, String>> {
        return languageCodeMap.map { (key, value) ->
            key to (value["display"] ?: key)
        }
    }
    
    /**
     * Get all supported languages for target (excluding auto detect)
     */
    fun getSupportedTargetLanguages(): List<Pair<String, String>> {
        return languageCodeMap.filter { it.key != "auto" }.map { (key, value) ->
            key to (value["display"] ?: key)
        }
    }
}
