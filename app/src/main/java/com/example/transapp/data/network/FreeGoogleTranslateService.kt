package com.example.transapp.data.network

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Free Google Translate API using web scraping approach
 * No API key required, unlimited usage
 */
interface FreeGoogleTranslateService {
    
    @GET("translate_a/single")
    suspend fun translate(
        @Query("client") client: String = "gtx",
        @Query("sl") sourceLanguage: String,
        @Query("tl") targetLanguage: String,
        @Query("dt") dataType: String = "t",
        @Query("q") text: String
    ): Response<List<List<List<String>>>>
}
