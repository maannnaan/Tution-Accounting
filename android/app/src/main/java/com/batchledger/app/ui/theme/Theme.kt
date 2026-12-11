package com.batchledger.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.batchledger.app.data.prefs.ThemeMode

private val LightScheme = lightColorScheme(
    primary = Navy20,
    onPrimary = Color.White,
    primaryContainer = Navy90,
    onPrimaryContainer = Navy10,
    secondary = Navy40,
    onSecondary = Color.White,
    secondaryContainer = Navy95,
    onSecondaryContainer = Navy20,
    tertiary = Emerald600,
    onTertiary = Color.White,
    tertiaryContainer = Emerald50,
    onTertiaryContainer = Emerald900,
    error = Coral600,
    onError = Color.White,
    errorContainer = Coral50,
    onErrorContainer = Coral900,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE6E9F0),
    onSurfaceVariant = Color(0xFF4A5568),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFCFE),
    surfaceContainer = Color(0xFFF1F3F8),
    surfaceContainerHigh = Color(0xFFEBEEF4),
    surfaceContainerHighest = Color(0xFFE4E8EF),
    outline = Color(0xFFB8C0CC),
    outlineVariant = Color(0xFFDDE2EA),
)

private val DarkScheme = darkColorScheme(
    primary = Navy80,
    onPrimary = Navy10,
    primaryContainer = Navy30,
    onPrimaryContainer = Navy90,
    secondary = Color(0xFFA9BCE0),
    onSecondary = Navy10,
    secondaryContainer = Color(0xFF24324D),
    onSecondaryContainer = Navy90,
    tertiary = Emerald300,
    onTertiary = Emerald900,
    tertiaryContainer = Emerald900,
    onTertiaryContainer = Emerald300,
    error = Coral300,
    onError = Coral900,
    errorContainer = Coral900,
    onErrorContainer = Coral300,
    background = PaperDark,
    onBackground = Color(0xFFE6E9F0),
    surface = PaperDark,
    onSurface = Color(0xFFE6E9F0),
    surfaceVariant = Color(0xFF2A3242),
    onSurfaceVariant = Color(0xFFB7C0CF),
    surfaceContainerLowest = Color(0xFF0A0E17),
    surfaceContainerLow = Color(0xFF131927),
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = Color(0xFF1D2433),
    surfaceContainerHighest = Color(0xFF262E3F),
    outline = Color(0xFF5B6578),
    outlineVariant = Color(0xFF323B4D),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun BatchLedgerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalFinanceColors provides if (dark) DarkFinance else LightFinance) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/** Shorthand: `Finance.paid.content`. */
val Finance: FinanceColors
    @Composable get() = LocalFinanceColors.current
