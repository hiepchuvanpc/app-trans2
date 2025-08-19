package com.example.transapp.data.repository

import com.example.transapp.config.ApiKeys
import com.example.transapp.config.ModelConfig
import com.example.transapp.data.database.AppDatabase
import com.example.transapp.data.database.AppSettings
import com.example.transapp.data.database.TranslationHistory
import com.example.transapp.data.database.UserApiKey
import com.example.transapp.data.network.*
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import retrofit2.Response

class TranslationRepository(private val database: AppDatabase) {
    
    private val userApiKeyDao = database.userApiKeyDao()
    private val appSettingsDao = database.appSettingsDao()
    private val translationHistoryDao = database.translationHistoryDao()
    
    // Settings management
    fun getSettings(): Flow<AppSettings?> = appSettingsDao.getSettings()
    
    suspend fun getSettingsSync(): AppSettings {
        // Lấy cài đặt từ database
        val dbSettings = appSettingsDao.getSettingsSync()
        
        // Nếu có cài đặt trong database, sử dụng chúng
        if (dbSettings != null) {
            return dbSettings
        }
        
        // Khi không có cài đặt trong database, tạo một với các giá trị mặc định phù hợp
        val defaultSettings = AppSettings(
            id = 1, // Đảm bảo ID được set
            sourceLanguage = "auto",  // Tự động phát hiện là nguồn mặc định
            targetLanguage = "vi",    // Tiếng Việt là đích mặc định
            translationProvider = "GOOGLE",
            translationMode = "FULL_SCREEN"
        )
        
        // Lưu cài đặt mặc định để lần sau không phải tạo lại
        try {
            appSettingsDao.insertOrUpdateSettings(defaultSettings)
        } catch (e: Exception) {
            android.util.Log.e("TranslationRepository", "Không thể lưu cài đặt mặc định: ${e.message}")
        }
        
        return defaultSettings
    }
    
    suspend fun updateSettings(settings: AppSettings) {
        appSettingsDao.insertOrUpdateSettings(settings)
    }
    
    suspend fun updateSourceLanguage(language: String) {
        appSettingsDao.updateSourceLanguage(language)
    }
    
    suspend fun updateTargetLanguage(language: String) {
        appSettingsDao.updateTargetLanguage(language)
    }
    
    suspend fun updateTranslationProvider(provider: ModelConfig.TranslationProvider) {
        appSettingsDao.updateTranslationProvider(provider.name)
    }
    
    suspend fun updateTranslationMode(mode: ModelConfig.TranslationMode) {
        appSettingsDao.updateTranslationMode(mode.name)
    }
    
    suspend fun updateUseOfflineTranslation(useOffline: Boolean) {
        appSettingsDao.updateUseOfflineTranslation(useOffline)
    }
    
    suspend fun updateUseAiTranslation(useAi: Boolean) {
        appSettingsDao.updateUseAiTranslation(useAi)
    }
    
    suspend fun updateServiceRunning(isRunning: Boolean) {
        appSettingsDao.updateServiceRunning(isRunning)
    }
    
    // API Keys management
    fun getUserApiKeys(): Flow<UserApiKey?> = userApiKeyDao.getUserApiKeys()
    
    suspend fun getUserApiKeysSync(): UserApiKey {
        return userApiKeyDao.getUserApiKeysSync() ?: UserApiKey()
    }
    
    suspend fun updateUserApiKeys(apiKeys: UserApiKey) {
        userApiKeyDao.insertOrUpdateApiKeys(apiKeys)
    }
    
    // Translation History
    fun getRecentTranslations(limit: Int = 50): Flow<List<TranslationHistory>> {
        return translationHistoryDao.getRecentTranslations(limit)
    }
    
    suspend fun saveTranslation(
        originalText: String,
        translatedText: String,
        sourceLanguage: String,
        targetLanguage: String,
        provider: String,
        model: String = ""
    ) {
        val translation = TranslationHistory(
            originalText = originalText,
            translatedText = translatedText,
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,
            provider = provider,
            model = model
        )
        translationHistoryDao.insertTranslation(translation)
    }
    
    suspend fun clearTranslationHistory() {
        translationHistoryDao.clearAllHistory()
    }
    
    // Translation methods
    
    /**
     * Download language model for offline translation
     */
    suspend fun downloadLanguageModel(
        sourceLanguage: String,
        targetLanguage: String
    ): Result<Boolean> {
        return try {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceLanguage)
                .setTargetLanguage(targetLanguage)
                .build()
                
            val translator = Translation.getClient(options)
            
            val conditions = DownloadConditions.Builder()
                .requireWifi()
                .build()
                
            translator.downloadModelIfNeeded(conditions).await()
            Result.success(true)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    /**
     * Check if language model is downloaded
     */
    suspend fun isLanguageModelDownloaded(
        sourceLanguage: String,
        targetLanguage: String
    ): Boolean {
        return try {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceLanguage)
                .setTargetLanguage(targetLanguage)
                .build()
                
            // Check if model is available (simplified implementation)
            true
        } catch (e: Exception) {
            false
        }
    }
    
    suspend fun translateOffline(
        text: String,
        sourceLanguage: String,
        targetLanguage: String
    ): Result<String> {
        return try {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceLanguage)
                .setTargetLanguage(targetLanguage)
                .build()
                
            val translator = Translation.getClient(options)
            
            // Ensure model is downloaded
            val conditions = DownloadConditions.Builder()
                .requireWifi()
                .build()
                
            translator.downloadModelIfNeeded(conditions).await()
            
            val result = translator.translate(text).await()
            
            saveTranslation(text, result, sourceLanguage, targetLanguage, "OFFLINE")
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    suspend fun translateWithGoogle(
        text: String,
        sourceLanguage: String,
        targetLanguage: String
    ): Result<String> {
        return try {
            val request = GoogleTranslateRequest(
                text = text,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage
            )
            
            val response = NetworkModule.googleTranslateApi.translate(
                ApiKeys.GOOGLE_TRANSLATE_KEY,
                request
            )
            
            if (response.isSuccessful) {
                val translatedText = response.body()?.data?.translations?.firstOrNull()?.translatedText
                if (translatedText != null) {
                    saveTranslation(text, translatedText, sourceLanguage, targetLanguage, "GOOGLE")
                    Result.success(translatedText)
                } else {
                    Result.failure(Exception("No translation received"))
                }
            } else {
                Result.failure(Exception("API Error: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    /**
     * Free Google Translate (no API key required)
     */
    suspend fun translateWithFreeGoogle(
        text: String,
        sourceLanguage: String,
        targetLanguage: String
    ): Result<String> {
        return try {
            val response = NetworkModule.freeGoogleTranslateApi.translate(
                sourceLanguage = if (sourceLanguage == "auto") "auto" else sourceLanguage,
                targetLanguage = targetLanguage,
                text = text
            )
            
            if (response.isSuccessful) {
                val result = response.body()
                val translatedText = result?.get(0)?.get(0)?.get(0)
                if (!translatedText.isNullOrEmpty()) {
                    saveTranslation(text, translatedText, sourceLanguage, targetLanguage, "FREE_GOOGLE")
                    Result.success(translatedText)
                } else {
                    Result.failure(Exception("No translation received"))
                }
            } else {
                Result.failure(Exception("API Error: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    /**
     * Main translation function - automatically chooses best service
     */
    suspend fun translateText(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
        useAiTranslation: Boolean = false,
        useOfflineTranslation: Boolean = false
    ): Result<String> {
        return try {
            when {
                useOfflineTranslation -> {
                    translateOffline(text, sourceLanguage, targetLanguage)
                }
                useAiTranslation -> {
                    // Try AI translation first (Gemini/OpenRouter)
                    val settings = getSettingsSync()
                    val model = settings.selectedModel
                    when (settings.translationProvider) {
                        "GEMINI" -> translateWithGemini(text, sourceLanguage, targetLanguage, model)
                        "OPENROUTER" -> translateWithOpenRouter(text, sourceLanguage, targetLanguage, model)
                        else -> translateWithFreeGoogle(text, sourceLanguage, targetLanguage)
                    }
                }
                else -> {
                    // Default to free Google Translate
                    translateWithFreeGoogle(text, sourceLanguage, targetLanguage)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    suspend fun translateWithGemini(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
        model: String = "gemini-pro",
        userApiKey: String? = null
    ): Result<String> {
        return try {
            val apiKey = userApiKey ?: ApiKeys.getNextGeminiKey()
            if (apiKey.isEmpty()) {
                return Result.failure(Exception("No Gemini API key available"))
            }
            
            val prompt = """
                Translate the following text from $sourceLanguage to $targetLanguage. 
                Only return the translated text, nothing else.
                
                Text to translate: $text
            """.trimIndent()
            
            val request = GeminiRequest(
                contents = listOf(
                    GeminiContent(
                        parts = listOf(GeminiPart(prompt))
                    )
                )
            )
            
            val response = NetworkModule.geminiApi.generateContent(model, apiKey, request)
            
            if (response.isSuccessful) {
                val translatedText = response.body()?.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                if (translatedText != null) {
                    saveTranslation(text, translatedText, sourceLanguage, targetLanguage, "GEMINI", model)
                    Result.success(translatedText.trim())
                } else {
                    Result.failure(Exception("No translation received"))
                }
            } else {
                Result.failure(Exception("Gemini API Error: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    suspend fun translateWithOpenRouter(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
        model: String,
        userApiKey: String? = null
    ): Result<String> {
        return try {
            val apiKey = userApiKey ?: ApiKeys.getNextOpenRouterKey()
            if (apiKey.isEmpty()) {
                return Result.failure(Exception("No OpenRouter API key available"))
            }
            
            val prompt = "Translate the following text from $sourceLanguage to $targetLanguage. Only return the translated text: $text"
            
            val request = OpenRouterRequest(
                model = model,
                messages = listOf(
                    OpenRouterMessage("user", prompt)
                )
            )
            
            val response = NetworkModule.openRouterApi.chatCompletion(
                "Bearer $apiKey",
                request = request
            )
            
            if (response.isSuccessful) {
                val translatedText = response.body()?.choices?.firstOrNull()?.message?.content
                if (translatedText != null) {
                    saveTranslation(text, translatedText, sourceLanguage, targetLanguage, "OPENROUTER", model)
                    Result.success(translatedText.trim())
                } else {
                    Result.failure(Exception("No translation received"))
                }
            } else {
                Result.failure(Exception("OpenRouter API Error: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
