package com.example.transapp.data.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UserApiKeyDao {
    @Query("SELECT * FROM user_api_keys WHERE id = 1")
    fun getUserApiKeys(): Flow<UserApiKey?>
    
    @Query("SELECT * FROM user_api_keys WHERE id = 1")
    suspend fun getUserApiKeysSync(): UserApiKey?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateApiKeys(apiKeys: UserApiKey)
    
    @Update
    suspend fun updateApiKeys(apiKeys: UserApiKey)
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun getSettings(): Flow<AppSettings?>
    
    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun getSettingsSync(): AppSettings?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateSettings(settings: AppSettings)
    
    @Update
    suspend fun updateSettings(settings: AppSettings)
    
    @Query("UPDATE app_settings SET sourceLanguage = :sourceLanguage WHERE id = 1")
    suspend fun updateSourceLanguage(sourceLanguage: String)
    
    @Query("UPDATE app_settings SET targetLanguage = :targetLanguage WHERE id = 1")
    suspend fun updateTargetLanguage(targetLanguage: String)
    
    @Query("UPDATE app_settings SET translationProvider = :provider WHERE id = 1")
    suspend fun updateTranslationProvider(provider: String)
    
    @Query("UPDATE app_settings SET selectedModel = :model WHERE id = 1")
    suspend fun updateSelectedModel(model: String)
    
    @Query("UPDATE app_settings SET translationMode = :mode WHERE id = 1")
    suspend fun updateTranslationMode(mode: String)
    
    @Query("UPDATE app_settings SET useOfflineTranslation = :useOffline WHERE id = 1")
    suspend fun updateUseOfflineTranslation(useOffline: Boolean)
    
    @Query("UPDATE app_settings SET useAiTranslation = :useAi WHERE id = 1")
    suspend fun updateUseAiTranslation(useAi: Boolean)
    
    @Query("UPDATE app_settings SET overlayOpacity = :opacity WHERE id = 1")
    suspend fun updateOverlayOpacity(opacity: Float)
    
    @Query("UPDATE app_settings SET isServiceRunning = :isRunning WHERE id = 1")
    suspend fun updateServiceRunning(isRunning: Boolean)
}

@Dao
interface TranslationHistoryDao {
    @Query("SELECT * FROM translation_history ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentTranslations(limit: Int = 50): Flow<List<TranslationHistory>>
    
    @Insert
    suspend fun insertTranslation(translation: TranslationHistory)
    
    @Query("DELETE FROM translation_history WHERE timestamp < :cutoffTime")
    suspend fun deleteOldTranslations(cutoffTime: Long)
    
    @Query("DELETE FROM translation_history")
    suspend fun clearAllHistory()
}
