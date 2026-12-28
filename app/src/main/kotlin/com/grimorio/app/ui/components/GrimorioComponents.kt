package com.grimorio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.GrimorioTheme
import com.grimorio.app.ui.theme.GrimorioTypeTokens
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.elasticPressScale
import com.grimorio.app.ui.theme.enchantedGrimorioBorder
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.preferences.HomeCardDensity
import java.util.Locale

/**
 * Pulsante circolare (40.dp di default) in lavanda tenue (#EFE8FA) con icona scura,
 * usato nelle TopBar (`<-`, `⚙`, matita modifica) e nei controlli del lettore.
 */
@Composable
fun GrimorioCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
    containerColor: Color = GrimorioTheme.extendedColors.topBarCircleContainer,
    contentColor: Color = GrimorioTheme.extendedColors.onTopBarCircleContainer,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = GrimorioShapes.Pill,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.5f),
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Top Bar centrata del design Figma Grimorio:
 * - Sinistra: pulsante circolare 40.dp `<-`
 * - Centro: titolo bold perfettamente centrato
 * - Destra: slot opzionale (es. cerchio 40.dp `⚙` o matita; se assente mantiene il bilanciamento 40.dp)
 */
@Composable
fun GrimorioTopBar(
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    backContentDescription: String = "Indietro",
    containerColor: Color = MaterialTheme.colorScheme.background,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Surface(
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GrimorioCircleIconButton(
                icon = GrimorioIcons.ArrowBack,
                contentDescription = backContentDescription,
                onClick = onNavigateBack,
            )

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )

            if (trailingContent != null) {
                trailingContent()
            } else {
                Spacer(modifier = Modifier.size(40.dp))
            }
        }
    }
}

/**
 * Header di sezione con titolo bold a sinistra e sottotitolo discreto o chip a destra.
 */
@Composable
fun GrimorioSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        when {
            trailingContent != null -> trailingContent()
            !subtitle.isNullOrBlank() -> Text(
                text = subtitle,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * Badge pillola (`CircleShape`) per formati (`EPUB`, `PDF`, `CBZ`) o stati.
 */
@Composable
fun GrimorioPillBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    contentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Surface(
        shape = GrimorioShapes.Pill,
        color = containerColor,
        contentColor = contentColor,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * Card serie a tutta larghezza per "I miei comics" (rosa-lavanda #F6E8F6)
 * e "I miei manga" (lavanda tenue #F2ECF9).
 */
@Composable
fun GrimorioSeriesCard(
    title: String,
    subtitle: String,
    isComicsAccent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = GrimorioTheme.extendedColors
    val userPrefs = LocalUserPreferences.current
    val highContrast = userPrefs.highContrast
    val cardBg = if (isComicsAccent) ext.comicsContainer else ext.mangaContainer
    val textColor = if (isComicsAccent) ext.onComicsContainer else ext.onMangaContainer
    val interactionSource = remember { MutableInteractionSource() }
    val verticalPad = when (userPrefs.homeCardDensity) {
        HomeCardDensity.COMPACT -> 11.dp
        HomeCardDensity.BALANCED -> 14.dp
        HomeCardDensity.SPACIOUS -> 18.dp
    }

    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = GrimorioShapes.ListCard,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        colors = CardDefaults.cardColors(containerColor = cardBg),
        modifier = modifier
            .fillMaxWidth()
            .elasticPressScale(interactionSource),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = verticalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(GrimorioShapes.IconSquare)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = GrimorioIcons.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                imageVector = GrimorioIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Intestazione uppercase piccola per gruppi di impostazioni o box descrittivi.
 */
@Composable
fun GrimorioOverlineLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(
        text = text.uppercase(Locale.ITALY),
        style = MaterialTheme.typography.labelSmall.merge(GrimorioTypeTokens.SectionOverline),
        color = color,
        modifier = modifier,
    )
}

/**
 * Card voce impostazioni (`RoundedCornerShape(20.dp)`):
 * - Sinistra: cerchio icona lavanda
 * - Centro: Titolo bold + Sottotitolo grigio (valore attuale)
 * - Destra: Chevron `>` (o contenuto personalizzato come Switch)
 */
@Composable
fun GrimorioSettingCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast
    val alpha = if (enabled) 1f else 0.45f
    val interactionSource = remember { MutableInteractionSource() }

    Card(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = GrimorioShapes.ListCard,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .elasticPressScale(interactionSource),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(GrimorioShapes.Pill)
                    .background(ext.iconCircleContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ext.onIconCircleContainer.copy(alpha = alpha),
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (trailingContent != null) {
                trailingContent()
            } else {
                Icon(
                    imageVector = GrimorioIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Pulsante pillola primario viola vibrante (`#6B3FD1`).
 */
@Composable
fun GrimorioPrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    enchantedGlow: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    height: Dp = 56.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = GrimorioShapes.Pill,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = modifier
            .height(height)
            .elasticPressScale(interactionSource)
            .then(
                if (enabled && enchantedGlow) {
                    Modifier.enchantedGrimorioBorder(shape = GrimorioShapes.Pill, borderWidth = 1.6.dp)
                } else {
                    Modifier
                },
            ),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailingIcon != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Formatta il sottotitolo di una serie (es. `"Vol. 01–03 · CBZ / CBR"` o `"Vol. 01 · PDF"`).
 */
fun formatSeriesRangeAndFormats(items: List<LibraryItem>): String {
    if (items.isEmpty()) return "Cartella vuota"

    val numbered = items.mapNotNull { it.volumeNumber }.sorted()
    val volLabel = when {
        numbered.size >= 2 -> {
            val first = formatTwoDigitVolume(numbered.first())
            val last = formatTwoDigitVolume(numbered.last())
            if (first == last) "Vol. $first" else "Vol. $first–$last"
        }
        numbered.size == 1 -> "Vol. ${formatTwoDigitVolume(numbered.first())}"
        items.size == 1 -> "Vol. 01"
        else -> "Vol. 01–${String.format(Locale.ITALY, "%02d", items.size)}"
    }

    val formats = items
        .map { it.format.name }
        .distinct()
        .take(3)
        .joinToString(" / ")

    return if (formats.isNotBlank()) "$volLabel · $formats" else volLabel
}

fun formatTwoDigitVolume(volume: Float?, fallbackIndexOneBased: Int = 1): String {
    if (volume == null) return String.format(Locale.ITALY, "%02d", fallbackIndexOneBased)
    return if (volume == volume.toInt().toFloat()) {
        String.format(Locale.ITALY, "%02d", volume.toInt())
    } else {
        volume.toString()
    }
}
