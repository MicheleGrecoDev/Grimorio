package com.grimorio.feature.reader

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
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
import androidx.compose.ui.unit.dp
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.preferences.PaperTint
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.core.preferences.UserPreferences

/** The four Next-Gen reader tools, shown inside the reader's quick settings sheet. */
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

    Text("Tinta carta", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperTint.entries.forEach { preset ->
            FilterChip(
                selected = userPrefs.paperTint == preset,
                onClick = { onPrefsChange { it.copy(paperTint = preset) } },
                shape = CircleShape,
                label = { Text(preset.label) },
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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

    ToggleRow(
        title = "Smart Panel View",
        subtitle = "Tocca per zoomare vignetta dopo vignetta (ordine LTR/RTL automatico)",
        checked = userPrefs.smartPanelView,
        onChange = { v -> onPrefsChange { it.copy(smartPanelView = v) } },
    )

    ToggleRow(
        title = "Adatta tavole doppie (Double-Page Spreads)",
        subtitle = "Mostra automaticamente a pagina intera le tavole panoramiche più larghe che alte",
        checked = userPrefs.autoFitDoubleSpreads,
        onChange = { v -> onPrefsChange { it.copy(autoFitDoubleSpreads = v) } },
    )

    Text("Aree di tocco (Tap Zones)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TapZonePreset.entries.forEach { preset ->
            FilterChip(
                selected = userPrefs.tapZonePreset == preset,
                onClick = { onPrefsChange { it.copy(tapZonePreset = preset) } },
                shape = CircleShape,
                label = { Text(preset.label) },
            )
        }
    }
    Text(
        text = userPrefs.tapZonePreset.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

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
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Fissa questa pagina come riferimento", fontWeight = FontWeight.Bold) }

    if (pinnedReferences.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            pinnedReferences.forEach { pin ->
                InputChip(
                    selected = pin.pageIndex == currentPage,
                    onClick = { onUnpinPage(pin.pageIndex) },
                    label = { Text("${pin.label} • pag. ${pin.pageIndex + 1}  ✕") },
                    shape = CircleShape,
                )
            }
            Text(
                "Tocca un riferimento per rimuoverlo. Durante la lettura, tieni premuto il chip sul bordo destro per sbirciare.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
