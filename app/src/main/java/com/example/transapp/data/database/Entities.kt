package com.example.transapp.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_api_keys")
data class UserApiKey(
    @PrimaryKey val id: Int = 1,
    val geminiApiKey: String = "",
    val openRouterApiKey: String = "",
    val googleTranslateApiKey: String = ""
)

@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    val sourceLanguage: String = "auto", // Tự động phát hiện
    val targetLanguage: String = "vi", // Vietnamese default
    val translationProvider: String = "GOOGLE",
    val selectedModel: String = "",
    val translationMode: String = "FULL_SCREEN",
    val useOfflineTranslation: Boolean = false,
    val useAiTranslation: Boolean = false,
    val overlayOpacity: Float = 0.8f,
    val autoTranslationInterval: Int = 3, // seconds
    val isServiceRunning: Boolean = false
)

@Entity(tableName = "translation_history")
data class TranslationHistory(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val originalText: String,
    val translatedText: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val provider: String,
    val model: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
