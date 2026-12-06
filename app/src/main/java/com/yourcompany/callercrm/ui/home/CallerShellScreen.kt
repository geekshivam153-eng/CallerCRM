package com.yourcompany.callercrm.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yourcompany.callercrm.domain.model.CallerSession
import com.yourcompany.callercrm.ui.theme.CallerCRMTheme
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallerShellScreen(
    session: CallerSession,
    remainingMillisUntil06Am: Long,
    onLogout: () -> Unit,
) {
    val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(remainingMillisUntil06Am).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val countdownText = when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = session.fullName.ifBlank { "Caller Workspace" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${session.branchName} (${session.branchCode})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onLogout) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Logout",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "Authenticated Branch Session",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Employee ID: ${session.employeeId.ifBlank { session.callerId }} • Role: ${session.role}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "06:00 AM daily reset in $countdownText (${session.branchTimezone})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            ModuleStubCard(
                icon = Icons.Default.LocationOn,
                title = "GPS Attendance & Leave (Phase 2)",
                description = "6-point GPS radius/time check-in, late calculation, and leave requests.",
            )
            ModuleStubCard(
                icon = Icons.Default.Phone,
                title = "Assigned Contacts & Offline Dialer (Phase 4)",
                description = "Room-cached contacts, ACTION_DIAL, call-state tracking & feedback popups.",
            )
            ModuleStubCard(
                icon = Icons.Default.Notifications,
                title = "Follow-Up Alarms & Notifications (Phase 5)",
                description = "Due follow-up reminders, FCM alerts & delivery status tracking.",
            )
            ModuleStubCard(
                icon = Icons.Default.Apartment,
                title = "Bank Verification Links & PIN Search (Phase 6)",
                description = "Admin-configured bank links via Custom Tabs & PIN code directory.",
            )
        }
    }
}

@Composable
private fun ModuleStubCard(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Surface(
        tonalElevation = 2.dp,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CallerShellScreenPreview() {
    CallerCRMTheme {
        CallerShellScreen(
            session = CallerSession(
                accessToken = "preview-token",
                userId = "u-1",
                callerId = "c-1",
                branchId = "b-1",
                branchCode = "BR-HQ-01",
                branchName = "Mumbai HQ Branch",
                branchTimezone = "Asia/Kolkata",
                fullName = "Aarav Sharma",
                email = "caller101@callercrm.local",
                employeeId = "EMP-101",
                role = "CALLER",
                serverNowEpochMs = 1_700_000_000_000L,
                sessionExpiresAtEpochMs = 1_700_021_600_000L,
            ),
            remainingMillisUntil06Am = TimeUnit.HOURS.toMillis(5) + TimeUnit.MINUTES.toMillis(42),
            onLogout = {},
        )
    }
}
