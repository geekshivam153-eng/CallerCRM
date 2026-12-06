package com.yourcompany.callercrm.core.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.yourcompany.callercrm.domain.model.CallerSession
import java.util.UUID

@Suppress("DEPRECATION")
class SecureSessionStorage(private val context: Context) : SessionStorage {

    private val masterKey: MasterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        PREFS_FILE_NAME,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    @SuppressLint("HardwareIds")
    override fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "9774d56d682e549c" }
        val stableId = androidId?.let { "android-$it" } ?: UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, stableId).apply()
        return stableId
    }

    override fun saveSession(session: CallerSession) {
        val elapsedNow = SystemClock.elapsedRealtime()
        val wallNow = System.currentTimeMillis()
        val clockOffset = session.serverNowEpochMs - wallNow

        prefs.edit()
            .putString(KEY_JWT_TOKEN, session.accessToken)
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_CALLER_ID, session.callerId)
            .putString(KEY_BRANCH_ID, session.branchId)
            .putString(KEY_BRANCH_CODE, session.branchCode)
            .putString(KEY_BRANCH_NAME, session.branchName)
            .putString(KEY_BRANCH_TIMEZONE, session.branchTimezone)
            .putString(KEY_FULL_NAME, session.fullName)
            .putString(KEY_EMAIL, session.email)
            .putString(KEY_EMPLOYEE_ID, session.employeeId)
            .putString(KEY_ROLE, session.role)
            .putLong(KEY_SESSION_EXPIRES_AT_MS, session.sessionExpiresAtEpochMs)
            .putLong(KEY_SERVER_NOW_AT_SYNC_MS, session.serverNowEpochMs)
            .putLong(KEY_ELAPSED_AT_SYNC_MS, elapsedNow)
            .putLong(KEY_WALL_CLOCK_OFFSET_MS, clockOffset)
            .remove(KEY_LOGOUT_REASON)
            .apply()
    }

    override fun updateServerTimeSync(serverNowEpochMs: Long, sessionExpiresAtEpochMs: Long) {
        val elapsedNow = SystemClock.elapsedRealtime()
        val wallNow = System.currentTimeMillis()
        prefs.edit()
            .putLong(KEY_SERVER_NOW_AT_SYNC_MS, serverNowEpochMs)
            .putLong(KEY_ELAPSED_AT_SYNC_MS, elapsedNow)
            .putLong(KEY_WALL_CLOCK_OFFSET_MS, serverNowEpochMs - wallNow)
            .putLong(KEY_SESSION_EXPIRES_AT_MS, sessionExpiresAtEpochMs)
            .apply()
    }

    override fun readSession(): CallerSession? {
        val token = prefs.getString(KEY_JWT_TOKEN, null) ?: return null
        val userId = prefs.getString(KEY_USER_ID, null) ?: return null
        val callerId = prefs.getString(KEY_CALLER_ID, null) ?: return null
        val branchId = prefs.getString(KEY_BRANCH_ID, null) ?: return null
        val branchCode = prefs.getString(KEY_BRANCH_CODE, null) ?: return null

        return CallerSession(
            accessToken = token,
            userId = userId,
            callerId = callerId,
            branchId = branchId,
            branchCode = branchCode,
            branchName = prefs.getString(KEY_BRANCH_NAME, "").orEmpty(),
            branchTimezone = prefs.getString(KEY_BRANCH_TIMEZONE, "Asia/Kolkata") ?: "Asia/Kolkata",
            fullName = prefs.getString(KEY_FULL_NAME, "").orEmpty(),
            email = prefs.getString(KEY_EMAIL, "").orEmpty(),
            employeeId = prefs.getString(KEY_EMPLOYEE_ID, "").orEmpty(),
            role = prefs.getString(KEY_ROLE, "CALLER") ?: "CALLER",
            serverNowEpochMs = prefs.getLong(KEY_SERVER_NOW_AT_SYNC_MS, 0L),
            sessionExpiresAtEpochMs = prefs.getLong(KEY_SESSION_EXPIRES_AT_MS, 0L)
        )
    }

    override fun getAccessToken(): String? = prefs.getString(KEY_JWT_TOKEN, null)

    override fun getBranchCode(): String? = prefs.getString(KEY_BRANCH_CODE, null)

    override fun getCallerId(): String? = prefs.getString(KEY_CALLER_ID, null)

    override fun getSyncMarkers(): SessionStorage.SyncMarkers {
        return SessionStorage.SyncMarkers(
            serverNowAtSyncMs = prefs.getLong(KEY_SERVER_NOW_AT_SYNC_MS, 0L),
            elapsedAtSyncMs = prefs.getLong(KEY_ELAPSED_AT_SYNC_MS, -1L),
            wallClockOffsetMs = prefs.getLong(KEY_WALL_CLOCK_OFFSET_MS, 0L),
            sessionExpiresAtEpochMs = prefs.getLong(KEY_SESSION_EXPIRES_AT_MS, 0L)
        )
    }

    override fun clearSession(reason: String?) {
        // Note: Only auth/session keys are cleared; historical Room records remain intact.
        prefs.edit()
            .remove(KEY_JWT_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_CALLER_ID)
            .remove(KEY_BRANCH_ID)
            .remove(KEY_BRANCH_CODE)
            .remove(KEY_BRANCH_NAME)
            .remove(KEY_BRANCH_TIMEZONE)
            .remove(KEY_FULL_NAME)
            .remove(KEY_EMAIL)
            .remove(KEY_EMPLOYEE_ID)
            .remove(KEY_ROLE)
            .remove(KEY_SESSION_EXPIRES_AT_MS)
            .remove(KEY_SERVER_NOW_AT_SYNC_MS)
            .remove(KEY_ELAPSED_AT_SYNC_MS)
            .remove(KEY_WALL_CLOCK_OFFSET_MS)
            .apply {
                if (!reason.isNullOrBlank()) {
                    putString(KEY_LOGOUT_REASON, reason)
                } else {
                    remove(KEY_LOGOUT_REASON)
                }
            }
            .apply()
    }

    override fun consumeLogoutReason(): String? {
        val reason = prefs.getString(KEY_LOGOUT_REASON, null)
        if (reason != null) {
            prefs.edit().remove(KEY_LOGOUT_REASON).apply()
        }
        return reason
    }

    companion object {
        private const val PREFS_FILE_NAME = "caller_crm_secure_session"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_JWT_TOKEN = "jwt_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_CALLER_ID = "caller_id"
        private const val KEY_BRANCH_ID = "branch_id"
        private const val KEY_BRANCH_CODE = "branch_code"
        private const val KEY_BRANCH_NAME = "branch_name"
        private const val KEY_BRANCH_TIMEZONE = "branch_timezone"
        private const val KEY_FULL_NAME = "full_name"
        private const val KEY_EMAIL = "email"
        private const val KEY_EMPLOYEE_ID = "employee_id"
        private const val KEY_ROLE = "role"
        private const val KEY_SESSION_EXPIRES_AT_MS = "session_expires_at_ms"
        private const val KEY_SERVER_NOW_AT_SYNC_MS = "server_now_at_sync_ms"
        private const val KEY_ELAPSED_AT_SYNC_MS = "elapsed_at_sync_ms"
        private const val KEY_WALL_CLOCK_OFFSET_MS = "wall_clock_offset_ms"
        private const val KEY_LOGOUT_REASON = "logout_reason"
    }
}
