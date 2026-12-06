package com.yourcompany.callercrm.data.repository

import android.os.Build
import com.yourcompany.callercrm.BuildConfig
import com.yourcompany.callercrm.core.security.SessionStorage
import com.yourcompany.callercrm.core.session.SessionManager
import com.yourcompany.callercrm.data.remote.api.AuthApiService
import com.yourcompany.callercrm.data.remote.dto.ApiErrorDto
import com.yourcompany.callercrm.data.remote.dto.LoginRequestDto
import com.yourcompany.callercrm.domain.model.CallerSession
import com.yourcompany.callercrm.domain.repository.AuthRepository
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

class AuthRepositoryImpl(
    private val authApi: AuthApiService,
    private val storage: SessionStorage,
    private val sessionManager: SessionManager,
    private val json: Json
) : AuthRepository {

    override suspend fun login(
        identifier: String,
        password: String,
        branchCode: String
    ): Result<CallerSession> {
        return try {
            val normalizedBranch = branchCode.trim().uppercase()
            val response = authApi.login(
                branchCode = normalizedBranch,
                body = LoginRequestDto(
                    identifier = identifier.trim(),
                    password = password,
                    branchCode = normalizedBranch,
                    deviceId = storage.getOrCreateDeviceId(),
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    deviceModel = Build.MODEL.orEmpty(),
                    osVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                    appVersion = BuildConfig.VERSION_NAME
                )
            )
            val payload = response.data
            val token = payload.accessToken
                ?: return Result.failure(IllegalStateException("Missing access token in login response"))

            val session = CallerSession(
                accessToken = token,
                userId = payload.user.userId,
                callerId = payload.user.callerId,
                branchId = payload.branch.branchId,
                branchCode = payload.branch.branchCode,
                branchName = payload.branch.branchName,
                branchTimezone = payload.branch.timezone,
                fullName = payload.user.fullName,
                email = payload.user.email,
                employeeId = payload.user.employeeId,
                role = payload.user.role,
                serverNowEpochMs = payload.serverNowEpochMs,
                sessionExpiresAtEpochMs = payload.sessionExpiresAtEpochMs
            )

            sessionManager.onLoginSuccess(session)
            Result.success(session)
        } catch (e: HttpException) {
            Result.failure(Exception(parseHttpError(e)))
        } catch (_: IOException) {
            Result.failure(Exception("Network error: Unable to reach server. Check your internet connection."))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Login failed"))
        }
    }

    override suspend fun validateSessionWithServer(): Result<CallerSession> {
        val local = storage.readSession()
            ?: return Result.failure(IllegalStateException("No stored session"))
        return try {
            val response = authApi.validateSession()
            val payload = response.data
            sessionManager.onServerSync(
                serverNowEpochMs = payload.serverNowEpochMs,
                sessionExpiresAtEpochMs = payload.sessionExpiresAtEpochMs
            )
            val updated = local.copy(
                serverNowEpochMs = payload.serverNowEpochMs,
                sessionExpiresAtEpochMs = payload.sessionExpiresAtEpochMs
            )
            Result.success(updated)
        } catch (e: HttpException) {
            Result.failure(Exception(parseHttpError(e)))
        } catch (_: IOException) {
            // Allow offline work while monotonic 06:00 AM guard remains valid (unless rebooted)
            if (sessionManager.needsServerRevalidationAfterReboot()) {
                sessionManager.expireSession("Device rebooted. Please connect and re-verify your session.")
                Result.failure(Exception("Re-verification required after device restart"))
            } else {
                Result.success(local)
            }
        }
    }

    override suspend fun logout() {
        runCatching { authApi.logout() }
        sessionManager.logoutManually()
    }

    private fun parseHttpError(exception: HttpException): String {
        val raw = runCatching { exception.response()?.errorBody()?.string() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            val dto = runCatching { json.decodeFromString<ApiErrorDto>(raw) }.getOrNull()
            val serverMessage = dto?.message
            if (!serverMessage.isNullOrBlank()) return serverMessage
        }
        return "Server error (${exception.code()})"
    }
}
