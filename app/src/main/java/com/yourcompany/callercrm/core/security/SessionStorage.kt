package com.yourcompany.callercrm.core.security

import com.yourcompany.callercrm.domain.model.CallerSession

interface SessionStorage {
    fun getOrCreateDeviceId(): String
    fun saveSession(session: CallerSession)
    fun updateServerTimeSync(serverNowEpochMs: Long, sessionExpiresAtEpochMs: Long)
    fun readSession(): CallerSession?
    fun getAccessToken(): String?
    fun getBranchCode(): String?
    fun getCallerId(): String?
    fun getSyncMarkers(): SyncMarkers
    fun clearSession(reason: String? = null)
    fun consumeLogoutReason(): String?

    data class SyncMarkers(
        val serverNowAtSyncMs: Long,
        val elapsedAtSyncMs: Long,
        val wallClockOffsetMs: Long,
        val sessionExpiresAtEpochMs: Long,
    )
}
