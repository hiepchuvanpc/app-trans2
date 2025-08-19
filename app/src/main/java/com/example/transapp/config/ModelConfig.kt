package com.example.transapp.config

import com.example.transapp.config.ModelConfig.TranslationProvider

/**
 * File cấu hình cho các mô hình AI.
 * Sử dụng một cấu trúc chung để dễ dàng mở rộng.
 */
object ModelConfig {

    // --- 1. SỬ DỤNG INTERFACE CHUNG ---
    // Một interface chung cho tất cả các mô hình AI
    interface AiModel {
        val name: String // ID nội bộ để sử dụng trong code
        val modelId: String // ID thực tế để gọi API
        val displayName: String // Tên hiển thị cho người dùng
        val provider: TranslationProvider
        val maxTokens: Int
        val isFree: Boolean
        val rateLimit: RateLimit
    }

    data class RateLimit(
        val requestsPerMinute: Int = 0,
        val requestsPerDay: Int = 0,
        val description: String = ""
    )

    // --- 2. CÁC DATA CLASS KẾ THỪA TỪ INTERFACE ---
    // Data class cụ thể cho Gemini
    data class GeminiModel(
        override val name: String,
        override val modelId: String,
        override val displayName: String,
        override val maxTokens: Int = 32768,
        override val isFree: Boolean = true,
        override val rateLimit: RateLimit // Cho phép mỗi model có rate limit riêng
    ) : AiModel {
        override val provider: TranslationProvider = TranslationProvider.GEMINI
    }

    // Data class cụ thể cho OpenRouter
    data class OpenRouterModel(
        override val name: String,
        override val modelId: String,
        override val displayName: String,
        val providerName: String, // Tên nhà cung cấp gốc (OpenAI, DeepSeek, etc.)
        override val maxTokens: Int = 4096,
        val costPer1kTokens: Double = 0.0,
        override val isFree: Boolean = true,
        override val rateLimit: RateLimit // Cho phép mỗi model có rate limit riêng
    ) : AiModel {
        override val provider: TranslationProvider = TranslationProvider.OPENROUTER
    }

    // --- 3. KHAI BÁO DANH SÁCH MÔ HÌNH VÀ TỐI ƯU TRA CỨU BẰNG MAP ---
    private val ALL_MODELS_LIST = listOf(
        // Gemini Models
        GeminiModel(
            "gemini-2.5-flash", 
            "gemini-2.5-flash", 
            "Gemini 2.5 Flash (Miễn phí)", 
            maxTokens = 32768, 
            rateLimit = RateLimit(requestsPerMinute = 60, description = "60 requests per minute")
        ),
        GeminiModel(
            "gemini-2.5-pro", 
            "gemini-2.5-pro", 
            "Gemini 2.5 Pro (Miễn phí)", 
            maxTokens = 32768, 
            rateLimit = RateLimit(requestsPerMinute = 60, description = "60 requests per minute")
        ),
        GeminiModel(
            "gemini-2.0-flash", 
            "gemini-2.0-flash", 
            "Gemini 2.0 Flash (Miễn phí)", 
            maxTokens = 16384, 
            rateLimit = RateLimit(requestsPerMinute = 60, description = "60 requests per minute")
        ),
        GeminiModel(
            "gemini-2.5-flash-lite", 
            "gemini-2.5-flash-lite", 
            "Gemini 2.5 Flash Lite Preview (Miễn phí)", 
            maxTokens = 16384, 
            rateLimit = RateLimit(requestsPerMinute = 60, description = "60 requests per minute")
        ),
        GeminiModel(
            "gemini-2.0-flash-lite", 
            "gemini-2.0-flash-lite", 
            "Gemini 2.0 Flash Lite (Miễn phí)", 
            maxTokens = 16384, 
            rateLimit = RateLimit(requestsPerMinute = 60, description = "60 requests per minute")
        ),

        // OpenRouter Models
        OpenRouterModel(
            "deepseek-chat-v3", 
            "deepseek/deepseek-chat-v3-0324:free", 
            "DeepSeek Chat v3 (Miễn phí)", 
            providerName = "DeepSeek",
            maxTokens = 8192,
            costPer1kTokens = 0.0,
            rateLimit = RateLimit(requestsPerDay = 50, description = "50 requests per day")
        ),
        OpenRouterModel(
            "deepseek-r1-0528", 
            "deepseek/deepseek-r1-0528:free", 
            "DeepSeek R1 0528 (Miễn phí)", 
            providerName = "DeepSeek",
            maxTokens = 32768,
            costPer1kTokens = 0.0,
            rateLimit = RateLimit(requestsPerDay = 50, description = "50 requests per day")
        ),
        OpenRouterModel(
            "gpt-oss-20b", 
            "openai/gpt-oss-20b:free", 
            "GPT OSS 20B (Miễn phí)", 
            providerName = "OpenAI",
            maxTokens = 8192,
            costPer1kTokens = 0.0,
            rateLimit = RateLimit(requestsPerDay = 50, description = "50 requests per day")
        ),
        OpenRouterModel(
            "glm-4.5-air", 
            "z-ai/glm-4.5-air:free", 
            "GLM 4.5 Air (Miễn phí)", 
            providerName = "ZHIPU AI",
            maxTokens = 128000,
            costPer1kTokens = 0.0,
            rateLimit = RateLimit(requestsPerDay = 50, description = "50 requests per day")
        )
    )

    // Sử dụng Map để tra cứu O(1) - nhanh hơn rất nhiều
    private val ALL_MODELS_MAP: Map<String, AiModel> = ALL_MODELS_LIST.associateBy { it.name }

    // --- 4. ENUMS KHÔNG ĐỔI ---
    enum class TranslationProvider(val displayName: String) {
        OFFLINE("Offline (ML Kit)"),
        GOOGLE("Google Translate"),
        GEMINI("Gemini AI"),
        OPENROUTER("OpenRouter AI")
    }

    enum class TranslationMode(val displayName: String) {
        FULL_SCREEN("Toàn màn hình"),
        SELECTION("Vùng chọn"),
        AUTO("Tự động"),
        MANGA("Manga")
    }

    // --- 5. CÁC HÀM GETTER ĐƯỢC CẢI TIẾN ---
    /**
     * Lấy một mô hình bất kỳ bằng tên (ID nội bộ).
     */
    fun getModel(name: String): AiModel? {
        return ALL_MODELS_MAP[name]
    }

    /**
     * Lấy danh sách mô hình cho một nhà cung cấp, có thể lọc theo trạng thái miễn phí.
     */
    fun getModelsForProvider(provider: TranslationProvider, freeOnly: Boolean = false): List<AiModel> {
        return ALL_MODELS_LIST.filter { model ->
            model.provider == provider && (!freeOnly || model.isFree)
        }
    }

    /**
     * Lấy danh sách tên hiển thị của mô hình cho một nhà cung cấp.
     */
    fun getModelDisplayNamesForProvider(provider: TranslationProvider, freeOnly: Boolean = false): List<String> {
        return getModelsForProvider(provider, freeOnly).map { it.displayName }
    }

    /**
     * Hàm tương thích ngược để giữ cho code cũ hoạt động
     * @deprecated Sử dụng getModel() thay thế
     */
    @Deprecated("Sử dụng getModel() thay thế", ReplaceWith("getModel(name) as GeminiModel?"))
    fun getGeminiModel(name: String): GeminiModel? {
        return getModel(name) as? GeminiModel
    }

    /**
     * Hàm tương thích ngược để giữ cho code cũ hoạt động
     * @deprecated Sử dụng getModel() thay thế
     */
    @Deprecated("Sử dụng getModel() thay thế", ReplaceWith("getModel(name) as OpenRouterModel?"))
    fun getOpenRouterModel(name: String): OpenRouterModel? {
        return getModel(name) as? OpenRouterModel
    }

    /**
     * Hàm tương thích ngược để giữ cho code cũ hoạt động
     * @deprecated Sử dụng getModelDisplayNamesForProvider() thay thế
     */
    @Deprecated("Sử dụng getModelDisplayNamesForProvider() thay thế", ReplaceWith("getModelDisplayNamesForProvider(provider)"))
    fun getModelNamesForProvider(provider: TranslationProvider): List<String> {
        return getModelDisplayNamesForProvider(provider)
    }
    
    /**
     * Hàm tương thích ngược để giữ cho code cũ hoạt động
     * @deprecated Sử dụng getModelDisplayNamesForProvider() thay thế
     */
    @Deprecated("Sử dụng getModelDisplayNamesForProvider() thay thế", ReplaceWith("getModelDisplayNamesForProvider(provider, true)"))
    fun getFreeModelNamesForProvider(provider: TranslationProvider): List<String> {
        return getModelDisplayNamesForProvider(provider, true)
    }
}
