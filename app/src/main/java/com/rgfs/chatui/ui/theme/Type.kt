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
    Font(R.font.google_sans_flex_bold, FontWeight.Bold),
)

val GoogleSansCode = FontFamily(
    Font(R.font.google_sans_code_regular, FontWeight.Normal),
    Font(R.font.google_sans_code_medium, FontWeight.Medium),
)

private fun TextStyle.sans() = copy(fontFamily = GoogleSansFlex)

/** The Material 3 type scale with Google Sans Flex; sizes and weights stay at Material's defaults. */
val AppTypography: Typography = Typography().run {
    Typography(
        displayLarge = displayLarge.sans(),
        displayMedium = displayMedium.sans(),
        displaySmall = displaySmall.sans(),
        headlineLarge = headlineLarge.sans(),
        headlineMedium = headlineMedium.sans(),
        headlineSmall = headlineSmall.sans(),
        titleLarge = titleLarge.sans(),
        titleMedium = titleMedium.sans(),
        titleSmall = titleSmall.sans(),
        bodyLarge = bodyLarge.sans(),
        bodyMedium = bodyMedium.sans(),
        bodySmall = bodySmall.sans(),
        labelLarge = labelLarge.sans(),
        labelMedium = labelMedium.sans(),
        labelSmall = labelSmall.sans(),
    )
}
