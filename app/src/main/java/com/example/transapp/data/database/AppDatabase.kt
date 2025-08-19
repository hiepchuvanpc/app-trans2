package com.example.transapp.data.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [UserApiKey::class, AppSettings::class, TranslationHistory::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userApiKeyDao(): UserApiKeyDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun translationHistoryDao(): TranslationHistoryDao
}
