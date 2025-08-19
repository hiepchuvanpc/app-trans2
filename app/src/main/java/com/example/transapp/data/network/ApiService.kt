package com.example.transapp.data.network

import retrofit2.Response
import retrofit2.http.*

interface GoogleTranslateApi {
    @POST("language/translate/v2")
    suspend fun translate(
        @Query("key") apiKey: String,
        @Body request: GoogleTranslateRequest
    ): Response<GoogleTranslateResponse>
    
    @GET("language/translate/v2/languages")
    suspend fun getSupportedLanguages(
        @Query("key") apiKey: String,
        @Query("target") target: String = "en"
    ): Response<Any>
}

interface GeminiApi {
    @POST("v1/models/{model}:generateContent")
    suspend fun generateContent(
        @Path("model") model: String,
        @Query("key") apiKey: String,
        @Body request: GeminiRequest
    ): Response<GeminiResponse>
}

interface OpenRouterApi {
    @POST("api/v1/chat/completions")
    suspend fun chatCompletion(
        @Header("Authorization") authorization: String,
        @Header("HTTP-Referer") referer: String = "https://transapp.example.com",
        @Header("X-Title") title: String = "TransApp",
        @Body request: OpenRouterRequest
    ): Response<OpenRouterResponse>
    
    @GET("api/v1/models")
    suspend fun getModels(
        @Header("Authorization") authorization: String
    ): Response<Any>
}
