package com.grimorio.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Forme Material 3 Expressive allineate al design Figma "Grimorio":
 * - Card principali: 24.dp
 * - Dialog modali: 28.dp
 * - Card lista / impostazioni: 20.dp
 * - Mini-card info: 18.dp
 * - Pulsanti CTA, chip e cerchi TopBar: CircleShape
 */
val GrimorioExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(18.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

object GrimorioShapes {
    val HeroCard = RoundedCornerShape(24.dp)
    val Dialog = RoundedCornerShape(28.dp)
    val ListCard = RoundedCornerShape(20.dp)
    val MiniInfoCard = RoundedCornerShape(18.dp)
    val CoverInner = RoundedCornerShape(16.dp)
    val IconSquare = RoundedCornerShape(14.dp)
    val Pill = CircleShape
}
