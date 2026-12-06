package com.yourcompany.callercrm.core.session

import android.os.SystemClock
import com.yourcompany.callercrm.core.security.SessionStorage
import com.yourcompany.callercrm.domain.model.CallerSession
import com.yourcompany.callercrm.domain.model.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Enforces the server-controlled daily 06:00 AM session reset.
 *
 * Uses monotonic [SystemClock.elapsedRealtime] anchored to the server's epoch timestamp
 * at login/sync so manually changing the Android device date/time cannot bypass logout.
 */
class SessionManager(
    private val storage: SessionStorage,
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallClockProvider: () -> Long = { System.currentTimeMillis() },
    private val autoStartWatcher: Boolean = true,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var watcherJob: Job? = null

    private val _sessionState = MutableStateFlow<SessionState>(SessionState.Checking)
    val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

    init {
        restoreFromStorage()
    }

    fun restoreFromStorage() {
        val session = storage.readSession()
        if (session == null) {
            _sessionState.value = SessionState.Unauthenticated(storage.consumeLogoutReason())
            stopWatcher()
            return
        }

        val remainingMs = computeRemainingMillisUntilReset()
        if (remainingMs <= 0L) {
            expireSession("Daily 06:00 AM session reset reached. Please sign in again.")
        } else {
            _sessionState.value = SessionState.Authenticated(
                session = session,
                remainingMillisUntil06Am = remainingMs
            )
            if (autoStartWatcher) startWatcher()
        }
    }

    fun onLoginSuccess(session: CallerSession) {
        storage.saveSession(session)
        val remainingMs = (session.sessionExpiresAtEpochMs - session.serverNowEpochMs).coerceAtLeast(0L)
        if (remainingMs <= 0L) {
            expireSession("Session expired at 06:00 AM boundary. Please sign in again.")
            return
        }
        _sessionState.value = SessionState.Authenticated(
            session = session,
            remainingMillisUntil06Am = remainingMs
        )
        if (autoStartWatcher) startWatcher()
    }

    fun onServerSync(serverNowEpochMs: Long, sessionExpiresAtEpochMs: Long) {
        storage.updateServerTimeSync(serverNowEpochMs, sessionExpiresAtEpochMs)
        val current = storage.readSession() ?: return
        val remainingMs = computeRemainingMillisUntilReset()
        if (remainingMs <= 0L) {
            expireSession("Daily 06:00 AM session reset reached. Please sign in again.")
        } else {
            _sessionState.value = SessionState.Authenticated(
                session = current.copy(
                    serverNowEpochMs = serverNowEpochMs,
                    sessionExpiresAtEpochMs = sessionExpiresAtEpochMs
                ),
                remainingMillisUntil06Am = remainingMs
            )
        }
    }

    fun expireSession(reason: String) {
        stopWatcher()
        storage.clearSession(reason)
        _sessionState.value = SessionState.Unauthenticated(reason)
    }

    fun logoutManually() {
        stopWatcher()
        storage.clearSession(null)
        _sessionState.value = SessionState.Unauthenticated(null)
    }

    fun currentEstimatedServerEpochMs(): Long {
        val markers = storage.getSyncMarkers()
        val elapsedNow = elapsedRealtimeProvider()
        return if (markers.serverNowAtSyncMs > 0L &&
            markers.elapsedAtSyncMs >= 0L &&
            elapsedNow >= markers.elapsedAtSyncMs
        ) {
            // Immune to manual device clock changes
            markers.serverNowAtSyncMs + (elapsedNow - markers.elapsedAtSyncMs)
        } else {
            // Fallback after device reboot until next server sync
            wallClockProvider() + markers.wallClockOffsetMs
        }
    }

    fun needsServerRevalidationAfterReboot(): Boolean {
        val markers = storage.getSyncMarkers()
        val elapsedNow = elapsedRealtimeProvider()
        return markers.elapsedAtSyncMs >= 0L && elapsedNow < markers.elapsedAtSyncMs
    }

    fun computeRemainingMillisUntilReset(): Long {
        val markers = storage.getSyncMarkers()
        if (markers.sessionExpiresAtEpochMs <= 0L) return 0L
        return (markers.sessionExpiresAtEpochMs - currentEstimatedServerEpochMs()).coerceAtLeast(0L)
    }

    private fun startWatcher() {
        watcherJob?.cancel()
        watcherJob = scope.launch {
            while (isActive) {
                delay(15_000L)
                val session = storage.readSession()
                if (session == null) {
                    _sessionState.value = SessionState.Unauthenticated(null)
                    break
                }
                val remaining = computeRemainingMillisUntilReset()
                if (remaining <= 0L) {
                    expireSession("Your session automatically ended at 06:00 AM. Please login for today's shift.")
                    break
                } else {
                    _sessionState.value = SessionState.Authenticated(
                        session = session,
                        remainingMillisUntil06Am = remaining
                    )
                }
            }
        }
    }

    private fun stopWatcher() {
        watcherJob?.cancel()
        watcherJob = null
    }
}
