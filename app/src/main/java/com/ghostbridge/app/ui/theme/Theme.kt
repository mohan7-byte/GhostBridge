package com.ghostbridge.app.ui.theme

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class GhostPalette(
    val id: String,
    val label: String,
    val swatch: Color,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val lightBackground: Color,
    val lightSurface: Color,
    val lightSurfaceVariant: Color,
    val lightSurfaceElevated: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val darkBackground: Color,
    val darkSurface: Color,
    val darkSurfaceVariant: Color,
    val darkSurfaceElevated: Color
) {
    INDIGO(
        id = "INDIGO",
        label = "Ghost Indigo",
        swatch = Color(0xFF4459BD),
        lightPrimary = Color(0xFF4459BD),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFE3E7FF),
        lightOnPrimaryContainer = Color(0xFF1A255E),
        lightBackground = Color(0xFFF9FAFE),
        lightSurface = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFEEF0F9),
        lightSurfaceElevated = Color(0xFFE6E9F5),
        darkPrimary = Color(0xFFBBC4FF),
        darkOnPrimary = Color(0xFF162467),
        darkPrimaryContainer = Color(0xFF28377B),
        darkOnPrimaryContainer = Color(0xFFE0E5FF),
        darkBackground = Color(0xFF0E1118),
        darkSurface = Color(0xFF151A25),
        darkSurfaceVariant = Color(0xFF1E2534),
        darkSurfaceElevated = Color(0xFF262E41)
    ),
    BLUE(
        id = "BLUE",
        label = "Pixel Blue",
        swatch = Color(0xFF006399),
        lightPrimary = Color(0xFF006399),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFD6EAFF),
        lightOnPrimaryContainer = Color(0xFF002741),
        lightBackground = Color(0xFFF6FAFE),
        lightSurface = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFEBF2F9),
        lightSurfaceElevated = Color(0xFFE1EAF4),
        darkPrimary = Color(0xFF91CEFF),
        darkOnPrimary = Color(0xFF003353),
        darkPrimaryContainer = Color(0xFF004B74),
        darkOnPrimaryContainer = Color(0xFFD2E9FF),
        darkBackground = Color(0xFF0B1218),
        darkSurface = Color(0xFF121C24),
        darkSurfaceVariant = Color(0xFF1A2732),
        darkSurfaceElevated = Color(0xFF22313F)
    ),
    SAGE(
        id = "SAGE",
        label = "Sage Green",
        swatch = Color(0xFF246B50),
        lightPrimary = Color(0xFF246B50),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFD2F1E2),
        lightOnPrimaryContainer = Color(0xFF082E1F),
        lightBackground = Color(0xFFF6FBF8),
        lightSurface = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFEBF3EE),
        lightSurfaceElevated = Color(0xFFE0ECE5),
        darkPrimary = Color(0xFF8FD9B8),
        darkOnPrimary = Color(0xFF003825),
        darkPrimaryContainer = Color(0xFF095138),
        darkOnPrimaryContainer = Color(0xFFC8F0DD),
        darkBackground = Color(0xFF0C1310),
        darkSurface = Color(0xFF131D19),
        darkSurfaceVariant = Color(0xFF1C2924),
        darkSurfaceElevated = Color(0xFF24342E)
    ),
    TERRACOTTA(
        id = "TERRACOTTA",
        label = "Terracotta",
        swatch = Color(0xFFAD5225),
        lightPrimary = Color(0xFFAD5225),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFFFE1D3),
        lightOnPrimaryContainer = Color(0xFF421704),
        lightBackground = Color(0xFFFDF9F6),
        lightSurface = Color(0xFFFFFFFF),
        lightSurfaceVariant = Color(0xFFF6EEE9),
        lightSurfaceElevated = Color(0xFFEEE3DC),
        darkPrimary = Color(0xFFFFB591),
        darkOnPrimary = Color(0xFF531E02),
        darkPrimaryContainer = Color(0xFF7B320D),
        darkOnPrimaryContainer = Color(0xFFFFDFD0),
        darkBackground = Color(0xFF15100E),
        darkSurface = Color(0xFF1F1815),
        darkSurfaceVariant = Color(0xFF2A211D),
        darkSurfaceElevated = Color(0xFF352A25)
    );

    companion object {
        fun fromId(id: String?): GhostPalette =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: INDIGO
    }
}

data class GhostTokens(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceElevated: Color,
    val border: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val warning: Color,
    val danger: Color,
    val otpContainer: Color,
    val otpText: Color,
    val otpButton: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

private fun buildTokens(palette: GhostPalette, dark: Boolean): GhostTokens {
    return if (dark) {
        GhostTokens(
            isDark = true,
            background = palette.darkBackground,
            surface = palette.darkSurface,
            surfaceVariant = palette.darkSurfaceVariant,
            surfaceElevated = palette.darkSurfaceElevated,
            border = Color(0xFF30384A),
            primary = palette.darkPrimary,
            onPrimary = palette.darkOnPrimary,
            primaryContainer = palette.darkPrimaryContainer,
            onPrimaryContainer = palette.darkOnPrimaryContainer,
            secondary = Color(0xFF4ADE80),
            onSecondary = Color(0xFF052E16),
            secondaryContainer = Color(0xFF113825),
            warning = Color(0xFFFBBF24),
            danger = Color(0xFFF87171),
            otpContainer = Color(0xFF0C3442),
            otpText = Color(0xFF9BE7FA),
            otpButton = Color(0xFF22A6C4),
            textPrimary = Color(0xFFF1F5F9),
            textSecondary = Color(0xFF94A3B8)
        )
    } else {
        GhostTokens(
            isDark = false,
            background = palette.lightBackground,
            surface = palette.lightSurface,
            surfaceVariant = palette.lightSurfaceVariant,
            surfaceElevated = palette.lightSurfaceElevated,
            border = Color(0xFFDDE1EE),
            primary = palette.lightPrimary,
            onPrimary = palette.lightOnPrimary,
            primaryContainer = palette.lightPrimaryContainer,
            onPrimaryContainer = palette.lightOnPrimaryContainer,
            secondary = Color(0xFF16A34A),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFDCFCE7),
            warning = Color(0xFFD97706),
            danger = Color(0xFFDC2626),
            otpContainer = Color(0xFFBFEBF7),
            otpText = Color(0xFF082D38),
            otpButton = Color(0xFF0E6478),
            textPrimary = Color(0xFF121622),
            textSecondary = Color(0xFF5D6579)
        )
    }
}

private val DefaultDarkTokens = buildTokens(GhostPalette.INDIGO, dark = true)
val LocalGhostTokens = staticCompositionLocalOf { DefaultDarkTokens }

/**
 * Reactive semantic color tokens backed by CompositionLocal so every screen updates
 * instantly when switching between Light/Dark or any of the 4 Material You palettes.
 */
object GhostColors {
    val IsDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.isDark
    val Background: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.background
    val Surface: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.surface
    val SurfaceVariant: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.surfaceVariant
    val SurfaceElevated: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.surfaceElevated
    val Border: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.border
    val Primary: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.primary
    val OnPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.onPrimary
    val PrimaryContainer: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.primaryContainer
    val OnPrimaryContainer: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.onPrimaryContainer
    val Secondary: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.secondary
    val OnSecondary: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.onSecondary
    val SecondaryContainer: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.secondaryContainer
    val Warning: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.warning
    val Danger: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.danger
    val OtpContainer: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.otpContainer
    val OtpText: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.otpText
    val OtpButton: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.otpButton
    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.textPrimary
    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = LocalGhostTokens.current.textSecondary
}

private val ExpressiveShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GhostBridgeTheme(
    paletteId: String = "INDIGO",
    darkMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = GhostPalette.fromId(paletteId)
    val tokens = buildTokens(palette, darkMode)
    val scheme: ColorScheme = if (darkMode) {
        darkColorScheme(
            primary = tokens.primary,
            onPrimary = tokens.onPrimary,
            primaryContainer = tokens.primaryContainer,
            onPrimaryContainer = tokens.onPrimaryContainer,
            secondary = tokens.secondary,
            onSecondary = tokens.onSecondary,
            secondaryContainer = tokens.secondaryContainer,
            tertiary = tokens.warning,
            error = tokens.danger,
            background = tokens.background,
            onBackground = tokens.textPrimary,
            surface = tokens.surface,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.border
        )
    } else {
        lightColorScheme(
            primary = tokens.primary,
            onPrimary = tokens.onPrimary,
            primaryContainer = tokens.primaryContainer,
            onPrimaryContainer = tokens.onPrimaryContainer,
            secondary = tokens.secondary,
            onSecondary = tokens.onSecondary,
            secondaryContainer = tokens.secondaryContainer,
            tertiary = tokens.warning,
            error = tokens.danger,
            background = tokens.background,
            onBackground = tokens.textPrimary,
            surface = tokens.surface,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.border
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = tokens.background.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = tokens.surface.toArgb()
            val ctrl = WindowCompat.getInsetsController(window, view)
            ctrl.isAppearanceLightStatusBars = !darkMode
            ctrl.isAppearanceLightNavigationBars = !darkMode
        }
    }

    CompositionLocalProvider(LocalGhostTokens provides tokens) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = ExpressiveShapes,
            content = content
        )
    }
}
