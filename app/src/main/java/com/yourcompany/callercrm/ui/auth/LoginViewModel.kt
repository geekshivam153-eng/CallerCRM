package com.yourcompany.callercrm.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yourcompany.callercrm.domain.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val branchCode: String = "BR-HQ-01",
    val identifier: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

class LoginViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onBranchCodeChanged(value: String) {
        _uiState.update { it.copy(branchCode = value.uppercase(), errorMessage = null) }
    }

    fun onIdentifierChanged(value: String) {
        _uiState.update { it.copy(identifier = value, errorMessage = null) }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun togglePasswordVisibility() {
        _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
    }

    fun submitLogin(onAuthenticated: () -> Unit) {
        val current = _uiState.value
        val branch = current.branchCode.trim()
        val id = current.identifier.trim()
        val pass = current.password

        if (branch.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Please select your Branch Code (e.g. BR-HQ-01).") }
            return
        }
        if (id.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Please enter your Employee ID, Email, or Mobile.") }
            return
        }
        if (pass.length < 6) {
            _uiState.update { it.copy(errorMessage = "Password must be at least 6 characters.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = authRepository.login(
                identifier = id,
                password = pass,
                branchCode = branch,
            )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, password = "", errorMessage = null) }
                    onAuthenticated()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Authentication failed",
                        )
                    }
                },
            )
        }
    }

    class Factory(private val authRepository: AuthRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LoginViewModel(authRepository) as T
        }
    }
}
