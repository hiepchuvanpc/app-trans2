package com.example.transapp.data.network

import com.example.transapp.config.ApiKeys
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object NetworkModule {
    
    private const val GOOGLE_TRANSLATE_BASE_URL = "https://translation.googleapis.com/"
    private const val FREE_GOOGLE_TRANSLATE_BASE_URL = "https://translate.googleapis.com/"
    private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/"
    private const val OPENROUTER_BASE_URL = "https://openrouter.ai/"
    
    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }
    
    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    
    private fun createRetrofit(baseUrl: String): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }
    
    val googleTranslateApi: GoogleTranslateApi by lazy {
        createRetrofit(GOOGLE_TRANSLATE_BASE_URL).create(GoogleTranslateApi::class.java)
    }
    
    val freeGoogleTranslateApi: FreeGoogleTranslateService by lazy {
        createRetrofit(FREE_GOOGLE_TRANSLATE_BASE_URL).create(FreeGoogleTranslateService::class.java)
    }
    
    val geminiApi: GeminiApi by lazy {
        createRetrofit(GEMINI_BASE_URL).create(GeminiApi::class.java)
    }
    
    val openRouterApi: OpenRouterApi by lazy {
        createRetrofit(OPENROUTER_BASE_URL).create(OpenRouterApi::class.java)
    }
}
