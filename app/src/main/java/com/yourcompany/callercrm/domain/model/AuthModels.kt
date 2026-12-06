package com.yourcompany.callercrm.domain.model

data class CallerSession(
    val accessToken: String,
    val userId: String,
    val callerId: String,
    val branchId: String,
    val branchCode: String,
    val branchName: String,
    val branchTimezone: String,
    val fullName: String,
    val email: String,
    val employeeId: String,
    val role: String,
    val serverNowEpochMs: Long,
    val sessionExpiresAtEpochMs: Long
)

sealed interface SessionState {
    data object Checking : SessionState
    data class Unauthenticated(val notice: String? = null) : SessionState
    data class Authenticated(
        val session: CallerSession,
        val remainingMillisUntil06Am: Long
    ) : SessionState
}
