package com.xunji.wear.data.remote

import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * Official Xunji Open API endpoints (trains.xunjiapp.cn).
 * OkHttp transparently adds Accept-Encoding: gzip and decompresses gzip responses.
 */
interface XunjiApiService {

    @Headers("Content-Type: application/json")
    @POST("api_agent_templates_sync_for_llm_v2")
    suspend fun syncAgentTemplates(
        @Header("Authorization") bearerAuth: String,
        @Body body: JsonObject
    ): Response<JsonObject>

    @Headers("Content-Type: application/json")
    @POST("api_trains_for_llm_v2")
    suspend fun getTrainsByDate(
        @Header("Authorization") bearerAuth: String,
        @Body body: JsonObject
    ): Response<JsonObject>

    @Headers("Content-Type: application/json")
    @POST("api_upsert_trains_for_llm_v2")
    suspend fun upsertTrains(
        @Header("Authorization") bearerAuth: String,
        @Body body: JsonObject
    ): Response<JsonObject>

    companion object {
        const val BASE_URL = "https://trains.xunjiapp.cn/"
    }
}
