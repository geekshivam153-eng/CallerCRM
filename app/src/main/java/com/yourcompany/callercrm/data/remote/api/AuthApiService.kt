package com.yourcompany.callercrm.data.remote.api

import com.yourcompany.callercrm.data.remote.dto.LoginRequestDto
import com.yourcompany.callercrm.data.remote.dto.LoginResponseDto
import com.yourcompany.callercrm.data.remote.dto.LogoutResponseDto
import com.yourcompany.callercrm.data.remote.dto.SessionValidationResponseDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

interface AuthApiService {

    @POST("auth/login")
    suspend fun login(
        @Header("X-Branch-Code") branchCode: String,
        @Body body: LoginRequestDto
    ): LoginResponseDto

    @GET("auth/session")
    suspend fun validateSession(): SessionValidationResponseDto

    @POST("auth/logout")
    suspend fun logout(): LogoutResponseDto
}
