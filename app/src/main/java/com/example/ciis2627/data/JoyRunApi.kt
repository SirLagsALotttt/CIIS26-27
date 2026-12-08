package com.example.ciis2627.data

import com.example.ciis2627.BuildConfig
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

interface JoyRunApi {
    @POST("routes/generate") suspend fun generateRoutes(@Body request: GenerateRoutesRequest): GenerateRoutesResponse
    @GET("friends") suspend fun getFriends(): List<Friend>
    @POST("sessions") suspend fun createSession(@Body request: CreateSessionRequest): SessionResponse
    @POST("sessions/{id}/start") suspend fun startSession(@Path("id") id: String): SessionResponse
}

object JoyRunNetwork {
    val api: JoyRunApi by lazy {
        Retrofit.Builder().baseUrl(BuildConfig.API_BASE_URL)
            .client(OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build())
            .addConverterFactory(GsonConverterFactory.create()).build().create(JoyRunApi::class.java)
    }
}
