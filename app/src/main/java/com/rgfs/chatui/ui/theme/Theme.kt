package com.rgfs.chatui.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.rgfs.chatui.data.ThemeMode

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatUITheme(
    themeMode: ThemeMode = ThemeMode.System,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> BrandDark
        else -> BrandLight
    }
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = AppTypography,
        content = content,
    )
}

/*
 * The brand palette: neutral greys and ink, with the indigo of the app icon as the one accent
 * (Send, switches, links). Containers are plain greys rather than tinted, so the screens read
 * calm and the accent stands out where it's used.
 */
private val Indigo = Color(0xFF4F46E5)
private val IndigoLight = Color(0xFF8E88FF)

private val BrandLight = lightColorScheme(
    primary = Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8E7FD),
    onPrimaryContainer = Color(0xFF1E1A6B),
    secondary = Color(0xFF3F3F46),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEBEBED),
    onSecondaryContainer = Color(0xFF111113),
    tertiary = Indigo,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE8E7FD),
    onTertiaryContainer = Color(0xFF1E1A6B),
    background = Color.White,
    onBackground = Color(0xFF0B0B0C),
    surface = Color.White,
    onSurface = Color(0xFF0B0B0C),
    surfaceVariant = Color(0xFFF1F1F3),
    onSurfaceVariant = Color(0xFF6B6B73),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9F9FA),
    surfaceContainer = Color(0xFFF4F4F5),
    surfaceContainerHigh = Color(0xFFEFEFF1),
    surfaceContainerHighest = Color(0xFFE8E8EB),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE4E4E7),
    outline = Color(0xFFC4C4CA),
    outlineVariant = Color(0xFFE4E4E7),
    inverseSurface = Color(0xFF18181B),
    inverseOnSurface = Color(0xFFF4F4F5),
    inversePrimary = IndigoLight,
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    scrim = Color.Black,
)

private val BrandDark = darkColorScheme(
    primary = IndigoLight,
    onPrimary = Color(0xFF0B0A2E),
    primaryContainer = Color(0xFF2A2678),
    onPrimaryContainer = Color(0xFFE8E7FD),
    secondary = Color(0xFFD4D4D8),
    onSecondary = Color(0xFF18181B),
    secondaryContainer = Color(0xFF2A2A2E),
    onSecondaryContainer = Color(0xFFF4F4F5),
    tertiary = IndigoLight,
    onTertiary = Color(0xFF0B0A2E),
    tertiaryContainer = Color(0xFF2A2678),
    onTertiaryContainer = Color(0xFFE8E7FD),
    background = Color(0xFF0E0E10),
    onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF0E0E10),
    onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF232326),
    onSurfaceVariant = Color(0xFF9F9FA8),
    surfaceContainerLowest = Color(0xFF0A0A0B),
    surfaceContainerLow = Color(0xFF141416),
    surfaceContainer = Color(0xFF1A1A1D),
    surfaceContainerHigh = Color(0xFF222225),
    surfaceContainerHighest = Color(0xFF2A2A2E),
    surfaceBright = Color(0xFF2E2E32),
    surfaceDim = Color(0xFF0E0E10),
    outline = Color(0xFF52525B),
    outlineVariant = Color(0xFF2E2E33),
    inverseSurface = Color(0xFFF4F4F5),
    inverseOnSurface = Color(0xFF18181B),
    inversePrimary = Indigo,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    scrim = Color.Black,
)
