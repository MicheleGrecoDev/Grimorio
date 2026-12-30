package com.grimorio.app.di

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import com.grimorio.core.database.GrimorioDatabase
import com.grimorio.core.database.migration.GrimorioMigrations
import com.grimorio.core.metadata.ComicInfoXmlParser
import com.grimorio.core.metadata.EpubOpfParser
import com.grimorio.core.metadata.MetadataExtractor
import com.grimorio.core.metadata.MobiAzw3Parser
import com.grimorio.core.metadata.PdfMetadataExtractor
import com.grimorio.core.metadata.SmartFilenameParser
import com.grimorio.core.model.BookFormat
import com.grimorio.core.preferences.UserPreferencesRepository
import com.grimorio.core.storage.backup.LocalBackupManager
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.core.storage.hash.PartialFileHasher
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import com.grimorio.core.storage.saf.SafFastScanner
import com.grimorio.core.storage.sync.DifferentialLibraryScanner
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import com.grimorio.core.updater.GitHubUpdaterRepository
import com.grimorio.engine.api.DefaultReaderEngineFactory
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.ReaderEngineFactory
import com.grimorio.engine.api.ReaderEngineProvider
import com.grimorio.engine.comic.ComicReaderEngine
import com.grimorio.engine.ebook.EpubReaderEngine
import com.grimorio.engine.ebook.MobiAzw3ReaderEngine
import com.grimorio.engine.pdf.PdfReaderEngine
import com.grimorio.feature.reader.VolumeKeyNavigationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Zero-overhead, reflection-free Dependency Injection container.
 * Every heavy singleton (Room, DataStore, SAF scanner, Engines) is initialized lazily on demand.
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: GrimorioDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            GrimorioDatabase::class.java,
            GrimorioDatabase.DATABASE_NAME,
        )
            .addMigrations(*GrimorioMigrations.ALL)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
    }

    val libraryDao get() = database.libraryDao()
    val readingProgressDao get() = database.readingProgressDao()
    val readerSettingsOverrideDao get() = database.readerSettingsOverrideDao()
    val bookmarkDao get() = database.bookmarkDao()
    val readingHistoryDao get() = database.readingHistoryDao()
    val seriesNoteDao get() = database.seriesNoteDao()
    val pinnedReferenceDao get() = database.pinnedReferenceDao()
    val textHighlightDao get() = database.textHighlightDao()
    val backupDao get() = database.backupDao()

    private val preferencesDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            scope = applicationScope,
            produceFile = { appContext.preferencesDataStoreFile("grimorio_library_prefs") },
        )
    }

    val preferencesRepository: LibraryPreferencesRepository by lazy {
        LibraryPreferencesRepository(
            context = appContext,
            legacyDataStore = preferencesDataStore,
            userPreferencesRepository = userPreferencesRepository,
        )
    }

    val userPreferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(
            dataStore = PreferenceDataStoreFactory.create(
                scope = applicationScope,
                produceFile = { appContext.preferencesDataStoreFile("grimorio_user_prefs") },
            ),
            scope = applicationScope,
        )
    }

    val smartFilenameParser by lazy { SmartFilenameParser() }
    val comicInfoXmlParser by lazy { ComicInfoXmlParser() }
    val pdfMetadataExtractor by lazy { PdfMetadataExtractor() }
    val epubOpfParser by lazy { EpubOpfParser() }
    val mobiAzw3Parser by lazy { MobiAzw3Parser() }
    val metadataExtractor by lazy {
        MetadataExtractor(
            smartFilenameParser = smartFilenameParser,
            comicInfoXmlParser = comicInfoXmlParser,
            pdfMetadataExtractor = pdfMetadataExtractor,
            epubOpfParser = epubOpfParser,
            mobiAzw3Parser = mobiAzw3Parser,
        )
    }

    val safFastScanner by lazy { SafFastScanner(appContext) }
    val partialFileHasher by lazy { PartialFileHasher() }
    val coverCacheManager by lazy { CoverCacheManager(appContext, epubOpfParser, mobiAzw3Parser) }

    val differentialLibraryScanner: DifferentialLibraryScanner by lazy {
        DifferentialLibraryScanner(
            context = appContext,
            safFastScanner = safFastScanner,
            partialFileHasher = partialFileHasher,
            metadataExtractor = metadataExtractor,
            smartFilenameParser = smartFilenameParser,
            coverCacheManager = coverCacheManager,
            libraryDao = libraryDao,
            readingProgressDao = readingProgressDao,
            preferencesRepository = preferencesRepository,
        )
    }

    val syncScheduler: LibrarySyncScheduler by lazy {
        LibrarySyncScheduler(
            applicationScope = applicationScope,
            preferencesRepository = preferencesRepository,
            libraryDao = libraryDao,
            scannerProvider = { differentialLibraryScanner },
        )
    }

    val localBackupManager by lazy {
        LocalBackupManager(
            context = appContext,
            database = database,
            backupDao = backupDao,
            libraryDao = libraryDao,
            userPreferencesRepository = userPreferencesRepository,
        )
    }

    val readerEngineFactory: ReaderEngineFactory by lazy {
        val comicProvider = object : ReaderEngineProvider {
            override val supportedFormats = setOf(BookFormat.CBZ, BookFormat.ZIP, BookFormat.CBR, BookFormat.CB7)
            override fun create(): ReaderEngine = ComicReaderEngine(appContext)
        }
        val pdfProvider = object : ReaderEngineProvider {
            override val supportedFormats = setOf(BookFormat.PDF)
            override fun create(): ReaderEngine = PdfReaderEngine(appContext)
        }
        val epubProvider = object : ReaderEngineProvider {
            override val supportedFormats = setOf(BookFormat.EPUB)
            override fun create(): ReaderEngine = EpubReaderEngine(appContext, epubOpfParser)
        }
        val mobiProvider = object : ReaderEngineProvider {
            override val supportedFormats = setOf(BookFormat.MOBI, BookFormat.AZW3)
            override fun create(): ReaderEngine = MobiAzw3ReaderEngine(appContext, mobiAzw3Parser)
        }
        DefaultReaderEngineFactory(setOf(comicProvider, pdfProvider, epubProvider, mobiProvider))
    }

    val volumeKeyController by lazy { VolumeKeyNavigationController() }

    /** On-demand GitHub Releases updater (never invoked automatically). */
    val gitHubUpdaterRepository by lazy { GitHubUpdaterRepository(appContext) }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer non fornito")
}
