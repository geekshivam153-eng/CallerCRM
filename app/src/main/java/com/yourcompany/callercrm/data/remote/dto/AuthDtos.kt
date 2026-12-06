package com.yourcompany.callercrm.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LoginRequestDto(
    @SerialName("identifier") val identifier: String,
    @SerialName("password") val password: String,
    @SerialName("branch_code") val branchCode: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String,
    @SerialName("device_model") val deviceModel: String,
    @SerialName("os_version") val osVersion: String,
    @SerialName("app_version") val appVersion: String
)

@Serializable
data class LoginResponseDto(
    @SerialName("success") val success: Boolean,
    @SerialName("data") val data: SessionPayloadDto
)

@Serializable
data class SessionValidationResponseDto(
    @SerialName("success") val success: Boolean,
    @SerialName("data") val data: SessionPayloadDto
)

@Serializable
data class SessionPayloadDto(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("server_now_epoch_ms") val serverNowEpochMs: Long,
    @SerialName("session_expires_at_epoch_ms") val sessionExpiresAtEpochMs: Long,
    @SerialName("user") val user: AuthenticatedUserDto,
    @SerialName("branch") val branch: BranchContextDto
)

@Serializable
data class AuthenticatedUserDto(
    @SerialName("user_id") val userId: String,
    @SerialName("caller_id") val callerId: String,
    @SerialName("employee_id") val employeeId: String = "",
    @SerialName("full_name") val fullName: String,
    @SerialName("email") val email: String = "",
    @SerialName("role") val role: String
)

@Serializable
data class BranchContextDto(
    @SerialName("branch_id") val branchId: String,
    @SerialName("branch_code") val branchCode: String,
    @SerialName("branch_name") val branchName: String,
    @SerialName("timezone") val timezone: String = "Asia/Kolkata"
)

@Serializable
data class LogoutResponseDto(
    @SerialName("success") val success: Boolean,
    @SerialName("message") val message: String = ""
)

@Serializable
data class ApiErrorDto(
    @SerialName("success") val success: Boolean = false,
    @SerialName("code") val code: String? = null,
    @SerialName("message") val message: String = "Request failed"
)
