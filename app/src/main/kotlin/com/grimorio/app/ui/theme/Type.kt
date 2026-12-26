package com.grimorio.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Stili tipografici aggiuntivi per etichette uppercase (es. "IN LETTURA", "DESCRIZIONE", "ASPETTO")
 * coerenti con `GrimorioTypography` e con il font accessibile Atkinson Hyperlegible.
 */
object GrimorioTypeTokens {
    val SectionOverline = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.1.sp,
    )

    val MiniCardLabel = TextStyle(
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
    )
}
