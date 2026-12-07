package com.yourcompany.callercrm.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val CallerCrmDarkColorScheme = darkColorScheme(
    primary = MintGlow,
    onPrimary = MintDarkText,
    primaryContainer = TealDeep,
    onPrimaryContainer = TextPrimary,
    secondary = CyanAccent,
    onSecondary = NavyDeep,
    secondaryContainer = GlassSurfaceStrong,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberWarning,
    onTertiary = NavyDeep,
    background = NavyDeep,
    onBackground = TextPrimary,
    surface = NavyMid,
    onSurface = TextPrimary,
    surfaceVariant = GlassSurfaceStrong,
    onSurfaceVariant = TextSecondary,
    error = CoralError,
    onError = TextPrimary,
    outline = InputBorder,
)

@Composable
fun CallerCRMTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = CallerCrmDarkColorScheme,
        typography = Typography,
        content = content,
    )
}
