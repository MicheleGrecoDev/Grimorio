package com.grimorio.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.grimorio.app.R

/** Atkinson Hyperlegible: font progettato dal Braille Institute per massimizzare la leggibilità. */
val AccessibleFontFamily = FontFamily(
    Font(R.font.atkinson_hyperlegible_regular, FontWeight.Normal),
    Font(R.font.atkinson_hyperlegible_regular, FontWeight.Medium),
    Font(R.font.atkinson_hyperlegible_bold, FontWeight.SemiBold),
    Font(R.font.atkinson_hyperlegible_bold, FontWeight.Bold),
    Font(R.font.atkinson_hyperlegible_bold, FontWeight.ExtraBold),
    Font(R.font.atkinson_hyperlegible_bold, FontWeight.Black),
)

private val Base = Typography()

/** Gerarchia espressiva: titoli audaci, corpo ben spaziato. */
val GrimorioTypography = Typography(
    displayLarge = Base.displayLarge.copy(fontWeight = FontWeight.Black),
    displayMedium = Base.displayMedium.copy(fontWeight = FontWeight.Black),
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.copy(lineHeight = 26.sp),
    bodyMedium = Base.bodyMedium.copy(lineHeight = 22.sp),
    bodySmall = Base.bodySmall.copy(lineHeight = 18.sp),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

/** Applica un fattore di scala uniforme alle dimensioni del testo UI. */
fun Typography.scaledBy(factor: Float): Typography {
    if (factor == 1.0f) return this
    fun TextStyle.scale(): TextStyle = copy(
        fontSize = if (fontSize.isSp) (fontSize.value * factor).sp else fontSize,
        lineHeight = if (lineHeight.isSp) (lineHeight.value * factor).sp else lineHeight,
    )
    return copy(
        displayLarge = displayLarge.scale(),
        displayMedium = displayMedium.scale(),
        displaySmall = displaySmall.scale(),
        headlineLarge = headlineLarge.scale(),
        headlineMedium = headlineMedium.scale(),
        headlineSmall = headlineSmall.scale(),
        titleLarge = titleLarge.scale(),
        titleMedium = titleMedium.scale(),
        titleSmall = titleSmall.scale(),
        bodyLarge = bodyLarge.scale(),
        bodyMedium = bodyMedium.scale(),
        bodySmall = bodySmall.scale(),
        labelLarge = labelLarge.scale(),
        labelMedium = labelMedium.scale(),
        labelSmall = labelSmall.scale(),
    )
}

/** Applica il font accessibile a ogni stile, con una leggera spaziatura extra tra le lettere. */
fun Typography.asAccessible(family: FontFamily = AccessibleFontFamily): Typography {
    fun TextStyle.accessible(): TextStyle = copy(
        fontFamily = family,
        letterSpacing = if (letterSpacing.isSp) (letterSpacing.value + 0.15f).sp else 0.15.sp,
    )
    return copy(
        displayLarge = displayLarge.accessible(),
        displayMedium = displayMedium.accessible(),
        displaySmall = displaySmall.accessible(),
        headlineLarge = headlineLarge.accessible(),
        headlineMedium = headlineMedium.accessible(),
        headlineSmall = headlineSmall.accessible(),
        titleLarge = titleLarge.accessible(),
        titleMedium = titleMedium.accessible(),
        titleSmall = titleSmall.accessible(),
        bodyLarge = bodyLarge.accessible(),
        bodyMedium = bodyMedium.accessible(),
        bodySmall = bodySmall.accessible(),
        labelLarge = labelLarge.accessible(),
        labelMedium = labelMedium.accessible(),
        labelSmall = labelSmall.accessible(),
    )
}
