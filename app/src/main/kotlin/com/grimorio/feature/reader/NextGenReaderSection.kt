package com.grimorio.feature.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.preferences.PaperTint
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.core.preferences.UserPreferences

/**
 * Overflow-safe pill chip for Reader Quick Settings:
 * - Guaranteed `minHeight = 40.dp`, balanced `horizontal = 14.dp, vertical = 10.dp` padding.
 * - `maxLines = 1` and `softWrap = false` so labels are NEVER crushed or cut vertically.
 */
@Composable
internal fun ReaderOptionPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val border = when {
        highContrast -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        !selected -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        else -> null
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bgColor,
        contentColor = textColor,
        border = border,
        modifier = modifier.defaultMinSize(minHeight = 40.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The four Next-Gen reader tools, shown inside the reader's quick settings sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NextGenReaderSection(
    userPrefs: UserPreferences,
    onPrefsChange: ((UserPreferences) -> UserPreferences) -> Unit,
    pinnedReferences: List<PinnedReferenceEntity>,
    currentPage: Int,
    onPinPage: (String) -> Unit,
    onUnpinPage: (Int) -> Unit,
) {
    var pinLabel by remember { mutableStateOf("") }

    HorizontalDivider()
    Text("Lettura Next-Gen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)

    ToggleRow(
        title = "Dark mode intelligente",
        subtitle = "Inverte solo le pagine in bianco e nero; copertine e tavole a colori restano intatte",
        checked = userPrefs.smartDarkManga,
        onChange = { v -> onPrefsChange { it.copy(smartDarkManga = v) } },
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tinta carta", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PaperTint.entries.forEach { preset ->
                ReaderOptionPillChip(
                    label = preset.label,
                    selected = userPrefs.paperTint == preset,
                    onClick = { onPrefsChange { it.copy(paperTint = preset) } },
                )
            }
        }
        if (userPrefs.paperTint != PaperTint.OFF) {
            val tintSliderState = remember {
                SliderState(value = userPrefs.paperTintIntensity.coerceIn(0f, 1f), trackRange = 0f..1f)
            }
            LaunchedEffect(userPrefs.paperTintIntensity) {
                if (kotlin.math.abs(tintSliderState.value - userPrefs.paperTintIntensity) > 0.01f) {
                    tintSliderState.value = userPrefs.paperTintIntensity.coerceIn(0f, 1f)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Intensità", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    state = tintSliderState,
                    onValueChange = { v ->
                        tintSliderState.value = v
                        onPrefsChange { it.copy(paperTintIntensity = v) }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    ToggleRow(
        title = "Smart Panel View",
        subtitle = "Tocca per zoomare vignetta dopo vignetta (ordine LTR/RTL automatico)",
        checked = userPrefs.smartPanelView,
        onChange = { v -> onPrefsChange { it.copy(smartPanelView = v) } },
    )

    ToggleRow(
        title = "Sfalsa copertina",
        subtitle = "Mantiene la Pagina 1 singola in doppia pagina (orizzontale/tablet) così le tavole 2-3, 4-5 combaciano",
        checked = userPrefs.offsetCoverPage,
        onChange = { v -> onPrefsChange { it.copy(offsetCoverPage = v) } },
    )

    ToggleRow(
        title = "Adatta tavole doppie",
        subtitle = "Mostra automaticamente a pagina intera le tavole panoramiche più larghe che alte",
        checked = userPrefs.autoFitDoubleSpreads,
        onChange = { v -> onPrefsChange { it.copy(autoFitDoubleSpreads = v) } },
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Aree di tocco (Tap Zones)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TapZonePreset.entries.forEach { preset ->
                ReaderOptionPillChip(
                    label = preset.shortLabel(),
                    selected = userPrefs.tapZonePreset == preset,
                    onClick = { onPrefsChange { it.copy(tapZonePreset = preset) } },
                )
            }
        }
        Text(
            text = userPrefs.tapZonePreset.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (onPinPage !== EmptyPinCallback) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Quick Peek", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = pinLabel,
                onValueChange = { pinLabel = it.take(32) },
                label = { Text("Etichetta (es. Mappa del Mondo)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = { onPinPage(pinLabel); pinLabel = "" },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp),
            ) {
                Text("Fissa pagina come riferimento", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }

            if (pinnedReferences.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pinnedReferences.forEach { pin ->
                        InputChip(
                            selected = pin.pageIndex == currentPage,
                            onClick = { onUnpinPage(pin.pageIndex) },
                            label = {
                                Text(
                                    text = "${pin.label} • pag. ${pin.pageIndex + 1} ✕",
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            shape = CircleShape,
                        )
                    }
                }
                Text(
                    "Tocca un riferimento per rimuoverlo. Durante la lettura, tieni premuto il chip sul bordo destro per sbirciare.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal val EmptyPinCallback: (String) -> Unit = {}

private fun TapZonePreset.shortLabel(): String = when (this) {
    TapZonePreset.STANDARD -> "Standard"
    TapZonePreset.KINDLE_L -> "Forma a L"
    TapZonePreset.WIDE_EDGES -> "Bordi ampi"
    TapZonePreset.CENTER_ONLY -> "Solo swipe"
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
