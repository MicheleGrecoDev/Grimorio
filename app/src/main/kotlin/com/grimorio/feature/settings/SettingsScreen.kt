package com.grimorio.feature.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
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
import com.grimorio.core.preferences.AnimationStyle
import com.grimorio.core.preferences.AppPalette
import com.grimorio.core.preferences.HomeCardDensity
import com.grimorio.core.preferences.HomeClickBehavior
import com.grimorio.core.preferences.PaperTint
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.core.preferences.ThemeMode
import com.grimorio.core.preferences.UiTextScale
import com.grimorio.core.preferences.UserPreferences
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val GLOBAL_READER_OVERRIDE_ID = "global"

private enum class ActiveSettingsModal {
    THEME,
    PALETTE,
    ANIMATION_STYLE,
    HOME_LAYOUT,
    TEXT_SIZE,
    READING_DIRECTION,
    PAGE_SCALE,
    READER_BRIGHTNESS,
    VISUAL_COMFORT,
    VOLUME_KEYS,
    HOME_CLICK_BEHAVIOR,
    CACHE_AND_BACKUP,
}

@Composable
fun SettingsRoute(
    onNavigateBack: () -> Unit,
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
            coverCacheManager = container.coverCacheManager,
        )
    }
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val readableRootFolderPath by viewModel.readableRootFolderPath.collectAsStateWithLifecycle()
    val updaterState by viewModel.updaterState.collectAsStateWithLifecycle()
    val coverCacheSizeBytes by viewModel.coverCacheSizeBytes.collectAsStateWithLifecycle()

    val globalReaderOverride by container.readerSettingsOverrideDao
        .observeOverride(GLOBAL_READER_OVERRIDE_ID)
        .collectAsStateWithLifecycle(initialValue = null)

    val rootFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri ->
            if (uri == null) {
                container.syncScheduler.cancelFolderSelectionTransition()
            } else {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                viewModel.onRootLibraryFolderChanged(uri)
            }
        },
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
                viewModel.refreshCoverCacheSize()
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
        coverCacheSizeBytes = coverCacheSizeBytes,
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
        onChangeRootFolderClick = {
            container.syncScheduler.beginFolderSelectionTransition()
            rootFolderPickerLauncher.launch(null)
        },
        onClearCoverCacheClick = viewModel::clearCoverCache,
        onExportBackupClick = {
            exportBackupLauncher.launch("grimorio-backup-${System.currentTimeMillis() / 1000}.zip")
        },
        onImportBackupClick = {
            importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
        },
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
        onSnackbarShown = viewModel::consumeSnackbar,
        onNavigateBack = onNavigateBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    readableRootFolderPath: String = "Nessuna cartella selezionata",
    coverCacheSizeBytes: Long = 0L,
    updaterState: UpdaterUiState,
    onUpdate: ((UserPreferences) -> UserPreferences) -> Unit,
    onChangeRootFolderClick: () -> Unit = {},
    onClearCoverCacheClick: () -> Unit = {},
    onExportBackupClick: () -> Unit = {},
    onImportBackupClick: () -> Unit = {},
    onCheckUpdatesClick: () -> Unit,
    onStartUpdateDownload: () -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onAuthorizeOrInstallUpdate: () -> Unit,
    onDismissUpdateSheet: () -> Unit,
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

    val themeSubtitle = buildString {
        when (prefs.themeMode) {
            ThemeMode.SYSTEM -> append("Sistema")
            ThemeMode.LIGHT -> append("Chiaro")
            ThemeMode.DARK -> append("Scuro")
        }
        if (prefs.amoledBlack) append(" · Nero Puro AMOLED")
    }

    val paletteSubtitle = if (prefs.useDynamicColor && dynamicColorSupported) {
        "Dinamico (Monet)"
    } else {
        prefs.palette.label
    }

    val homeLayoutSubtitle = buildList {
        add("Densità ${prefs.homeCardDensity.label.lowercase(Locale.ITALY)}")
        if (prefs.showHomeFormatBadges) add("Badge formato")
        if (prefs.showHomeProgressBars) add("Avanzamento")
    }.joinToString(" · ")

    val textSizeSubtitle = buildString {
        append(prefs.uiTextScale.label)
        if (prefs.accessibleFont) append(" · Atkinson Hyperlegible")
        if (prefs.highContrast) append(" · Contrasto elevato")
    }

    val directionSubtitle = when (globalReadingDirection) {
        ReadingDirection.RTL -> "Destra → Sinistra (Manga)"
        ReadingDirection.LTR -> "Sinistra → Destra (Comics/Libri)"
        ReadingDirection.VERTICAL_WEBTOON -> "Verticale (Webtoon)"
    }

    val scaleSubtitle = when (globalScaleType) {
        ReaderScaleType.FIT_PAGE, ReaderScaleType.ORIGINAL -> "Adatta allo schermo"
        ReaderScaleType.FIT_WIDTH -> "Adatta larghezza"
        ReaderScaleType.FIT_HEIGHT -> "Adatta altezza"
    }

    val brightnessSubtitle = if (prefs.customReaderBrightnessEnabled) {
        "Personalizzata ${(prefs.customReaderBrightness * 100).roundToInt()}%"
    } else {
        "Automatica di sistema"
    }

    val visualComfortSubtitle = buildList {
        if (prefs.paperTint != PaperTint.OFF) add("Tinta ${prefs.paperTint.label}")
        if (prefs.nightDimmerEnabled) add("Dimmer notturno ${(prefs.nightDimmerLevel * 100).roundToInt()}%")
        if (prefs.readerGrayscale) add("Scala di grigi")
    }.ifEmpty { listOf("Nessuno (colori originali)") }.joinToString(" · ")

    val volumeKeysSubtitle = when {
        !prefs.volumeKeysNavigation -> "Disattivati"
        prefs.invertVolumeKeys -> "Attivi · Direzione invertita"
        else -> "Attivi (Su = indietro, Giù = avanti)"
    }

    val formattedCacheSize = remember(coverCacheSizeBytes) { formatCacheBytes(coverCacheSizeBytes) }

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
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Text(
                text = "Impostazioni",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 6.dp),
            )

            // ───────────────────── SEZIONE A: ASPETTO & ESTETICA ─────────────────────
            SettingsGroupColumn(header = "ASPETTO & ESTETICA") {
                GrimorioSettingCard(
                    icon = GrimorioIcons.Palette,
                    title = "Tema",
                    subtitle = themeSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.THEME },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Tune,
                    title = "Colore principale",
                    subtitle = paletteSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.PALETTE },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Image,
                    title = "Colore dinamico da copertina",
                    subtitle = if (prefs.dynamicCoverColors) {
                        "Attivo nella Scheda Contenuto"
                    } else {
                        "Disattivato (usa sempre la palette scelta)"
                    },
                    onClick = { onUpdate { it.copy(dynamicCoverColors = !prefs.dynamicCoverColors) } },
                    trailingContent = {
                        Switch(
                            checked = prefs.dynamicCoverColors,
                            onCheckedChange = { v -> onUpdate { it.copy(dynamicCoverColors = v) } },
                        )
                    },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.AutoAwesome,
                    title = "Stile animazioni",
                    subtitle = prefs.animationStyle.label,
                    onClick = { activeModal = ActiveSettingsModal.ANIMATION_STYLE },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.GridView,
                    title = "Layout libreria Home",
                    subtitle = homeLayoutSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.HOME_LAYOUT },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.TextFields,
                    title = "Dimensione del testo e font",
                    subtitle = textSizeSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.TEXT_SIZE },
                )
            }

            // ───────────────────── SEZIONE B: LETTURA & QUALITY OF LIFE ─────────────────────
            SettingsGroupColumn(header = "LETTURA & QUALITY OF LIFE") {
                GrimorioSettingCard(
                    icon = GrimorioIcons.SwapHoriz,
                    title = "Direzione tavole predefinita",
                    subtitle = directionSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.READING_DIRECTION },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.FitScreen,
                    title = "Adattamento pagina predefinito",
                    subtitle = scaleSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.PAGE_SCALE },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Fullscreen,
                    title = "Avvio automatico a schermo intero",
                    subtitle = "Entra subito in modalità immersiva all'apertura di un volume",
                    onClick = { onUpdate { it.copy(autoFullScreenReader = !prefs.autoFullScreenReader) } },
                    trailingContent = {
                        Switch(
                            checked = prefs.autoFullScreenReader,
                            onCheckedChange = { v -> onUpdate { it.copy(autoFullScreenReader = v) } },
                        )
                    },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Brightness,
                    title = "Luminosità dedicata nel lettore",
                    subtitle = brightnessSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.READER_BRIGHTNESS },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Visibility,
                    title = "Filtro comfort visivo",
                    subtitle = visualComfortSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.VISUAL_COMFORT },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.AutoStories,
                    title = "Mantieni schermo acceso",
                    subtitle = "Evita lo spegnimento del display durante la lettura",
                    onClick = { onUpdate { it.copy(keepScreenOn = !prefs.keepScreenOn) } },
                    trailingContent = {
                        Switch(
                            checked = prefs.keepScreenOn,
                            onCheckedChange = { v -> onUpdate { it.copy(keepScreenOn = v) } },
                        )
                    },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Sort,
                    title = "Navigazione con tasti volume",
                    subtitle = volumeKeysSubtitle,
                    onClick = { activeModal = ActiveSettingsModal.VOLUME_KEYS },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Vibration,
                    title = "Feedback aptico",
                    subtitle = "Vibrazione leggera al cambio pagina e allo schermo intero",
                    onClick = { onUpdate { it.copy(readerHapticFeedback = !prefs.readerHapticFeedback) } },
                    trailingContent = {
                        Switch(
                            checked = prefs.readerHapticFeedback,
                            onCheckedChange = { v -> onUpdate { it.copy(readerHapticFeedback = v) } },
                        )
                    },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Lock,
                    title = "Conferma uscita dal lettore",
                    subtitle = "Chiede conferma prima di chiudere il volume col gesto Indietro",
                    onClick = { onUpdate { it.copy(confirmExitReader = !prefs.confirmExitReader) } },
                    trailingContent = {
                        Switch(
                            checked = prefs.confirmExitReader,
                            onCheckedChange = { v -> onUpdate { it.copy(confirmExitReader = v) } },
                        )
                    },
                )
            }

            // ───────────────────── SEZIONE C: LIBRERIA & UTILIZZO ─────────────────────
            SettingsGroupColumn(header = "LIBRERIA & UTILIZZO") {
                GrimorioSettingCard(
                    icon = GrimorioIcons.FolderOpen,
                    title = "Cartella libreria (SAF)",
                    subtitle = readableRootFolderPath,
                    onClick = onChangeRootFolderClick,
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.PlayArrow,
                    title = "Comportamento al clic in Home",
                    subtitle = prefs.homeClickBehavior.label,
                    onClick = { activeModal = ActiveSettingsModal.HOME_CLICK_BEHAVIOR },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.Refresh,
                    title = "Scansione automatica all'avvio",
                    subtitle = "Sincronizza automaticamente nuovi file appena apri Grimorio",
                    onClick = { onUpdate { it.copy(autoScanOnStartup = !prefs.autoScanOnStartup) } },
                    trailingContent = {
                        Switch(
                            checked = prefs.autoScanOnStartup,
                            onCheckedChange = { v -> onUpdate { it.copy(autoScanOnStartup = v) } },
                        )
                    },
                )
                GrimorioSettingCard(
                    icon = GrimorioIcons.DeleteOutline,
                    title = "Gestione cache e backup",
                    subtitle = "Cache copertine: $formattedCacheSize · Backup locale .zip",
                    onClick = { activeModal = ActiveSettingsModal.CACHE_AND_BACKUP },
                )
            }

            // ───────────────────── SEZIONE D: INFORMAZIONI ─────────────────────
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
                val items = listOf(
                    Triple(ThemeMode.SYSTEM, "Sistema", "Segue automaticamente il tema di Android"),
                    Triple(ThemeMode.LIGHT, "Chiaro", "Sfondo lavanda chiarissimo (#FAF8FF)"),
                    Triple(ThemeMode.DARK, "Scuro", "Tema scuro riposante per la sera"),
                )

                items.forEach { (mode, label, desc) ->
                    SettingsOptionRow(
                        title = label,
                        subtitle = desc,
                        selected = prefs.themeMode == mode,
                        onClick = { onUpdate { it.copy(themeMode = mode) } },
                    )
                }

                HorizontalDivider()
                SwitchRow(
                    title = "Nero Puro AMOLED",
                    subtitle = "Usa #000000 quando il tema scuro è attivo per risparmiare batteria su OLED",
                    checked = prefs.amoledBlack,
                    onCheckedChange = { v -> onUpdate { it.copy(amoledBlack = v) } },
                )
            }
        }

        ActiveSettingsModal.PALETTE -> {
            SettingsSheetContainer(
                title = "Colore principale e palette",
                onDismiss = { activeModal = null },
            ) {
                ThemePreviewCard(prefs)
                PaletteCarousel(prefs, onUpdate)
            }
        }

        ActiveSettingsModal.ANIMATION_STYLE -> {
            SettingsSheetContainer(
                title = "Stile animazioni",
                onDismiss = { activeModal = null },
            ) {
                AnimationStyle.entries.forEach { style ->
                    SettingsOptionRow(
                        title = style.label,
                        subtitle = style.subtitle,
                        selected = prefs.animationStyle == style,
                        onClick = {
                            onUpdate {
                                it.copy(
                                    animationStyle = style,
                                    reduceMotion = style == AnimationStyle.REDUCED,
                                )
                            }
                        },
                    )
                }
                HorizontalDivider()
                SwitchRow(
                    title = "Effetto profondità sfoglio pagina",
                    subtitle = "Leggera curva di parallasse e dissolvenza morbida nel lettore",
                    checked = prefs.readerPageTurnDepth && !prefs.isMotionReduced,
                    enabled = !prefs.isMotionReduced,
                    onCheckedChange = { v -> onUpdate { it.copy(readerPageTurnDepth = v) } },
                )
            }
        }

        ActiveSettingsModal.HOME_LAYOUT -> {
            SettingsSheetContainer(
                title = "Layout libreria Home",
                onDismiss = { activeModal = null },
            ) {
                Text(
                    text = "Densità card",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HomeCardDensity.entries.forEach { density ->
                        SettingsPillChip(
                            label = density.label,
                            selected = prefs.homeCardDensity == density,
                            onClick = { onUpdate { it.copy(homeCardDensity = density) } },
                        )
                    }
                }
                HorizontalDivider()
                SwitchRow(
                    title = "Mostra badge formato",
                    subtitle = "Visualizza l'etichetta CBZ, CBR, PDF o EPUB sulle copertine in Home",
                    checked = prefs.showHomeFormatBadges,
                    onCheckedChange = { v -> onUpdate { it.copy(showHomeFormatBadges = v) } },
                )
                SwitchRow(
                    title = "Mostra barre di avanzamento",
                    subtitle = "Visualizza la linea di progresso sotto le copertine iniziate",
                    checked = prefs.showHomeProgressBars,
                    onCheckedChange = { v -> onUpdate { it.copy(showHomeProgressBars = v) } },
                )
            }
        }

        ActiveSettingsModal.TEXT_SIZE -> {
            SettingsSheetContainer(
                title = "Dimensione del testo e font",
                onDismiss = { activeModal = null },
            ) {
                Text(
                    text = "Dimensione testo interfaccia",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UiTextScale.entries.forEach { scale ->
                        SettingsPillChip(
                            label = scale.label,
                            selected = prefs.uiTextScale == scale,
                            onClick = { onUpdate { it.copy(uiTextScale = scale) } },
                        )
                    }
                }
                HorizontalDivider()
                SwitchRow(
                    title = "Font Alta Leggibilità (Atkinson Hyperlegible)",
                    subtitle = "Carattere progettato dal Braille Institute con spaziatura maggiorata",
                    checked = prefs.accessibleFont,
                    onCheckedChange = { v -> onUpdate { it.copy(accessibleFont = v) } },
                )
                SwitchRow(
                    title = "Contrasto elevato",
                    subtitle = "Testi più netti e bordi definiti su tutte le card",
                    checked = prefs.highContrast,
                    onCheckedChange = { v -> onUpdate { it.copy(highContrast = v) } },
                )
            }
        }

        ActiveSettingsModal.READING_DIRECTION -> {
            SettingsSheetContainer(
                title = "Direzione tavole predefinita",
                onDismiss = { activeModal = null },
            ) {
                val dirs = listOf(
                    Triple(ReadingDirection.RTL, "Destra → Sinistra (Manga)", "Sfoglio tradizionale giapponese"),
                    Triple(ReadingDirection.LTR, "Sinistra → Destra (Comics/Libri)", "Ideale per fumetti occidentali, PDF ed EPUB"),
                    Triple(ReadingDirection.VERTICAL_WEBTOON, "Verticale (Webtoon)", "Scorrimento verticale continuo"),
                )
                dirs.forEach { (dir, label, desc) ->
                    SettingsOptionRow(
                        title = label,
                        subtitle = desc,
                        selected = globalReadingDirection == dir,
                        onClick = { onUpdateGlobalReaderDefaults(dir, globalScaleType) },
                    )
                }

                HorizontalDivider()
                GrimorioOverlineLabel(text = "STRUMENTI LETTURA AVANZATI")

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

                Text("Aree di tocco (Tap Zones)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TapZonePreset.entries.forEach { preset ->
                        SettingsPillChip(
                            label = preset.label,
                            selected = prefs.tapZonePreset == preset,
                            onClick = { onUpdate { it.copy(tapZonePreset = preset) } },
                        )
                    }
                }
            }
        }

        ActiveSettingsModal.PAGE_SCALE -> {
            SettingsSheetContainer(
                title = "Adattamento pagina predefinito",
                onDismiss = { activeModal = null },
            ) {
                val scales = listOf(
                    Triple(ReaderScaleType.FIT_PAGE, "Adatta allo schermo", "Mostra l'intera pagina senza tagli"),
                    Triple(ReaderScaleType.FIT_WIDTH, "Adatta larghezza", "Riempie tutta la larghezza disponibile"),
                    Triple(ReaderScaleType.FIT_HEIGHT, "Adatta altezza", "Riempie l'altezza dello schermo"),
                )
                scales.forEach { (st, label, desc) ->
                    SettingsOptionRow(
                        title = label,
                        subtitle = desc,
                        selected = globalScaleType == st,
                        onClick = { onUpdateGlobalReaderDefaults(globalReadingDirection, st) },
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

        ActiveSettingsModal.READER_BRIGHTNESS -> {
            SettingsSheetContainer(
                title = "Luminosità dedicata nel lettore",
                onDismiss = { activeModal = null },
            ) {
                SwitchRow(
                    title = "Usa luminosità personalizzata in lettura",
                    subtitle = "Applica questo livello solo nel lettore e ripristina quello di sistema all'uscita",
                    checked = prefs.customReaderBrightnessEnabled,
                    onCheckedChange = { v -> onUpdate { it.copy(customReaderBrightnessEnabled = v) } },
                )
                AnimatedVisibility(visible = prefs.customReaderBrightnessEnabled) {
                    val percent = (prefs.customReaderBrightness * 100).roundToInt()
                    val brightnessSlider = remember {
                        SliderState(
                            value = prefs.customReaderBrightness.coerceIn(0.05f, 1f),
                            trackRange = 0.05f..1f,
                        )
                    }
                    LaunchedEffect(prefs.customReaderBrightness) {
                        val clamped = prefs.customReaderBrightness.coerceIn(0.05f, 1f)
                        if (abs(brightnessSlider.value - clamped) > 0.01f) {
                            brightnessSlider.value = clamped
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.Brightness,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Slider(
                            state = brightnessSlider,
                            onValueChange = { level ->
                                brightnessSlider.value = level
                                onUpdate { it.copy(customReaderBrightness = level) }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .semantics {
                                    contentDescription = "Luminosità del lettore"
                                    stateDescription = "$percent per cento"
                                },
                        )
                        Text("$percent%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        ActiveSettingsModal.VISUAL_COMFORT -> {
            SettingsSheetContainer(
                title = "Filtro comfort visivo",
                onDismiss = { activeModal = null },
            ) {
                Text(
                    text = "Modalità filtro rapido",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                val noneActive = prefs.paperTint == PaperTint.OFF && !prefs.nightDimmerEnabled
                val warmPaperActive = prefs.paperTint != PaperTint.OFF
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsPillChip(
                        label = "Nessuno",
                        selected = noneActive,
                        onClick = {
                            onUpdate { it.copy(paperTint = PaperTint.OFF, nightDimmerEnabled = false) }
                        },
                    )
                    SettingsPillChip(
                        label = "Tinta Carta Calda",
                        selected = warmPaperActive,
                        onClick = {
                            onUpdate {
                                it.copy(
                                    paperTint = if (it.paperTint == PaperTint.OFF) PaperTint.AVORIO else it.paperTint,
                                )
                            }
                        },
                    )
                    SettingsPillChip(
                        label = "Dimmer Notturno",
                        selected = prefs.nightDimmerEnabled,
                        onClick = {
                            onUpdate { it.copy(nightDimmerEnabled = !it.nightDimmerEnabled) }
                        },
                    )
                }

                Text(
                    text = "Tonalità carta",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaperTint.entries.forEach { preset ->
                        SettingsPillChip(
                            label = preset.label,
                            selected = prefs.paperTint == preset,
                            onClick = { onUpdate { it.copy(paperTint = preset) } },
                        )
                    }
                }

                HorizontalDivider()
                SwitchRow(
                    title = "Dimmer notturno per leggere al buio",
                    subtitle = "Oscura il lettore sotto la luminosità minima hardware dello schermo",
                    checked = prefs.nightDimmerEnabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(nightDimmerEnabled = checked) } },
                )
                AnimatedVisibility(visible = prefs.nightDimmerEnabled) {
                    val percent = (prefs.nightDimmerLevel * 100).roundToInt()
                    val dimmerSliderState = remember {
                        SliderState(value = prefs.nightDimmerLevel.coerceIn(0.1f, 1f), trackRange = 0.1f..1f)
                    }
                    LaunchedEffect(prefs.nightDimmerLevel) {
                        val clamped = prefs.nightDimmerLevel.coerceIn(0.1f, 1f)
                        if (abs(dimmerSliderState.value - clamped) > 0.01f) {
                            dimmerSliderState.value = clamped
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Slider(
                            state = dimmerSliderState,
                            onValueChange = { level ->
                                dimmerSliderState.value = level
                                onUpdate { it.copy(nightDimmerLevel = level) }
                            },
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

        ActiveSettingsModal.VOLUME_KEYS -> {
            SettingsSheetContainer(
                title = "Navigazione con tasti volume",
                onDismiss = { activeModal = null },
            ) {
                SwitchRow(
                    title = "Usa tasti volume per girare pagina",
                    subtitle = "Volume Giù = pagina successiva, Volume Su = pagina precedente",
                    checked = prefs.volumeKeysNavigation,
                    onCheckedChange = { checked -> onUpdate { it.copy(volumeKeysNavigation = checked) } },
                )
                SwitchRow(
                    title = "Inverti tasti volume",
                    subtitle = "Scambia Volume Su e Volume Giù",
                    checked = prefs.invertVolumeKeys,
                    enabled = prefs.volumeKeysNavigation,
                    onCheckedChange = { checked -> onUpdate { it.copy(invertVolumeKeys = checked) } },
                )
            }
        }

        ActiveSettingsModal.HOME_CLICK_BEHAVIOR -> {
            SettingsSheetContainer(
                title = "Comportamento al clic in Home",
                onDismiss = { activeModal = null },
            ) {
                HomeClickBehavior.entries.forEach { behavior ->
                    SettingsOptionRow(
                        title = behavior.label,
                        subtitle = behavior.subtitle,
                        selected = prefs.homeClickBehavior == behavior,
                        onClick = {
                            onUpdate { it.copy(homeClickBehavior = behavior) }
                            activeModal = null
                        },
                    )
                }
            }
        }

        ActiveSettingsModal.CACHE_AND_BACKUP -> {
            SettingsSheetContainer(
                title = "Gestione cache e backup",
                onDismiss = { activeModal = null },
            ) {
                Surface(
                    shape = GrimorioShapes.ListCard,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Cache miniature copertine",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = formattedCacheSize,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = "Elimina le miniature WebP generate automaticamente. Le copertine personalizzate e i file originali nella tua cartella non vengono mai toccati.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onClearCoverCacheClick,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Svuota cache copertine", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                HorizontalDivider()
                Text(
                    text = "Backup locale progressi e metadati (.zip)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onExportBackupClick,
                        enabled = !updaterState.isBackupBusy,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Esporta .zip", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(
                        onClick = onImportBackupClick,
                        enabled = !updaterState.isBackupBusy,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Ripristina .zip", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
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

private fun formatCacheBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ITALY, "%.0f KB", kb.coerceAtLeast(1.0))
    val mb = kb / 1024.0
    return String.format(Locale.ITALY, "%.1f MB", mb)
}

// ───────────────────────────── Componenti Sezione & Sheet ─────────────────────────────

@Composable
private fun SettingsPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = when {
            highContrast -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            !selected -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            else -> null
        },
        modifier = Modifier.defaultMinSize(minHeight = 40.dp),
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
            )
        }
    }
}

@Composable
private fun SettingsOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = GrimorioShapes.ListCard,
        color = if (selected) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioButton(selected = selected, onClick = null)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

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
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
                "Scegli \"Grimorio Viola\" per la palette lavanda/viola originale oppure \"Dinamico (Monet)\" per i colori del dispositivo."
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
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        }
    }
}
