package com.yourcompany.callercrm

import com.yourcompany.callercrm.core.network.AuthBranchInterceptor
import com.yourcompany.callercrm.core.network.NetworkModule
import com.yourcompany.callercrm.core.network.SessionExpiryInterceptor
import com.yourcompany.callercrm.core.security.SessionStorage
import com.yourcompany.callercrm.core.session.SessionManager
import com.yourcompany.callercrm.domain.model.CallerSession
import com.yourcompany.callercrm.domain.model.SessionState
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionManagerTest {

    private class InMemorySessionStorage(
        private val elapsedProvider: () -> Long,
        private val wallProvider: () -> Long,
    ) : SessionStorage {
        private var session: CallerSession? = null
        private var elapsedAtSync: Long = -1L
        private var serverNowAtSync: Long = 0L
        private var wallOffset: Long = 0L
        private var expiresAt: Long = 0L
        private var logoutReason: String? = null
        private val deviceId = "test-device-uuid-1234"

        override fun getOrCreateDeviceId(): String = deviceId

        override fun saveSession(session: CallerSession) {
            this.session = session
            this.serverNowAtSync = session.serverNowEpochMs
            this.elapsedAtSync = elapsedProvider()
            this.wallOffset = session.serverNowEpochMs - wallProvider()
            this.expiresAt = session.sessionExpiresAtEpochMs
            this.logoutReason = null
        }

        override fun updateServerTimeSync(serverNowEpochMs: Long, sessionExpiresAtEpochMs: Long) {
            this.serverNowAtSync = serverNowEpochMs
            this.elapsedAtSync = elapsedProvider()
            this.wallOffset = serverNowEpochMs - wallProvider()
            this.expiresAt = sessionExpiresAtEpochMs
        }

        override fun readSession(): CallerSession? = session
        override fun getAccessToken(): String? = session?.accessToken
        override fun getBranchCode(): String? = session?.branchCode
        override fun getCallerId(): String? = session?.callerId

        override fun getSyncMarkers(): SessionStorage.SyncMarkers = SessionStorage.SyncMarkers(
            serverNowAtSyncMs = serverNowAtSync,
            elapsedAtSyncMs = elapsedAtSync,
            wallClockOffsetMs = wallOffset,
            sessionExpiresAtEpochMs = expiresAt,
        )

        override fun clearSession(reason: String?) {
            session = null
            elapsedAtSync = -1L
            serverNowAtSync = 0L
            wallOffset = 0L
            expiresAt = 0L
            logoutReason = reason
        }

        override fun consumeLogoutReason(): String? {
            val r = logoutReason
            logoutReason = null
            return r
        }
    }

    private fun sampleSession(serverNowMs: Long, expiresAtMs: Long) = CallerSession(
        accessToken = "jwt-token-xyz",
        userId = "u-1",
        callerId = "c-1",
        branchId = "b-1",
        branchCode = "BR-HQ-01",
        branchName = "Mumbai HQ",
        branchTimezone = "Asia/Kolkata",
        fullName = "Aarav Sharma",
        email = "caller101@callercrm.local",
        employeeId = "EMP-101",
        role = "CALLER",
        serverNowEpochMs = serverNowMs,
        sessionExpiresAtEpochMs = expiresAtMs,
    )

    @Test
    fun `changing device wall clock backwards cannot bypass 06AM session expiry`() {
        var fakeElapsed = 10_000L
        var fakeWall = 1_700_000_000_000L
        val sixHoursMs = 6 * 3_600_000L
        val storage = InMemorySessionStorage({ fakeElapsed }, { fakeWall })

        val manager = SessionManager(
            storage = storage,
            elapsedRealtimeProvider = { fakeElapsed },
            wallClockProvider = { fakeWall },
            autoStartWatcher = false,
        )

        manager.onLoginSuccess(sampleSession(fakeWall, fakeWall + sixHoursMs))
        assertTrue(manager.sessionState.value is SessionState.Authenticated)

        // Attacker rolls device clock back 12 hours and advances uptime by 6h 1m
        fakeWall -= 12 * 3_600_000L
        fakeElapsed += sixHoursMs + 60_000L

        manager.restoreFromStorage()
        val state = manager.sessionState.value
        assertTrue(state is SessionState.Unauthenticated)
        assertNull(storage.readSession())
    }

    @Test
    fun `reboot detection flags server revalidation needed`() {
        var fakeElapsed = 500_000L
        val fakeWall = 1_700_000_000_000L
        val storage = InMemorySessionStorage({ fakeElapsed }, { fakeWall })

        val manager = SessionManager(
            storage = storage,
            elapsedRealtimeProvider = { fakeElapsed },
            wallClockProvider = { fakeWall },
            autoStartWatcher = false,
        )
        manager.onLoginSuccess(sampleSession(fakeWall, fakeWall + 3_600_000L))
        assertFalse(manager.needsServerRevalidationAfterReboot())

        // Simulate device reboot (elapsedRealtime resets below stored marker)
        fakeElapsed = 5_000L
        assertTrue(manager.needsServerRevalidationAfterReboot())
    }

    @Test
    fun `interceptors attach headers and force logout on 401 06AM reset or 403 branch mismatch`() {
        val fakeElapsed = 10_000L
        val fakeWall = 1_700_000_000_000L
        val storage = InMemorySessionStorage({ fakeElapsed }, { fakeWall })
        val manager = SessionManager(
            storage = storage,
            elapsedRealtimeProvider = { fakeElapsed },
            wallClockProvider = { fakeWall },
            autoStartWatcher = false,
        )
        manager.onLoginSuccess(sampleSession(fakeWall, fakeWall + 3_600_000L))

        var capturedAuth: String? = null
        var capturedBranch: String? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(AuthBranchInterceptor(storage))
            .addInterceptor(SessionExpiryInterceptor(manager, NetworkModule.createJson()))
            .addInterceptor { chain ->
                val req = chain.request()
                capturedAuth = req.header("Authorization")
                capturedBranch = req.header("X-Branch-Code")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body(
                        """{"success":false,"code":"SESSION_EXPIRED_06AM","message":"Expired at 06:00 AM"}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                    .build()
            }
            .build()

        client.newCall(Request.Builder().url("http://10.0.2.2:4000/api/v1/auth/session").build()).execute().close()

        assertEquals("Bearer jwt-token-xyz", capturedAuth)
        assertEquals("BR-HQ-01", capturedBranch)
        val state = manager.sessionState.value
        assertTrue(state is SessionState.Unauthenticated)
        assertTrue((state as SessionState.Unauthenticated).notice?.contains("06:00 AM") == true)
    }
}
