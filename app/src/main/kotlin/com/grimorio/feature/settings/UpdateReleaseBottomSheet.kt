package com.grimorio.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.GrimorioTheme
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.updater.AvailableUpdateInfo
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Replica fedele dei Dialog M3 Expressive Figma:
 * - **07 · Aggiorna app**: cerchio icona download (`↓`), titolo `"Aggiorna app"`,
 *   sottotitolo `"Versione disponibile: X.Y.Z"`, descrizione, progress bar reale durante il download,
 *   pulsante pillola tenue `"Annulla"` + pillola viola piena `"Scarica e installa"`.
 * - **08 · Aggiornamento completato**: cerchio icona spunta (`✓`), titolo `"Aggiornamento completato"`,
 *   sottotitolo versione e pulsante pillola viola pieno `"Fine"`.
 */
@Composable
fun UpdateReleaseBottomSheet(
    update: AvailableUpdateInfo,
    downloadState: ApkDownloadUiState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onAuthorizeOrInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast
    val reduceMotion = LocalReduceMotion.current
    val isCompleted = downloadState is ApkDownloadUiState.ReadyToInstall
    var showChangelog by remember { mutableStateOf(false) }

    val entryProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            entryProgress.snapTo(1f)
        } else {
            entryProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = GrimorioShapes.Dialog,
            color = MaterialTheme.colorScheme.surface,
            border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    val p = entryProgress.value
                    alpha = p
                    val s = 0.92f + 0.08f * p
                    scaleX = s
                    scaleY = s
                }
                .animateContentSize(
                    animationSpec = if (reduceMotion) snap() else spring(stiffness = Spring.StiffnessMediumLow),
                ),
        ) {
            if (isCompleted) {
                // ───────────────────── 08 · Aggiornamento completato ─────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(ext.iconCircleContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Aggiornamento completato",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Versione ${update.parsedVersion}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Text(
                        text = "Il pacchetto APK è stato scaricato e avviato per l'installazione.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onAuthorizeOrInstall,
                            shape = GrimorioShapes.Pill,
                            color = ext.topBarCircleContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Text(
                                text = "Installa APK",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                            )
                        }

                        Button(
                            onClick = onDismiss,
                            shape = GrimorioShapes.Pill,
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 11.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(
                                text = "Fine",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            } else {
                // ───────────────────── 07 · Aggiorna app ─────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // In alto a sinistra: cerchio icona download (↓)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(ext.iconCircleContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.ArrowDownward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Aggiorna app",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Versione disponibile: ${update.parsedVersion}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Text(
                        text = "Scarica e installa l'aggiornamento senza uscire da Grimorio.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (update.changelogMarkdown.isNotBlank()) {
                        Text(
                            text = if (showChangelog) "Nascondi note di rilascio" else "Mostra note di rilascio (${update.matchedAbiLabel})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable { showChangelog = !showChangelog },
                        )

                        AnimatedVisibility(visible = showChangelog) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(14.dp),
                                ) {
                                    FormattedChangelog(markdown = update.changelogMarkdown)
                                }
                            }
                        }
                    }

                    // Dynamic Progress / Permission / Error Feedback
                    when (downloadState) {
                        ApkDownloadUiState.Idle -> Unit

                        is ApkDownloadUiState.Downloading -> {
                            val prog = downloadState.progress
                            val pct = (prog.fraction * 100).roundToInt().coerceIn(0, 100)
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Download in corso…",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = if (prog.totalBytes > 0L) "$pct %" else formatMegaBytes(prog.downloadedBytes),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                    }

                                    if (prog.totalBytes > 0L) {
                                        LinearProgressIndicator(
                                            progress = { prog.fraction },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(7.dp)
                                                .clip(CircleShape)
                                                .semantics {
                                                    contentDescription = "Progresso download aggiornamento"
                                                    stateDescription = "$pct per cento"
                                                },
                                        )
                                        Text(
                                            text = "${formatMegaBytes(prog.downloadedBytes)} di ${formatMegaBytes(prog.totalBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(7.dp)
                                                .clip(CircleShape),
                                        )
                                    }
                                }
                            }
                        }

                        is ApkDownloadUiState.AwaitingInstallPermission -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "APK scaricato. Consenti a Grimorio di installare aggiornamenti nelle impostazioni di Android.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }

                        is ApkDownloadUiState.Error -> {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = downloadState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }

                        is ApkDownloadUiState.ReadyToInstall -> Unit
                    }

                    // In basso a destra: pillola tenue "Annulla" + pillola viola piena "Scarica e installa"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = {
                                if (downloadState is ApkDownloadUiState.Downloading) {
                                    onCancelDownload()
                                } else {
                                    onDismiss()
                                }
                            },
                            shape = GrimorioShapes.Pill,
                            color = ext.topBarCircleContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Text(
                                text = "Annulla",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                            )
                        }

                        val isDownloading = downloadState is ApkDownloadUiState.Downloading
                        val primaryLabel = when (downloadState) {
                            is ApkDownloadUiState.AwaitingInstallPermission -> "Autorizza e installa"
                            is ApkDownloadUiState.Error -> "Riprova"
                            is ApkDownloadUiState.Downloading -> "Scaricamento…"
                            else -> "Scarica e installa"
                        }

                        Button(
                            onClick = {
                                when (downloadState) {
                                    is ApkDownloadUiState.AwaitingInstallPermission -> onAuthorizeOrInstall()
                                    else -> onStartDownload()
                                }
                            },
                            enabled = !isDownloading,
                            shape = GrimorioShapes.Pill,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(
                                text = primaryLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormattedChangelog(markdown: String) {
    val lines = remember(markdown) {
        markdown.lines().map { it.trimEnd() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { rawLine ->
            val trimmed = rawLine.trim()
            when {
                trimmed.isEmpty() -> Spacer(Modifier.height(2.dp))
                trimmed.startsWith("### ") -> Text(
                    text = parseInlineBold(trimmed.removePrefix("### ")),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                trimmed.startsWith("## ") || trimmed.startsWith("# ") -> Text(
                    text = parseInlineBold(trimmed.removePrefix("## ").removePrefix("# ")),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = parseInlineBold(trimmed.substring(2)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                else -> Text(
                    text = parseInlineBold(trimmed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun parseInlineBold(text: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < text.length) {
        val open = text.indexOf("**", startIndex = index)
        if (open == -1) {
            append(text.substring(index))
            break
        }
        val close = text.indexOf("**", startIndex = open + 2)
        if (close == -1) {
            append(text.substring(index))
            break
        }
        append(text.substring(index, open))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(text.substring(open + 2, close))
        }
        index = close + 2
    }
}

private fun formatMegaBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.ITALY, "%.1f MB", mb)
    } else {
        String.format(Locale.ITALY, "%.0f KB", bytes.toDouble() / 1024.0)
    }
}
