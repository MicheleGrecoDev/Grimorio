package com.grimorio.feature.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.italianLabel
import com.grimorio.core.model.util.readableLocation

/**
 * "Scheda Dettaglio" additions: where the file lives inside the SAF library, the exact page
 * counter, an interactive reading-status selector and the per-book history reset button.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReadingLocationAndStatusCard(
    item: LibraryItem,
    estimatedRemainingLabel: String?,
    cardBorder: BorderStroke?,
    onSetStatus: (ReadingStatus) -> Unit,
    onClearHistory: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val progress = item.progress

    Card(
        shape = RoundedCornerShape(24.dp),
        border = cardBorder,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    Icon(
                        GrimorioIcons.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Posizione in memoria", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                SelectionContainer {
                    Text(
                        text = item.readableLocation(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Avanzamento", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = if (progress != null && progress.totalPages > 0) {
                        "Pag. ${progress.currentPage + 1} / ${progress.totalPages} • ${(progress.progressPercent * 100).toInt()}%"
                    } else {
                        "Non iniziato"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (!estimatedRemainingLabel.isNullOrBlank()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tempo stimato rimanente", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = estimatedRemainingLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Text("Stato di lettura", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            val statuses = ReadingStatus.entries
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                statuses.forEachIndexed { index, status ->
                    SegmentedButton(
                        selected = item.readingStatus == status,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onSetStatus(status)
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, statuses.size),
                    ) {
                        Text(status.italianLabel(), maxLines = 1)
                    }
                }
            }

            OutlinedButton(
                onClick = onClearHistory,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(GrimorioIcons.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Cancella cronologia di questo volume", fontWeight = FontWeight.Bold)
            }
        }
    }
}
