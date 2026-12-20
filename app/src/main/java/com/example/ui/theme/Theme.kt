package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val VaniDarkColorScheme = darkColorScheme(
    primary = SaffronPrimary,
    onPrimary = Color(0xFF1F1100),
    primaryContainer = SaffronContainer,
    onPrimaryContainer = OnSaffronContainer,
    secondary = TealSecondary,
    onSecondary = Color(0xFF02201E),
    secondaryContainer = TealContainer,
    onSecondaryContainer = OnTealContainer,
    tertiary = CoralTertiary,
    onTertiary = Color(0xFF2C0808),
    tertiaryContainer = CoralContainer,
    onTertiaryContainer = OnCoralContainer,
    background = ObsidianBg,
    onBackground = ChalkText,
    surface = ObsidianSurface,
    onSurface = ChalkText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF27364F),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1E293B),
    error = StatusError,
    onError = Color(0xFF2F0808),
)

private val VaniLightColorScheme = lightColorScheme(
    primary = AmberDarkPrimary,
    onPrimary = Color.White,
    primaryContainer = AmberLightContainer,
    onPrimaryContainer = OnAmberLightContainer,
    secondary = TealDarkSecondary,
    onSecondary = Color.White,
    secondaryContainer = TealLightContainer,
    onSecondaryContainer = OnTealLightContainer,
    tertiary = Color(0xFFC83E3E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDAD6),
    onTertiaryContainer = Color(0xFF410002),
    background = IvoryBg,
    onBackground = InkText,
    surface = IvorySurface,
    onSurface = InkText,
    surfaceVariant = IvorySurfaceHigh,
    onSurfaceVariant = GraphiteMuted,
    surfaceContainerLowest = IvoryBg,
    surfaceContainerLow = IvorySurface,
    surfaceContainer = IvorySurfaceHigh,
    surfaceContainerHigh = IvorySurfaceHighest,
    surfaceContainerHighest = Color(0xFFDCD6CA),
    outline = IvoryBorder,
    outlineVariant = Color(0xFFE7E1D7),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

val VaniShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
}

@Composable
fun VaniTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) VaniDarkColorScheme else VaniLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VaniTypography,
        shapes = VaniShapes,
        content = content,
    )
}
