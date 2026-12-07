package com.yourcompany.callercrm.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yourcompany.callercrm.di.AppContainer
import com.yourcompany.callercrm.domain.model.SessionState
import com.yourcompany.callercrm.ui.auth.LoginScreen
import com.yourcompany.callercrm.ui.auth.LoginViewModel
import com.yourcompany.callercrm.ui.auth.WelcomeGreetScreen
import com.yourcompany.callercrm.ui.home.MainDashboardShell
import com.yourcompany.callercrm.ui.theme.CrmGradientBackdrop
import com.yourcompany.callercrm.ui.theme.MintGlow
import kotlinx.coroutines.launch

@Composable
fun CallerNavHost(appContainer: AppContainer) {
    val sessionState by appContainer.sessionManager.sessionState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showWelcomeAfterLogin by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (sessionState is SessionState.Authenticated) {
            appContainer.authRepository.validateSessionWithServer()
        }
    }

    when (val state = sessionState) {
        SessionState.Checking -> {
            CrmGradientBackdrop {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MintGlow)
                }
            }
        }
        is SessionState.Unauthenticated -> {
            val loginViewModel: LoginViewModel = viewModel(
                factory = LoginViewModel.Factory(appContainer.authRepository),
            )
            LoginScreen(
                viewModel = loginViewModel,
                sessionNotice = state.notice,
                onLoginAuthenticated = {
                    showWelcomeAfterLogin = true
                },
            )
        }
        is SessionState.Authenticated -> {
            if (showWelcomeAfterLogin) {
                WelcomeGreetScreen(
                    session = state.session,
                    onEnterDashboard = {
                        showWelcomeAfterLogin = false
                    },
                )
            } else {
                MainDashboardShell(
                    appContainer = appContainer,
                    session = state.session,
                    remainingMillisUntil06Am = state.remainingMillisUntil06Am,
                    onLogout = {
                        showWelcomeAfterLogin = false
                        scope.launch {
                            appContainer.authRepository.logout()
                        }
                    },
                )
            }
        }
    }
}
