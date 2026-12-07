package com.yourcompany.callercrm.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourcompany.callercrm.ui.theme.AmberWarning
import com.yourcompany.callercrm.ui.theme.CallerCRMTheme
import com.yourcompany.callercrm.ui.theme.CallerCrmBrandLogo
import com.yourcompany.callercrm.ui.theme.CoralError
import com.yourcompany.callercrm.ui.theme.CrmGlassCard
import com.yourcompany.callercrm.ui.theme.CrmGradientBackdrop
import com.yourcompany.callercrm.ui.theme.GlassBorder
import com.yourcompany.callercrm.ui.theme.InputBorder
import com.yourcompany.callercrm.ui.theme.InputSurface
import com.yourcompany.callercrm.ui.theme.MintGlow
import com.yourcompany.callercrm.ui.theme.MintGlowButton
import com.yourcompany.callercrm.ui.theme.NavyMid
import com.yourcompany.callercrm.ui.theme.TextMuted
import com.yourcompany.callercrm.ui.theme.TextPrimary
import com.yourcompany.callercrm.ui.theme.TextSecondary

@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    sessionNotice: String?,
    onLoginAuthenticated: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LoginScreenContent(
        uiState = uiState,
        sessionNotice = sessionNotice,
        onBranchCodeChanged = viewModel::onBranchCodeChanged,
        onIdentifierChanged = viewModel::onIdentifierChanged,
        onPasswordChanged = viewModel::onPasswordChanged,
        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
        onSubmit = { viewModel.submitLogin(onLoginAuthenticated) },
    )
}

@Composable
fun LoginScreenContent(
    uiState: LoginUiState,
    sessionNotice: String?,
    onBranchCodeChanged: (String) -> Unit,
    onIdentifierChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmit: () -> Unit,
) {
    var showBranchDialog by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = InputSurface,
        unfocusedContainerColor = InputSurface,
        disabledContainerColor = InputSurface,
        focusedBorderColor = MintGlow,
        unfocusedBorderColor = InputBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = MintGlow,
        focusedPlaceholderColor = TextMuted,
        unfocusedPlaceholderColor = TextMuted,
    )

    CrmGradientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CallerCrmBrandLogo()

                Spacer(modifier = Modifier.height(34.dp))

                Text(
                    text = "Welcome Back",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Please sign in to continue",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Subtle branch context chip (defaults to BR-HQ-01, editable for multi-tenant isolation)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0x33163D52),
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.clickable { showBranchDialog = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Apartment,
                            contentDescription = null,
                            tint = MintGlow,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Branch: ${uiState.branchCode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                        )
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Change branch",
                            tint = TextSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                if (!sessionNotice.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    CrmGlassCard(
                        borderColor = AmberWarning.copy(alpha = 0.6f),
                        containerColor = Color(0x33F59E0B),
                        cornerRadius = 16.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = AmberWarning,
                            )
                            Text(
                                text = sessionNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(26.dp))

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Employee ID",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                    )
                    OutlinedTextField(
                        value = uiState.identifier,
                        onValueChange = onIdentifierChanged,
                        placeholder = { Text("e.g. EMP-101") },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = TextSecondary,
                            )
                        },
                        singleLine = true,
                        enabled = !uiState.isLoading,
                        shape = RoundedCornerShape(28.dp),
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Password",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                    )
                    OutlinedTextField(
                        value = uiState.password,
                        onValueChange = onPasswordChanged,
                        placeholder = { Text("••••••••") },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onTogglePasswordVisibility) {
                                    Icon(
                                        imageVector = if (uiState.isPasswordVisible) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = "Toggle password visibility",
                                        tint = TextSecondary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.padding(end = 14.dp),
                                )
                            }
                        },
                        visualTransformation = if (uiState.isPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        singleLine = true,
                        enabled = !uiState.isLoading,
                        shape = RoundedCornerShape(28.dp),
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (!uiState.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    CrmGlassCard(
                        borderColor = CoralError.copy(alpha = 0.7f),
                        containerColor = Color(0x33F43F5E),
                        cornerRadius = 16.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = CoralError,
                            )
                            Text(
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                MintGlowButton(
                    text = "Sign In",
                    onClick = onSubmit,
                    isLoading = uiState.isLoading,
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "Forgot Password?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { showForgotDialog = true },
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Version 1.0",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
            )
        }
    }

    if (showBranchDialog) {
        var draftBranch by remember(uiState.branchCode) { mutableStateOf(uiState.branchCode) }
        AlertDialog(
            onDismissRequest = { showBranchDialog = false },
            containerColor = NavyMid,
            title = { Text("Select Branch Code", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = draftBranch,
                    onValueChange = { draftBranch = it.uppercase() },
                    label = { Text("Branch Code") },
                    placeholder = { Text("BR-HQ-01") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    colors = fieldColors,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onBranchCodeChanged(draftBranch.trim())
                        showBranchDialog = false
                    },
                ) {
                    Text("Apply", color = MintGlow)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBranchDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
        )
    }

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            containerColor = NavyMid,
            title = { Text("Password Reset", color = TextPrimary) },
            text = {
                Text(
                    text = "For branch security, password resets are issued by your Branch Admin or Super Admin.\n\nDemo Accounts (Branch BR-HQ-01):\n• Caller (Mansi): EMP-101 / Caller@123\n• Branch Admin: BA-101 / Admin@1234\n• Super Admin: SA-001 / Admin@1234",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showForgotDialog = false }) {
                    Text("Got it", color = MintGlow)
                }
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    CallerCRMTheme {
        LoginScreenContent(
            uiState = LoginUiState(branchCode = "BR-HQ-01", identifier = "EMP-101"),
            sessionNotice = null,
            onBranchCodeChanged = {},
            onIdentifierChanged = {},
            onPasswordChanged = {},
            onTogglePasswordVisibility = {},
            onSubmit = {},
        )
    }
}
