package com.grimorio.feature.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.grimorio.app.ui.components.GrimorioOverlineLabel
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.GrimorioTheme
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.model.LibraryItem
import java.io.File

/**
 * Material 3 Expressive End-of-Volume completion screen shown when the user reaches and
 * advances past the last page of a volume.
 *
 * - If [nextVolume] is resolved (according to [com.grimorio.core.model.util.NextVolumeResolver]),
 *   displays a preview card and the direct primary CTA `"Inizia [Nome Prossimo Volume] →"`.
 * - If [nextVolume] is `null` (standalone book/comic or final volume in series), displays only
 *   the clean completion card without suggesting any unrelated volume.
 */
@Composable
fun EndOfVolumeScreen(
    completedTitle: String,
    totalPages: Int,
    nextVolume: LibraryItem?,
    onStartNextVolume: (LibraryItem) -> Unit,
    onReturnToLastPage: () -> Unit,
    onCloseReader: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(ext.iconCircleContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = GrimorioIcons.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp),
                )
            }

            Surface(
                shape = GrimorioShapes.Pill,
                color = ext.iconCircleContainer,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Text(
                    text = "VOLUME COMPLETATO",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            Text(
                text = completedTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = "Hai completato tutte le $totalPages pagine di questo volume.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (nextVolume != null) {
                Card(
                    shape = GrimorioShapes.HeroCard,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (highContrast) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        },
                    ),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        GrimorioOverlineLabel(
                            text = "PROSSIMO VOLUME NELLA SERIE",
                            color = MaterialTheme.colorScheme.primary,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            val coverFile = nextVolume.coverCachePath?.let(::File)?.takeIf { it.exists() }
                            Box(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(80.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (coverFile != null) {
                                    AsyncImage(
                                        model = coverFile,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = GrimorioIcons.AutoStories,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = nextVolume.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = nextVolume.format.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Button(
                            onClick = { onStartNextVolume(nextVolume) },
                            shape = GrimorioShapes.Pill,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Inizia ${nextVolume.title} →",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onReturnToLastPage,
                    shape = CircleShape,
                ) {
                    Icon(
                        imageVector = GrimorioIcons.ChevronLeft,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Ultima pagina",
                        fontWeight = FontWeight.Bold,
                    )
                }

                FilledTonalButton(
                    onClick = onCloseReader,
                    shape = CircleShape,
                ) {
                    Text(
                        text = "Chiudi lettore",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
