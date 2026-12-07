package com.yourcompany.callercrm.core.network

import com.yourcompany.callercrm.BuildConfig
import com.yourcompany.callercrm.core.config.ApiConfig
import com.yourcompany.callercrm.core.security.SessionStorage
import com.yourcompany.callercrm.core.session.SessionManager
import com.yourcompany.callercrm.data.remote.api.AuthApiService
import com.yourcompany.callercrm.data.remote.api.CrmApiService
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

object NetworkModule {

    fun createJson(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun createOkHttpClient(
        storage: SessionStorage,
        sessionManager: SessionManager,
        json: Json
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
            redactHeader(ApiConfig.HEADER_AUTHORIZATION)
        }

        return OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(AuthBranchInterceptor(storage))
            .addInterceptor(SessionExpiryInterceptor(sessionManager, json))
            .addInterceptor(logging)
            .build()
    }

    fun createRetrofit(okHttpClient: OkHttpClient, json: Json): Retrofit {
        return Retrofit.Builder()
            .baseUrl(ApiConfig.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    fun createAuthApi(retrofit: Retrofit): AuthApiService =
        retrofit.create(AuthApiService::class.java)

    fun createCrmApi(retrofit: Retrofit): CrmApiService =
        retrofit.create(CrmApiService::class.java)
}
