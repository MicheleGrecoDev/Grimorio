package com.grimorio.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.BuildConfig
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioColorSchemes
import com.grimorio.app.ui.theme.GrimorioExpressiveTheme
import com.grimorio.app.ui.theme.LocalIsDarkTheme
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.PaletteSwatch
import com.grimorio.app.ui.theme.dynamicColorSupported
import com.grimorio.app.ui.theme.resolveDarkTheme
import com.grimorio.core.preferences.AppPalette
import com.grimorio.core.preferences.ThemeMode
import com.grimorio.core.preferences.UserPreferences
import com.grimorio.core.updater.GitHubUpdaterRepository
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun SettingsRoute(
    onNavigateBack: () -> Unit,
    onOpenProtectedShelf: () -> Unit = {},
    onOpenWifiDrop: () -> Unit = {},
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModel: SettingsViewModel = viewModel {
        SettingsViewModel(
            repository = container.userPreferencesRepository,
            libraryPreferencesRepository = container.preferencesRepository,
            updaterRepository = container.gitHubUpdaterRepository,
            localBackupManager = container.localBackupManager,
            syncScheduler = container.syncScheduler,
        )
    }
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val readableRootFolderPath by viewModel.readableRootFolderPath.collectAsStateWithLifecycle()
    val updaterState by viewModel.updaterState.collectAsStateWithLifecycle()

    val rootFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = viewModel::onRootLibraryFolderChanged,
    )

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
        onResult = viewModel::exportBackupZip,
    )
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = viewModel::importBackupZip,
    )

    // Se l'utente torna dalle Impostazioni di sistema dopo aver concesso canRequestPackageInstalls,
    // avvia subito il Package Installer senza dover riscaricare l'APK.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.retryInstallIfPermitted(
                    onLaunchIntent = { intent -> runCatching { context.startActivity(intent) } },
                    autoOnly = true,
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsScreen(
        prefs = prefs,
        readableRootFolderPath = readableRootFolderPath,
        updaterState = updaterState,
        onUpdate = viewModel::update,
        onChangeRootFolderClick = { rootFolderPickerLauncher.launch(null) },
        onCheckUpdatesClick = viewModel::checkForUpdates,
        onStartUpdateDownload = {
            viewModel.startDownload { intent -> runCatching { context.startActivity(intent) } }
        },
        onCancelUpdateDownload = viewModel::cancelDownload,
        onAuthorizeOrInstallUpdate = {
            viewModel.retryInstallIfPermitted(
                onLaunchIntent = { intent -> runCatching { context.startActivity(intent) } },
                autoOnly = false,
            )
        },
        onDismissUpdateSheet = viewModel::dismissUpdateSheet,
        onExportBackupClick = {
            exportBackupLauncher.launch("grimorio_backup_${LocalDate.now()}.zip")
        },
        onImportBackupClick = {
            importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
        },
        onOpenProtectedShelf = onOpenProtectedShelf,
        onOpenWifiDrop = onOpenWifiDrop,
        onSnackbarShown = viewModel::consumeSnackbar,
        onNavigateBack = onNavigateBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    readableRootFolderPath: String = "Nessuna cartella selezionata",
    updaterState: UpdaterUiState,
    onUpdate: ((UserPreferences) -> UserPreferences) -> Unit,
    onChangeRootFolderClick: () -> Unit = {},
    onCheckUpdatesClick: () -> Unit,
    onStartUpdateDownload: () -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onAuthorizeOrInstallUpdate: () -> Unit,
    onDismissUpdateSheet: () -> Unit,
    onExportBackupClick: () -> Unit = {},
    onImportBackupClick: () -> Unit = {},
    onOpenProtectedShelf: () -> Unit = {},
    onOpenWifiDrop: () -> Unit = {},
    onSnackbarShown: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(updaterState.snackbarMessage) {
        val msg = updaterState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onSnackbarShown()
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = { Text("Impostazioni", fontWeight = FontWeight.Black) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(GrimorioIcons.ArrowBack, contentDescription = "Indietro")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            LibraryRootFolderSection(
                readablePath = readableRootFolderPath,
                onChangeFolderClick = onChangeRootFolderClick,
            )

            ThemePreviewCard(prefs)

            AppearanceSection(prefs, onUpdate)
            AccessibilitySections(prefs, onUpdate)
            LocalDataAndPrivacySection(
                isBackupBusy = updaterState.isBackupBusy,
                onExportBackupClick = onExportBackupClick,
                onImportBackupClick = onImportBackupClick,
                onOpenProtectedShelf = onOpenProtectedShelf,
                onOpenWifiDrop = onOpenWifiDrop,
            )
            AboutAndUpdatesSection(
                isCheckingUpdates = updaterState.isChecking,
                onCheckUpdatesClick = onCheckUpdatesClick,
            )

            Spacer(Modifier.height(24.dp))
        }
    }

    val pendingUpdate = updaterState.availableUpdate
    if (pendingUpdate != null) {
        UpdateReleaseBottomSheet(
            update = pendingUpdate,
            downloadState = updaterState.downloadState,
            onStartDownload = onStartUpdateDownload,
            onCancelDownload = onCancelUpdateDownload,
            onAuthorizeOrInstall = onAuthorizeOrInstallUpdate,
            onDismiss = onDismissUpdateSheet,
        )
    }
}

// ───────────────────────────── Cartella Libreria Unica ─────────────────────────────

@Composable
private fun LibraryRootFolderSection(
    readablePath: String,
    onChangeFolderClick: () -> Unit,
) {
    SettingsSection(title = "Cartella Libreria") {
        InfoRow(
            title = "Percorso cartella radice attuale",
            value = readablePath,
        )
        FilledTonalButton(
            onClick = onChangeFolderClick,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .height(50.dp),
        ) {
            Icon(
                imageVector = GrimorioIcons.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Cambia cartella libreria",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

// ───────────────────────────── Aspetto ─────────────────────────────

@Composable
private fun AppearanceSection(
    prefs: UserPreferences,
    onUpdate: ((UserPreferences) -> UserPreferences) -> Unit,
) {
    val effectiveDark = resolveDarkTheme(prefs.themeMode)

    SettingsSection(title = "Tema") {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            val options = listOf(
                ThemeMode.SYSTEM to "Sistema",
                ThemeMode.LIGHT to "Chiaro",
                ThemeMode.DARK to "Scuro",
            )
            options.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = prefs.themeMode == mode,
                    onClick = { onUpdate { it.copy(themeMode = mode) } },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    label = { Text(label, maxLines = 1, softWrap = false) },
                )
            }
        }
        SwitchRow(
            title = "Nero puro AMOLED",
            subtitle = if (effectiveDark) {
                "Sfondo #000000 per spegnere i pixel OLED e massimizzare il contrasto"
            } else {
                "Disponibile quando il tema è scuro"
            },
            checked = prefs.amoledBlack,
            enabled = effectiveDark,
            onCheckedChange = { checked -> onUpdate { it.copy(amoledBlack = checked) } },
        )
    }

    SettingsSection(title = "Colore primario") {
        PaletteCarousel(prefs, onUpdate)
        SwitchRow(
            title = "Colore dinamico da copertina",
            subtitle = "Nella scheda di un volume, adatta i colori alla sua copertina",
            checked = prefs.dynamicCoverColors,
            onCheckedChange = { checked -> onUpdate { it.copy(dynamicCoverColors = checked) } },
        )
    }
}

@Composable
private fun PaletteCarousel(
    prefs: UserPreferences,
    onUpdate: ((UserPreferences) -> UserPreferences) -> Unit,
) {
    val context = LocalContext.current
    val dark = LocalIsDarkTheme.current
    val monetActive = prefs.useDynamicColor && dynamicColorSupported

    val dynamicSwatch = remember(dark, context) {
        if (dynamicColorSupported) {
            val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            PaletteSwatch(scheme.primary, scheme.tertiary, scheme.primaryContainer)
        } else {
            null
        }
    }

    Column(modifier = Modifier.padding(top = 16.dp)) {
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (dynamicSwatch != null) {
                item(key = "dynamic") {
                    PaletteCircle(
                        label = "Dinamico (Monet)",
                        swatch = dynamicSwatch,
                        selected = monetActive,
                        onClick = { onUpdate { it.copy(useDynamicColor = true) } },
                    )
                }
            }
            items(AppPalette.entries, key = { it.name }) { palette ->
                PaletteCircle(
                    label = palette.label,
                    swatch = GrimorioColorSchemes.swatchFor(palette, dark),
                    selected = !monetActive && prefs.palette == palette,
                    onClick = { onUpdate { it.copy(useDynamicColor = false, palette = palette) } },
                )
            }
        }
        Text(
            text = if (dynamicColorSupported) {
                "Scegliendo una palette fissa il colore dinamico si disattiva."
            } else {
                "Il colore dinamico richiede Android 12 o successivo."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun PaletteCircle(
    label: String,
    swatch: PaletteSwatch,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = Modifier
            .width(80.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .border(width = if (selected) 3.dp else 1.dp, color = ring, shape = CircleShape)
                .padding(5.dp)
                .clip(CircleShape)
                .drawBehind {
                    drawArc(swatch.primary, startAngle = 90f, sweepAngle = 180f, useCenter = true)
                    drawArc(swatch.secondary, startAngle = 270f, sweepAngle = 180f, useCenter = true)
                    drawCircle(swatch.container, radius = size.minDimension * 0.24f, center = Offset(size.width / 2, size.height / 2))
                },
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = GrimorioIcons.Check,
                    contentDescription = null,
                    tint = swatch.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Mini-anteprima: finta card libro + pulsante, ridisegnata dal tema in tempo reale. */
@Composable
private fun ThemePreviewCard(prefs: UserPreferences) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Anteprima",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp),
        )
        GrimorioExpressiveTheme(preferences = prefs) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Anteprima del tema selezionato" },
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Finta card libro
                    Column(modifier = Modifier.width(96.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.7f)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primaryContainer,
                                            MaterialTheme.colorScheme.tertiaryContainer,
                                        ),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.AutoStories,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(32.dp),
                            )
                            LinearProgressIndicator(
                                progress = { 0.45f },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(5.dp),
                            )
                        }
                        Text(
                            text = "Cronache del Grimorio",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Buona lettura",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Così appariranno testi, schede e pulsanti.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = {}, shape = CircleShape) {
                            Text("Continua (Pag. 12/180)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = true, onClick = {}, shape = CircleShape, label = { Text("Manga") })
                            FilterChip(selected = false, onClick = {}, shape = CircleShape, label = { Text("Libri") })
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Accessibilità ─────────────────────────────

@Composable
private fun AccessibilitySections(
    prefs: UserPreferences,
    onUpdate: ((UserPreferences) -> UserPreferences) -> Unit,
) {
    SettingsSection(title = "Accessibilità · Tipografia e contrasto") {
        SwitchRow(
            title = "Font ad alta leggibilità",
            subtitle = "Atkinson Hyperlegible, progettato per chi ha difficoltà di lettura",
            checked = prefs.accessibleFont,
            onCheckedChange = { checked -> onUpdate { it.copy(accessibleFont = checked) } },
        )
        SwitchRow(
            title = "Contrasto elevato",
            subtitle = "Testi più netti e bordi sottili su card e controlli",
            checked = prefs.highContrast,
            onCheckedChange = { checked -> onUpdate { it.copy(highContrast = checked) } },
        )
    }

    SettingsSection(title = "Accessibilità · Comfort visivo") {
        SwitchRow(
            title = "Riduci animazioni",
            subtitle = "Niente molle né transizioni: passaggi istantanei",
            checked = prefs.reduceMotion,
            onCheckedChange = { checked -> onUpdate { it.copy(reduceMotion = checked) } },
        )
        SwitchRow(
            title = "Filtro lettura notturna",
            subtitle = "Oscura il reader sotto la luminosità minima dello schermo",
            checked = prefs.nightDimmerEnabled,
            onCheckedChange = { checked -> onUpdate { it.copy(nightDimmerEnabled = checked) } },
        )
        AnimatedVisibility(visible = prefs.nightDimmerEnabled) {
            val percent = (prefs.nightDimmerLevel * 100).roundToInt()
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Slider(
                    value = prefs.nightDimmerLevel,
                    onValueChange = { level -> onUpdate { it.copy(nightDimmerLevel = level) } },
                    valueRange = 0.1f..1f,
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = "Intensità del filtro notturno"
                            stateDescription = "$percent per cento"
                        },
                )
                Text("$percent%", style = MaterialTheme.typography.labelLarge)
            }
        }
        SwitchRow(
            title = "Scala di grigi nel reader",
            subtitle = "Riduce l'affaticamento con fumetti molto saturi",
            checked = prefs.readerGrayscale,
            onCheckedChange = { checked -> onUpdate { it.copy(readerGrayscale = checked) } },
        )
    }

    SettingsSection(title = "Accessibilità · Ergonomia") {
        SwitchRow(
            title = "Tasti volume per le pagine",
            subtitle = "Volume giù = pagina successiva, volume su = precedente",
            checked = prefs.volumeKeysNavigation,
            onCheckedChange = { checked -> onUpdate { it.copy(volumeKeysNavigation = checked) } },
        )
        SwitchRow(
            title = "Inverti direzione dei tasti",
            subtitle = null,
            checked = prefs.invertVolumeKeys,
            enabled = prefs.volumeKeysNavigation,
            onCheckedChange = { checked -> onUpdate { it.copy(invertVolumeKeys = checked) } },
        )
        SwitchRow(
            title = "Schermo sempre acceso in lettura",
            subtitle = "Solo mentre il reader è aperto",
            checked = prefs.keepScreenOn,
            onCheckedChange = { checked -> onUpdate { it.copy(keepScreenOn = checked) } },
        )
    }
}

// ───────────────────────────── Dati Locali, Backup & Privacy ─────────────────────────────

@Composable
private fun LocalDataAndPrivacySection(
    isBackupBusy: Boolean,
    onExportBackupClick: () -> Unit,
    onImportBackupClick: () -> Unit,
    onOpenProtectedShelf: () -> Unit,
    onOpenWifiDrop: () -> Unit,
) {
    SettingsSection(title = "Dati locali, backup e privacy") {
        FilledTonalButton(
            onClick = onOpenWifiDrop,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp)
                .height(48.dp),
        ) {
            Icon(GrimorioIcons.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Grimorio Wi-Fi Drop (Trasferimento LAN)", fontWeight = FontWeight.Bold)
        }
        InfoRow(
            title = "Backup & Ripristino Locale (.zip)",
            value = "Esporta o ripristina progressi, metadati modificati, copertine personalizzate, ordini di lettura, glossario e Scrapbook in un unico archivio offline.",
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(
                onClick = onExportBackupClick,
                enabled = !isBackupBusy,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Icon(GrimorioIcons.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Esporta .zip", fontWeight = FontWeight.Bold, maxLines = 1)
            }

            OutlinedButton(
                onClick = onImportBackupClick,
                enabled = !isBackupBusy,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Text("Ripristina .zip", fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }

        OutlinedButton(
            onClick = onOpenProtectedShelf,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .height(48.dp),
        ) {
            Icon(GrimorioIcons.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Apri Scaffale Protetto (Biometria)", fontWeight = FontWeight.Bold)
        }
    }
}

// ───────────────────────────── Info e Aggiornamenti ─────────────────────────────

@Composable
private fun AboutAndUpdatesSection(
    isCheckingUpdates: Boolean,
    onCheckUpdatesClick: () -> Unit,
) {
    SettingsSection(title = "Info e aggiornamenti") {
        InfoRow(
            title = "Versione installata",
            value = "v${BuildConfig.VERSION_NAME}",
        )
        InfoRow(
            title = "Canale GitHub Releases",
            value = "${GitHubUpdaterRepository.GITHUB_OWNER}/${GitHubUpdaterRepository.GITHUB_REPO}",
        )
        InfoRow(
            title = "Licenza & Privacy",
            value = "GNU GPLv3 · Nessuna telemetria né connessioni automatiche all'avvio",
        )

        FilledTonalButton(
            onClick = onCheckUpdatesClick,
            enabled = !isCheckingUpdates,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .height(52.dp),
        ) {
            if (isCheckingUpdates) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.2.dp,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Controllo aggiornamenti…",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                Icon(
                    imageVector = GrimorioIcons.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Controlla aggiornamenti",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

// ───────────────────────────── Componenti ─────────────────────────────

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp),
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(bottom = 6.dp), content = content)
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val contentAlpha = if (enabled) 1f else 0.38f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
