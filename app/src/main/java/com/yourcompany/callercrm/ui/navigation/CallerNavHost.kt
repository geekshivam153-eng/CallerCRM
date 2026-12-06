package com.yourcompany.callercrm.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yourcompany.callercrm.di.AppContainer
import com.yourcompany.callercrm.domain.model.SessionState
import com.yourcompany.callercrm.ui.auth.LoginScreen
import com.yourcompany.callercrm.ui.auth.LoginViewModel
import com.yourcompany.callercrm.ui.home.CallerShellScreen
import kotlinx.coroutines.launch

@Composable
fun CallerNavHost(appContainer: AppContainer) {
    val sessionState by appContainer.sessionManager.sessionState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (sessionState is SessionState.Authenticated) {
            appContainer.authRepository.validateSessionWithServer()
        }
    }

    when (val state = sessionState) {
        SessionState.Checking -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is SessionState.Unauthenticated -> {
            val loginViewModel: LoginViewModel = viewModel(
                factory = LoginViewModel.Factory(appContainer.authRepository)
            )
            LoginScreen(
                viewModel = loginViewModel,
                sessionNotice = state.notice
            )
        }
        is SessionState.Authenticated -> {
            CallerShellScreen(
                session = state.session,
                remainingMillisUntil06Am = state.remainingMillisUntil06Am,
                onLogout = {
                    scope.launch {
                        appContainer.authRepository.logout()
                    }
                }
            )
        }
    }
}
