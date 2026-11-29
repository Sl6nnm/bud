package com.sentinel.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val NeutralLight98 = Color(0xFFF8F9FB)
private val NeutralLight94 = Color(0xFFECEEF2)
private val NeutralLight90 = Color(0xFFE0E3E8)
private val NeutralLight10 = Color(0xFF16181D)

private val NeutralDark6  = Color(0xFF0E1014)
private val NeutralDark10 = Color(0xFF14171D)
private val NeutralDark12 = Color(0xFF191C23)
private val NeutralDark17 = Color(0xFF232730)
private val NeutralDark22 = Color(0xFF2E333E)
private val NeutralDark90 = Color(0xFFE1E3E8)

private val CyanPrimary40   = Color(0xFF00677D)
private val CyanPrimary80   = Color(0xFF5AD5F9)
private val CyanContainer20 = Color(0xFF003542)
private val CyanContainer90 = Color(0xFFB4EBFF)

val SentinelDarkColorScheme = darkColorScheme(
    primary = CyanPrimary80,
    onPrimary = Color(0xFF003642),
    primaryContainer = CyanContainer20,
    onPrimaryContainer = CyanContainer90,
    inversePrimary = CyanPrimary40,
    secondary = Color(0xFFB3CAD5),
    onSecondary = Color(0xFF1D333C),
    secondaryContainer = Color(0xFF344A53),
    onSecondaryContainer = Color(0xFFCFE6F1),
    tertiary = Color(0xFFFABD48),
    onTertiary = Color(0xFF422C00),
    tertiaryContainer = Color(0xFF5F4100),
    onTertiaryContainer = Color(0xFFFFDEA8),
    background = NeutralDark6,
    onBackground = NeutralDark90,
    surface = NeutralDark6,
    onSurface = NeutralDark90,
    surfaceVariant = Color(0xFF40484C),
    onSurfaceVariant = Color(0xFFBFC8CD),
    surfaceTint = CyanPrimary80,
    inverseSurface = NeutralDark90,
    inverseOnSurface = NeutralDark12,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8A9297),
    outlineVariant = Color(0xFF40484C),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF343841),
    surfaceDim = NeutralDark6,
    surfaceContainerLowest = Color(0xFF090B0E),
    surfaceContainerLow = NeutralDark10,
    surfaceContainer = NeutralDark12,
    surfaceContainerHigh = NeutralDark17,
    surfaceContainerHighest = NeutralDark22,
)

val SentinelLightColorScheme = lightColorScheme(
    primary = CyanPrimary40,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = CyanContainer90,
    onPrimaryContainer = Color(0xFF001F27),
    inversePrimary = CyanPrimary80,
    secondary = Color(0xFF4B626B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFE6F1),
    onSecondaryContainer = Color(0xFF071E26),
    tertiary = Color(0xFF7D5700),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA8),
    onTertiaryContainer = Color(0xFF271900),
    background = NeutralLight98,
    onBackground = NeutralLight10,
    surface = NeutralLight98,
    onSurface = NeutralLight10,
    surfaceVariant = Color(0xFFDBE4E9),
    onSurfaceVariant = Color(0xFF40484C),
    surfaceTint = CyanPrimary40,
    inverseSurface = NeutralDark12,
    inverseOnSurface = NeutralLight94,
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF70787D),
    outlineVariant = Color(0xFFBFC8CD),
    scrim = Color(0xFF000000),
    surfaceBright = NeutralLight98,
    surfaceDim = Color(0xFFD8DADF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F4F8),
    surfaceContainer = NeutralLight94,
    surfaceContainerHigh = NeutralLight90,
    surfaceContainerHighest = Color(0xFFDFE2E7),
)

@Immutable
data class AppSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
)

val LocalAppSpacing = staticCompositionLocalOf { AppSpacing() }

@Composable
fun SentinelTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) SentinelDarkColorScheme else SentinelLightColorScheme
    CompositionLocalProvider(LocalAppSpacing provides AppSpacing()) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}
