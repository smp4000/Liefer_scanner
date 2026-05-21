package com.aralwelle.wareneingang.data

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface ApiService {

    @GET("api.php")
    suspend fun lookup(
        @Query("action") action: String = "lookup",
        @Query("ean")    ean: String
    ): LookupResponse

    @POST("api.php?action=save")
    suspend fun save(@Body request: SaveRequest): SaveResponse

    @GET("api.php")
    suspend fun sendEmail(
        @Query("action")     action: String = "email",
        @Query("session_id") sessionId: String
    ): EmailResponse

    @GET("api.php")
    suspend fun history(
        @Query("action") action: String = "history"
    ): HistoryResponse
}
