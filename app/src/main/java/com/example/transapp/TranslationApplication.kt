package com.example.transapp

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.room.Room
import com.example.transapp.data.database.AppDatabase

class TranslationApplication : Application() {

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "translation_service_channel"
        const val NOTIFICATION_CHANNEL_NAME = "Translation Service"
        
        // API Keys mẫu - trong thực tế nên lưu an toàn hơn (như BuildConfig, PropertiesFile, v.v.)
        private const val GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
        private const val OPENROUTER_API_KEY = "YOUR_OPENROUTER_API_KEY"
    }

    // Database instance
    val database by lazy {
        Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "translation_database"
        ).build()
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }
    
    /**
     * Lấy API key cho Gemini AI
     * Trong thực tế, nên lấy từ nguồn an toàn hơn như Gradle properties, KeyStore, v.v.
     */
    fun getGeminiApiKey(): String {
        // Đọc từ SharedPreferences, hoặc trả về giá trị mặc định từ companion object
        val prefs = getSharedPreferences("api_settings", MODE_PRIVATE)
        return prefs.getString("gemini_api_key", GEMINI_API_KEY) ?: GEMINI_API_KEY
    }
    
    /**
     * Lấy API key cho OpenRouter
     * Trong thực tế, nên lấy từ nguồn an toàn hơn như Gradle properties, KeyStore, v.v.
     */
    fun getOpenRouterApiKey(): String {
        // Đọc từ SharedPreferences, hoặc trả về giá trị mặc định từ companion object
        val prefs = getSharedPreferences("api_settings", MODE_PRIVATE)
        return prefs.getString("openrouter_api_key", OPENROUTER_API_KEY) ?: OPENROUTER_API_KEY
    }
    
    /**
     * Lưu API key cho Gemini AI
     */
    fun saveGeminiApiKey(apiKey: String) {
        val prefs = getSharedPreferences("api_settings", MODE_PRIVATE)
        prefs.edit().putString("gemini_api_key", apiKey).apply()
    }
    
    /**
     * Lưu API key cho OpenRouter
     */
    fun saveOpenRouterApiKey(apiKey: String) {
        val prefs = getSharedPreferences("api_settings", MODE_PRIVATE)
        prefs.edit().putString("openrouter_api_key", apiKey).apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                NOTIFICATION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Channel for translation overlay service"
                setShowBadge(false)
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
}
