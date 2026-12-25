package com.grimorio.feature.glossary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.core.database.entity.SeriesNoteEntity
import kotlinx.coroutines.launch

/**
 * Personal Series Glossary Modal Bottom Sheet tied to [seriesFolderPath].
 * Callable both mid-reading inside the Reader and from the Volume Details screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesGlossarySheet(
    seriesFolderPath: String,
    seriesDisplayName: String,
    onDismiss: () -> Unit,
) {
    val container = LocalAppContainer.current
    val dao = container.seriesNoteDao
    val scope = rememberCoroutineScope()

    val notesFlow = remember(seriesFolderPath) { dao.observeForSeries(seriesFolderPath) }
    val notes by notesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var searchQuery by remember { mutableStateOf("") }
    var editingNote by remember { mutableStateOf<SeriesNoteEntity?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }

    var draftTitle by remember { mutableStateOf("") }
    var draftContent by remember { mutableStateOf("") }

    fun openEditor(existing: SeriesNoteEntity?) {
        editingNote = existing
        isCreatingNew = existing == null
        draftTitle = existing?.title.orEmpty()
        draftContent = existing?.content.orEmpty()
    }

    fun closeEditor() {
        editingNote = null
        isCreatingNew = false
        draftTitle = ""
        draftContent = ""
    }

    val filteredNotes = remember(notes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            notes
        } else {
            notes.filter {
                it.title.contains(q, ignoreCase = true) || it.content.contains(q, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Glossario della Serie",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = seriesDisplayName.ifBlank { "Cartella Principale" },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!isCreatingNew && editingNote == null) {
                    FilledTonalButton(
                        onClick = { openEditor(null) },
                        shape = CircleShape,
                    ) {
                        Icon(GrimorioIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Nuova voce", fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (isCreatingNew || editingNote != null) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (editingNote != null) "Modifica voce" else "Nuova voce nel glossario",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        OutlinedTextField(
                            value = draftTitle,
                            onValueChange = { draftTitle = it },
                            label = { Text("Termine / Personaggio / Luogo") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = draftContent,
                            onValueChange = { draftContent = it },
                            label = { Text("Appunti e dettagli") },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = ::closeEditor) {
                                Text("Annulla")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                enabled = draftTitle.isNotBlank() && draftContent.isNotBlank(),
                                shape = CircleShape,
                                onClick = {
                                    val cleanTitle = draftTitle.trim()
                                    val cleanContent = draftContent.trim()
                                    val targetId = editingNote?.id ?: 0L
                                    scope.launch {
                                        dao.upsert(
                                            SeriesNoteEntity(
                                                id = targetId,
                                                seriesFolderPath = seriesFolderPath,
                                                title = cleanTitle,
                                                content = cleanContent,
                                                updatedAt = System.currentTimeMillis(),
                                            ),
                                        )
                                        closeEditor()
                                    }
                                },
                            ) {
                                Text("Salva voce", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                if (notes.size >= 3 || searchQuery.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        shape = CircleShape,
                        placeholder = { Text("Cerca nel glossario della serie…") },
                        leadingIcon = { Icon(GrimorioIcons.Search, contentDescription = null) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(GrimorioIcons.Close, contentDescription = "Pulisci ricerca")
                                }
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (filteredNotes.isEmpty()) {
                    Text(
                        text = if (notes.isEmpty()) {
                            "Nessuna voce salvata per questa serie. Annota personaggi, fazioni, termini o indizi senza lasciare la lettura."
                        } else {
                            "Nessuna voce corrisponde a \"$searchQuery\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filteredNotes, key = { it.id }) { note ->
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = note.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = note.content,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                    IconButton(onClick = { openEditor(note) }) {
                                        Icon(
                                            imageVector = GrimorioIcons.Edit,
                                            contentDescription = "Modifica ${note.title}",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            scope.launch { dao.delete(note.id) }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = GrimorioIcons.DeleteOutline,
                                            contentDescription = "Elimina ${note.title}",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
