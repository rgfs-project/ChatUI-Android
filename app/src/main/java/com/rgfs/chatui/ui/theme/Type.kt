package com.rgfs.chatui.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.rgfs.chatui.R

val GoogleSansFlex = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
    Font(R.font.google_sans_flex_medium, FontWeight.SemiBold),
    Font(R.font.google_sans_flex_bold, FontWeight.Bold),
)

val GoogleSansCode = FontFamily(
    Font(R.font.google_sans_code_regular, FontWeight.Normal),
    Font(R.font.google_sans_code_medium, FontWeight.Medium),
)

/**
 * The Material 3 type scale in Roboto, the Android system font, at Material's default sizes. Every
 * style is Regular: hierarchy comes from size and colour (on-surface for titles, on-surface-variant
 * for supporting text), never from weight.
 */
private fun TextStyle.regular() = copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal)

private val Base = Typography()

val AppTypography: Typography = Typography(
    displayLarge = Base.displayLarge.regular(),
    displayMedium = Base.displayMedium.regular(),
    displaySmall = Base.displaySmall.regular(),
    headlineLarge = Base.headlineLarge.regular(),
    headlineMedium = Base.headlineMedium.regular(),
    headlineSmall = Base.headlineSmall.regular(),
    titleLarge = Base.titleLarge.regular(),
    titleMedium = Base.titleMedium.regular(),
    titleSmall = Base.titleSmall.regular(),
    bodyLarge = Base.bodyLarge.regular(),
    bodyMedium = Base.bodyMedium.regular(),
    bodySmall = Base.bodySmall.regular(),
    labelLarge = Base.labelLarge.regular(),
    labelMedium = Base.labelMedium.regular(),
    labelSmall = Base.labelSmall.regular(),
    displayLargeEmphasized = Base.displayLargeEmphasized.regular(),
    displayMediumEmphasized = Base.displayMediumEmphasized.regular(),
    displaySmallEmphasized = Base.displaySmallEmphasized.regular(),
    headlineLargeEmphasized = Base.headlineLargeEmphasized.regular(),
    headlineMediumEmphasized = Base.headlineMediumEmphasized.regular(),
    headlineSmallEmphasized = Base.headlineSmallEmphasized.regular(),
    titleLargeEmphasized = Base.titleLargeEmphasized.regular(),
    titleMediumEmphasized = Base.titleMediumEmphasized.regular(),
    titleSmallEmphasized = Base.titleSmallEmphasized.regular(),
    bodyLargeEmphasized = Base.bodyLargeEmphasized.regular(),
    bodyMediumEmphasized = Base.bodyMediumEmphasized.regular(),
    bodySmallEmphasized = Base.bodySmallEmphasized.regular(),
    labelLargeEmphasized = Base.labelLargeEmphasized.regular(),
    labelMediumEmphasized = Base.labelMediumEmphasized.regular(),
    labelSmallEmphasized = Base.labelSmallEmphasized.regular(),
)
