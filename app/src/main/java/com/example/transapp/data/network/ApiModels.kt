package com.example.transapp.data.network

import com.google.gson.annotations.SerializedName

// Google Translate API
data class GoogleTranslateRequest(
    @SerializedName("q") val text: String,
    @SerializedName("source") val sourceLanguage: String,
    @SerializedName("target") val targetLanguage: String,
    @SerializedName("format") val format: String = "text"
)

data class GoogleTranslateResponse(
    @SerializedName("data") val data: GoogleTranslateData
)

data class GoogleTranslateData(
    @SerializedName("translations") val translations: List<GoogleTranslation>
)

data class GoogleTranslation(
    @SerializedName("translatedText") val translatedText: String,
    @SerializedName("detectedSourceLanguage") val detectedSourceLanguage: String?
)

// Gemini API
data class GeminiRequest(
    @SerializedName("contents") val contents: List<GeminiContent>,
    @SerializedName("generationConfig") val generationConfig: GeminiGenerationConfig? = null
)

data class GeminiContent(
    @SerializedName("parts") val parts: List<GeminiPart>
)

data class GeminiPart(
    @SerializedName("text") val text: String
)

data class GeminiGenerationConfig(
    @SerializedName("temperature") val temperature: Float = 0.3f,
    @SerializedName("topK") val topK: Int = 1,
    @SerializedName("topP") val topP: Float = 1.0f,
    @SerializedName("maxOutputTokens") val maxOutputTokens: Int = 2048
)

data class GeminiResponse(
    @SerializedName("candidates") val candidates: List<GeminiCandidate>
)

data class GeminiCandidate(
    @SerializedName("content") val content: GeminiContent,
    @SerializedName("finishReason") val finishReason: String?
)

// OpenRouter API
data class OpenRouterRequest(
    @SerializedName("model") val model: String,
    @SerializedName("messages") val messages: List<OpenRouterMessage>,
    @SerializedName("temperature") val temperature: Float = 0.3f,
    @SerializedName("max_tokens") val maxTokens: Int = 1000
)

data class OpenRouterMessage(
    @SerializedName("role") val role: String, // "user", "assistant", "system"
    @SerializedName("content") val content: String
)

data class OpenRouterResponse(
    @SerializedName("choices") val choices: List<OpenRouterChoice>,
    @SerializedName("error") val error: OpenRouterError?
)

data class OpenRouterChoice(
    @SerializedName("message") val message: OpenRouterMessage,
    @SerializedName("finish_reason") val finishReason: String?
)

data class OpenRouterError(
    @SerializedName("message") val message: String,
    @SerializedName("type") val type: String,
    @SerializedName("code") val code: String?
)

// Common error response
data class ApiErrorResponse(
    val error: String,
    val message: String,
    val code: Int = 0
)
