package com.ghostbridge.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object GhostColors {
    val Background = Color(0xFF0E1116)
    val Surface = Color(0xFF161B22)
    val SurfaceVariant = Color(0xFF1F2630)
    val SurfaceElevated = Color(0xFF252D3A)
    val Border = Color(0xFF303A4A)
    val Primary = Color(0xFF38BDF8)
    val OnPrimary = Color(0xFF06202E)
    val Secondary = Color(0xFF34D399)
    val OnSecondary = Color(0xFF052418)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val GhostDarkScheme = darkColorScheme(
    primary = GhostColors.Primary,
    onPrimary = GhostColors.OnPrimary,
    primaryContainer = Color(0xFF0F3549),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = GhostColors.Secondary,
    onSecondary = GhostColors.OnSecondary,
    secondaryContainer = Color(0xFF0D3327),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = GhostColors.Warning,
    error = GhostColors.Danger,
    onError = Color(0xFF2E0808),
    background = GhostColors.Background,
    onBackground = GhostColors.TextPrimary,
    surface = GhostColors.Surface,
    onSurface = GhostColors.TextPrimary,
    surfaceVariant = GhostColors.SurfaceVariant,
    onSurfaceVariant = GhostColors.TextSecondary,
    outline = GhostColors.Border
)

@Composable
fun GhostBridgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GhostDarkScheme,
        content = content
    )
}
