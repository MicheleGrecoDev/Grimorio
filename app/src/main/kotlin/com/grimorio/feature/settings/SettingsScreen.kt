package com.grimorio.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.BuildConfig
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.components.GrimorioOverlineLabel
import com.grimorio.app.ui.components.GrimorioSettingCard
import com.grimorio.app.ui.components.GrimorioTopBar
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioColorSchemes
import com.grimorio.app.ui.theme.GrimorioExpressiveTheme
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.GrimorioTheme
import com.grimorio.app.ui.theme.LocalIsDarkTheme
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.PaletteSwatch
import com.grimorio.app.ui.theme.dynamicColorSupported
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.preferences.AppPalette
import com.grimorio.core.preferences.PaperTint
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.core.preferences.ThemeMode
import com.grimorio.core.preferences.UserPreferences
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val GLOBAL_READER_OVERRIDE_ID = "global"

private enum class ActiveSettingsModal {
    THEME,
    TEXT_SIZE,
    PALETTE,
    READING_DIRECTION,
    PAGE_SCALE,
    VISUAL_COMFORT,
    ERGONOMICS,
    BACKUP,
}

@Composable
fun SettingsRoute(
    onNavigateBack: () -> Unit,
    onOpenProtectedShelf: () -> Unit = {},
    onOpenWifiDrop: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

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

    val globalReaderOverride by container.readerSettingsOverrideDao
        .observeOverride(GLOBAL_READER_OVERRIDE_ID)
        .collectAsStateWithLifecycle(initialValue = null)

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
        globalReadingDirection = globalReaderOverride?.readingDirection ?: ReadingDirection.RTL,
        globalScaleType = globalReaderOverride?.scaleType ?: ReaderScaleType.FIT_PAGE,
        onUpdateGlobalReaderDefaults = { dir, scale ->
            coroutineScope.launch {
                container.readerSettingsOverrideDao.upsertOverride(
                    ReaderSettingsOverrideEntity(
                        targetId = GLOBAL_READER_OVERRIDE_ID,
                        readingDirection = dir,
                        scaleType = scale,
                        autoCrop = globalReaderOverride?.autoCrop ?: false,
                        keepScreenOn = prefs.keepScreenOn,
                    ),
                )
            }
        },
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
        onOpenHistory = onOpenHistory,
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
    onOpenHistory: () -> Unit = {},
    globalReadingDirection: ReadingDirection = ReadingDirection.RTL,
    globalScaleType: ReaderScaleType = ReaderScaleType.FIT_PAGE,
    onUpdateGlobalReaderDefaults: (ReadingDirection, ReaderScaleType) -> Unit = { _, _ -> },
    onSnackbarShown: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast
    var activeModal by remember { mutableStateOf<ActiveSettingsModal?>(null) }

    LaunchedEffect(updaterState.snackbarMessage) {
        val msg = updaterState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onSnackbarShown()
    }

    val themeSubtitle = when {
        prefs.themeMode == ThemeMode.DARK && prefs.amoledBlack -> "AMOLED"
        prefs.themeMode == ThemeMode.DARK -> "Scuro"
        prefs.themeMode == ThemeMode.LIGHT -> "Chiaro"
        else -> "Sistema"
    }

    val textSizeSubtitle = buildString {
        append(if (prefs.accessibleFont) "Alta leggibilità (Atkinson)" else "Predefinita")
        if (prefs.highContrast) append(" · Contrasto elevato")
    }

    val paletteSubtitle = buildString {
        if (prefs.useDynamicColor && dynamicColorSupported) {
            append("Dinamico (Monet)")
        } else {
            append(prefs.palette.label)
        }
        if (prefs.dynamicCoverColors) append(" · Copertina attiva")
    }

    val directionSubtitle = when (globalReadingDirection) {
        ReadingDirection.RTL -> "Da destra a sinistra"
        ReadingDirection.LTR -> "Da sinistra a destra"
        ReadingDirection.VERTICAL_WEBTOON -> "Webtoon"
    }

    val scaleSubtitle = when (globalScaleType) {
        ReaderScaleType.FIT_PAGE, ReaderScaleType.ORIGINAL -> "Adatta allo schermo"
        ReaderScaleType.FIT_WIDTH -> "Adatta alla larghezza"
        ReaderScaleType.FIT_HEIGHT -> "Adatta all'altezza"
    }

    val visualComfortSubtitle = buildList {
        if (prefs.nightDimmerEnabled) add("Filtro notturno ${(prefs.nightDimmerLevel * 100).roundToInt()}%")
        if (prefs.readerGrayscale) add("Scala di grigi")
        if (prefs.reduceMotion) add("Animazioni ridotte")
    }.ifEmpty { listOf("Animazioni fluide · Colori naturali") }.joinToString(" · ")

    val ergonomicsSubtitle = buildList {
        if (prefs.volumeKeysNavigation) add("Tasti volume")
        if (prefs.keepScreenOn) add("Schermo attivo")
        if (prefs.shakeToSurprise) add("Scuoti attivo")
    }.ifEmpty { listOf("Controlli standard") }.joinToString(" · ")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            GrimorioTopBar(
                title = "Impostazioni",
                onNavigateBack = onNavigateBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Titolo Pagina: Grande "Impostazioni" bold in alto a sinistra
            Text(
                text = "Impostazioni",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 6.dp),
            )

            // ───────────────────── GRUPPO 1: ASPETTO ─────────────────────
            SettingsGroupColumn(header = "ASPETTO") {
                GrimorioSettingCard(
                    icon = GrimorioIcons.Palette,
                    title = "Tema",
                    subtitle = themeSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.THEME },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.TextFields,
                    title = "Dimensione del testo",
                    subtitle = textSizeSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.TEXT_SIZE },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Tune,
                    title = "Palette e colori",
                    subtitle = paletteSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.PALETTE },
                )
            }

            // ───────────────────── GRUPPO 2: LETTURA ─────────────────────
            SettingsGroupColumn(header = "LETTURA") {
                GrimorioSettingCard(
                    icon = GrimorioIcons.SwapHoriz,
                    title = "Direzione delle tavole",
                    subtitle = directionSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.READING_DIRECTION },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.FitScreen,
                    title = "Adattamento pagina",
                    subtitle = scaleSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.PAGE_SCALE },
                )
            }

            // ───────────────────── GRUPPO 3: LIBRERIA & DATI (Preservazione) ─────────────────────
            SettingsGroupColumn(header = "LIBRERIA E DATI") {
                GrimorioSettingCard(
                    icon = GrimorioIcons.FolderOpen,
                    title = "Cartella libreria",
                    subtitle = readableRootFolderPath,
                    onClick = onChangeRootFolderClick,
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.History,
                    title = "Cronologia di lettura",
                    subtitle = "Sessioni recenti e progressi registrati",
                    onClick = onOpenHistory,
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Wifi,
                    title = "Grimorio Wi-Fi Drop",
                    subtitle = "Trasferimento libri via browser su rete locale",
                    onClick = onOpenWifiDrop,
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Archive,
                    title = "Backup e ripristino (.zip)",
                    subtitle = if (updaterState.isBackupBusy) "Operazione backup in corso…" else "Esporta o importa progressi, metadati e ritagli",
                    onClick = { activeModal = ActiveSettingsModal.BACKUP },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Lock,
                    title = "Scaffale protetto",
                    subtitle = "Volumi riservati protetti da biometria",
                    onClick = onOpenProtectedShelf,
                )
            }

            // ───────────────────── GRUPPO 4: ACCESSIBILITÀ (Preservazione) ─────────────────────
            SettingsGroupColumn(header = "ACCESSIBILITÀ") {
                GrimorioSettingCard(
                    icon = GrimorioIcons.Visibility,
                    title = "Comfort visivo",
                    subtitle = visualComfortSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.VISUAL_COMFORT },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.AutoStories,
                    title = "Ergonomia e tasti",
                    subtitle = ergonomicsSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.ERGONOMICS },
                )
            }

            // ───────────────────── CARD INFORMAZIONI IN FONDO (#EAE0F8) ─────────────────────
            Card(
                shape = GrimorioShapes.HeroCard,
                border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                colors = CardDefaults.cardColors(
                    containerColor = ext.infoCardContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GrimorioOverlineLabel(
                        text = "INFORMAZIONI",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Versione ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = ext.onInfoCardContainer,
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        runCatching {
                                            uriHandler.openUri("https://github.com/MicheleGrecoDev/Grimorio")
                                        }
                                    }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(
                                    text = "MicheleGrecoDev ↗",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    textDecoration = TextDecoration.Underline,
                                )
                            }
                        }

                        Surface(
                            onClick = onCheckUpdatesClick,
                            enabled = !updaterState.isChecking,
                            shape = GrimorioShapes.Pill,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (updaterState.isChecking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = GrimorioIcons.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Text(
                                    text = "Aggiorna",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    Text(
                        text = "GNU GPLv3 · 100% Offline · Nessuna telemetria",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    // ───────────────────── BOTTOM SHEETS DI CONFIGURAZIONE ─────────────────────

    when (activeModal) {
        ActiveSettingsModal.THEME -> {
            SettingsSheetContainer(
                title = "Tema",
                onDismiss = { activeModal = null },
            ) {
                val isAmoledSelected = prefs.themeMode == ThemeMode.DARK && prefs.amoledBlack
                val items = listOf(
                    Triple("Sistema", "Segue automaticamente il tema di Android", prefs.themeMode == ThemeMode.SYSTEM),
                    Triple("Chiaro", "Sfondo lavanda chiarissimo (#FAF8FF)", prefs.themeMode == ThemeMode.LIGHT),
                    Triple("Scuro", "Tema scuro riposante per la sera", prefs.themeMode == ThemeMode.DARK && !prefs.amoledBlack),
                    Triple("AMOLED", "Nero puro (#000000) per schermi OLED", isAmoledSelected),
                )

                items.forEachIndexed { idx, (label, desc, selected) ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { RadioButton(selected = selected, onClick = null) },
                        headlineContent = { Text(label, fontWeight = FontWeight.Bold) },
                        supportingContent = { Text(desc) },
                        modifier = Modifier
                            .clip(GrimorioShapes.ListCard)
                            .clickable {
                                when (idx) {
                                    0 -> onUpdate { it.copy(themeMode = ThemeMode.SYSTEM, amoledBlack = false) }
                                    1 -> onUpdate { it.copy(themeMode = ThemeMode.LIGHT, amoledBlack = false) }
                                    2 -> onUpdate { it.copy(themeMode = ThemeMode.DARK, amoledBlack = false) }
                                    3 -> onUpdate { it.copy(themeMode = ThemeMode.DARK, amoledBlack = true) }
                                }
                                activeModal = null
                            },
                    )
                }
            }
        }

        ActiveSettingsModal.TEXT_SIZE -> {
            SettingsSheetContainer(
                title = "Dimensione e leggibilità testo",
                onDismiss = { activeModal = null },
            ) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { RadioButton(selected = !prefs.accessibleFont, onClick = null) },
                    headlineContent = { Text("Predefinita", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Tipografia standard Material 3 Expressive") },
                    modifier = Modifier
                        .clip(GrimorioShapes.ListCard)
                        .clickable { onUpdate { it.copy(accessibleFont = false) } },
                )
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { RadioButton(selected = prefs.accessibleFont, onClick = null) },
                    headlineContent = { Text("Alta leggibilità (Atkinson Hyperlegible)", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Spaziatura maggiorata progettata dal Braille Institute") },
                    modifier = Modifier
                        .clip(GrimorioShapes.ListCard)
                        .clickable { onUpdate { it.copy(accessibleFont = true) } },
                )
                HorizontalDivider()
                SwitchRow(
                    title = "Contrasto elevato",
                    subtitle = "Testi più netti e bordi definiti su tutte le card",
                    checked = prefs.highContrast,
                    onCheckedChange = { v -> onUpdate { it.copy(highContrast = v) } },
                )
            }
        }

        ActiveSettingsModal.PALETTE -> {
            SettingsSheetContainer(
                title = "Palette e colori",
                onDismiss = { activeModal = null },
            ) {
                ThemePreviewCard(prefs)
                PaletteCarousel(prefs, onUpdate)
                SwitchRow(
                    title = "Colore dinamico da copertina",
                    subtitle = "Adatta gli accenti della scheda contenuto ai colori della copertina",
                    checked = prefs.dynamicCoverColors,
                    onCheckedChange = { checked -> onUpdate { it.copy(dynamicCoverColors = checked) } },
                )
            }
        }

        ActiveSettingsModal.READING_DIRECTION -> {
            SettingsSheetContainer(
                title = "Direzione delle tavole",
                onDismiss = { activeModal = null },
            ) {
                val dirs = listOf(
                    Triple(ReadingDirection.RTL, "Da destra a sinistra", "Ideale per Manga giapponesi"),
                    Triple(ReadingDirection.LTR, "Da sinistra a destra", "Ideale per Comics occidentali, PDF ed EPUB"),
                    Triple(ReadingDirection.VERTICAL_WEBTOON, "Webtoon", "Scorrimento verticale continuo senza interruzioni"),
                )
                dirs.forEach { (dir, label, desc) ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { RadioButton(selected = globalReadingDirection == dir, onClick = null) },
                        headlineContent = { Text(label, fontWeight = FontWeight.Bold) },
                        supportingContent = { Text(desc) },
                        modifier = Modifier
                            .clip(GrimorioShapes.ListCard)
                            .clickable {
                                onUpdateGlobalReaderDefaults(dir, globalScaleType)
                            },
                    )
                }

                HorizontalDivider()
                GrimorioOverlineLabel(text = "STRUMENTI LETTURA NEXT-GEN")

                SwitchRow(
                    title = "Smart Panel View",
                    subtitle = "Zoom guidato vignetta per vignetta al tocco",
                    checked = prefs.smartPanelView,
                    onCheckedChange = { v -> onUpdate { it.copy(smartPanelView = v) } },
                )
                SwitchRow(
                    title = "Dark mode intelligente (Manga B/N)",
                    subtitle = "Inverte solo le tavole monocromatiche preservando le pagine a colori",
                    checked = prefs.smartDarkManga,
                    onCheckedChange = { v -> onUpdate { it.copy(smartDarkManga = v) } },
                )

                Text("Tinta carta", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaperTint.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.paperTint == preset,
                            onClick = { onUpdate { it.copy(paperTint = preset) } },
                            shape = CircleShape,
                            label = { Text(preset.label) },
                        )
                    }
                }

                Text("Aree di tocco (Tap Zones)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TapZonePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.tapZonePreset == preset,
                            onClick = { onUpdate { it.copy(tapZonePreset = preset) } },
                            shape = CircleShape,
                            label = { Text(preset.label) },
                        )
                    }
                }
            }
        }

        ActiveSettingsModal.PAGE_SCALE -> {
            SettingsSheetContainer(
                title = "Adattamento pagina",
                onDismiss = { activeModal = null },
            ) {
                val scales = listOf(
                    Triple(ReaderScaleType.FIT_PAGE, "Adatta allo schermo", "Mostra l'intera pagina senza tagli"),
                    Triple(ReaderScaleType.FIT_WIDTH, "Adatta alla larghezza", "Riempie tutta la larghezza disponibile"),
                    Triple(ReaderScaleType.FIT_HEIGHT, "Adatta all'altezza", "Riempie l'altezza dello schermo"),
                )
                scales.forEach { (st, label, desc) ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { RadioButton(selected = globalScaleType == st, onClick = null) },
                        headlineContent = { Text(label, fontWeight = FontWeight.Bold) },
                        supportingContent = { Text(desc) },
                        modifier = Modifier
                            .clip(GrimorioShapes.ListCard)
                            .clickable {
                                onUpdateGlobalReaderDefaults(globalReadingDirection, st)
                            },
                    )
                }

                HorizontalDivider()
                SwitchRow(
                    title = "Adatta automaticamente tavole doppie",
                    subtitle = "Mostra a pagina intera le tavole panoramiche più larghe che alte",
                    checked = prefs.autoFitDoubleSpreads,
                    onCheckedChange = { v -> onUpdate { it.copy(autoFitDoubleSpreads = v) } },
                )
            }
        }

        ActiveSettingsModal.VISUAL_COMFORT -> {
            SettingsSheetContainer(
                title = "Comfort visivo e movimento",
                onDismiss = { activeModal = null },
            ) {
                SwitchRow(
                    title = "Riduci animazioni",
                    subtitle = "Disattiva molle e transizioni per passaggi istantanei",
                    checked = prefs.reduceMotion,
                    onCheckedChange = { checked -> onUpdate { it.copy(reduceMotion = checked) } },
                )
                SwitchRow(
                    title = "Filtro lettura notturna",
                    subtitle = "Oscura il lettore sotto la luminosità minima dello schermo",
                    checked = prefs.nightDimmerEnabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(nightDimmerEnabled = checked) } },
                )
                AnimatedVisibility(visible = prefs.nightDimmerEnabled) {
                    val percent = (prefs.nightDimmerLevel * 100).roundToInt()
                    Row(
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
                        Text("$percent%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
                SwitchRow(
                    title = "Scala di grigi nel lettore",
                    subtitle = "Riduce l'affaticamento visivo con tavole molto sature",
                    checked = prefs.readerGrayscale,
                    onCheckedChange = { checked -> onUpdate { it.copy(readerGrayscale = checked) } },
                )
            }
        }

        ActiveSettingsModal.ERGONOMICS -> {
            SettingsSheetContainer(
                title = "Ergonomia e tasti fisici",
                onDismiss = { activeModal = null },
            ) {
                SwitchRow(
                    title = "Tasti volume per sfogliare",
                    subtitle = "Volume giù = pagina successiva, Volume su = pagina precedente",
                    checked = prefs.volumeKeysNavigation,
                    onCheckedChange = { checked -> onUpdate { it.copy(volumeKeysNavigation = checked) } },
                )
                SwitchRow(
                    title = "Inverti direzione tasti volume",
                    subtitle = "Scambia Volume su e Volume giù",
                    checked = prefs.invertVolumeKeys,
                    enabled = prefs.volumeKeysNavigation,
                    onCheckedChange = { checked -> onUpdate { it.copy(invertVolumeKeys = checked) } },
                )
                SwitchRow(
                    title = "Schermo sempre acceso in lettura",
                    subtitle = "Impedisce lo spegnimento automatico mentre leggi",
                    checked = prefs.keepScreenOn,
                    onCheckedChange = { checked -> onUpdate { it.copy(keepScreenOn = checked) } },
                )
                SwitchRow(
                    title = "Scuoti per \"Sorprendimi\"",
                    subtitle = "Estrae un volume casuale scuotendo il telefono nella Home",
                    checked = prefs.shakeToSurprise,
                    onCheckedChange = { checked -> onUpdate { it.copy(shakeToSurprise = checked) } },
                )
            }
        }

        ActiveSettingsModal.BACKUP -> {
            SettingsSheetContainer(
                title = "Backup e ripristino locale",
                onDismiss = { activeModal = null },
            ) {
                Text(
                    text = "Esporta o ripristina progressi di lettura, metadati modificati, copertine personalizzate, ordini di lettura, glossario e Scrapbook in un unico archivio .zip offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = {
                        activeModal = null
                        onExportBackupClick()
                    },
                    enabled = !updaterState.isBackupBusy,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(GrimorioIcons.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Esporta backup (.zip)", fontWeight = FontWeight.Bold)
                }

                FilledTonalButton(
                    onClick = {
                        activeModal = null
                        onImportBackupClick()
                    },
                    enabled = !updaterState.isBackupBusy,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text("Ripristina da backup (.zip)", fontWeight = FontWeight.Bold)
                }
            }
        }

        null -> Unit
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

// ───────────────────────────── Componenti Sezione & Sheet ─────────────────────────────

@Composable
private fun SettingsGroupColumn(
    header: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GrimorioOverlineLabel(
            text = header,
            modifier = Modifier.padding(start = 4.dp),
        )
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheetContainer(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
            )
            content()
            Spacer(modifier = Modifier.height(12.dp))
        }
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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 2.dp),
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
                "Scegli \"Grimorio Indaco\" per la palette lavanda/viola originale oppure \"Dinamico (Monet)\" per i colori del dispositivo."
            } else {
                "Il colore dinamico Monet richiede Android 12 o successivo."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            .width(76.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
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
                    modifier = Modifier.size(18.dp),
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

@Composable
private fun ThemePreviewCard(prefs: UserPreferences) {
    GrimorioExpressiveTheme(preferences = prefs) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = GrimorioShapes.ListCard,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Anteprima del tema selezionato" },
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(14.dp))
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
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                    LinearProgressIndicator(
                        progress = { 0.45f },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(4.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Cronache del Grimorio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Button(onClick = {}, shape = CircleShape) {
                        Text("Apri nel lettore →", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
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
    Surface(
        shape = GrimorioShapes.ListCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                    )
                }
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}
