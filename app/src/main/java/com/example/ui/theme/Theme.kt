package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.data.preferences.ThemeMode

private val FocusGuardDarkColorScheme = darkColorScheme(
    primary = EmeraldDark,
    onPrimary = CharcoalCanvas,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldDark,
    secondary = AmberDark,
    onSecondary = CharcoalCanvas,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = AmberDark,
    error = RedDark,
    onError = CharcoalTextPrimary,
    errorContainer = RedContainerDark,
    onErrorContainer = RedDark,
    background = CharcoalCanvas,
    onBackground = CharcoalTextPrimary,
    surface = CharcoalSurface,
    onSurface = CharcoalTextPrimary,
    surfaceVariant = CharcoalSurfaceElevated,
    onSurfaceVariant = CharcoalTextSecondary,
    outline = CharcoalBorder,
    outlineVariant = CharcoalBorder
)

private val FocusGuardLightColorScheme = lightColorScheme(
    primary = EmeraldLight,
    onPrimary = NeutralSurface,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = EmeraldLight,
    secondary = AmberLight,
    onSecondary = NeutralSurface,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = AmberLight,
    error = RedLight,
    onError = NeutralSurface,
    errorContainer = RedContainerLight,
    onErrorContainer = RedLight,
    background = NeutralCanvas,
    onBackground = NeutralTextPrimary,
    surface = NeutralSurface,
    onSurface = NeutralTextPrimary,
    surfaceVariant = NeutralSurfaceElevated,
    onSurfaceVariant = NeutralTextSecondary,
    outline = NeutralBorder,
    outlineVariant = NeutralBorder
)

val FocusGuardShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp)
)

val LocalFocusGuardColors = staticCompositionLocalOf { DarkSemanticColors }

@Composable
fun FocusGuardTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDarkTheme) FocusGuardDarkColorScheme else FocusGuardLightColorScheme
    val semanticColors = if (useDarkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalFocusGuardColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FocusGuardTypography,
            shapes = FocusGuardShapes,
            content = content
        )
    }
}
