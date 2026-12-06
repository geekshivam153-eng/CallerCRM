package com.yourcompany.callercrm.core.network

import com.yourcompany.callercrm.core.config.ApiConfig
import com.yourcompany.callercrm.core.session.SessionManager
import com.yourcompany.callercrm.data.remote.dto.ApiErrorDto
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.Response

class SessionExpiryInterceptor(
    private val sessionManager: SessionManager,
    private val json: Json,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        val isLoginEndpoint = request.url.encodedPath.endsWith("/auth/login")
        if (!isLoginEndpoint && (response.code == 401 || response.code == 403)) {
            val rawBody = response.peekBody(4096).string()
            val errorDto = runCatching {
                json.decodeFromString<ApiErrorDto>(rawBody)
            }.getOrNull()

            val shouldForceLogout = response.code == 401 ||
                errorDto?.code == ApiConfig.ERROR_CODE_BRANCH_MISMATCH ||
                errorDto?.code == ApiConfig.ERROR_CODE_DEVICE_REVOKED

            if (shouldForceLogout) {
                val reason = when (errorDto?.code) {
                    ApiConfig.ERROR_CODE_SESSION_EXPIRED_06AM ->
                        "Daily 06:00 AM reset enforced by server. Please log in again."
                    ApiConfig.ERROR_CODE_DEVICE_REVOKED ->
                        "This device has been revoked by your Branch/Super Admin."
                    ApiConfig.ERROR_CODE_BRANCH_MISMATCH ->
                        "Branch isolation check failed. Please sign in again."
                    else -> errorDto?.message ?: "Your session has expired. Please log in again."
                }
                sessionManager.expireSession(reason)
            }
        }

        return response
    }
}
