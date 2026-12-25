<p align="center">
  <img src="docs/images/banner.jpeg" alt="Grimorio — Libri, fumetti e manga in un unico spazio" width="100%" />
</p>

<h1 align="center">Grimorio</h1>

<p align="center">
  <strong>Reader digitale universale open-source per Android (Manga, Comics occidentali, Ebook EPUB e PDF)</strong><br/>
  100% Local-First • Privacy-First • Non-Distruttivo • Material 3 Expressive
</p>

<p align="center">
  <a href="https://github.com/MicheleGrecoDev/Grimorio/releases/latest">
    <img src="https://img.shields.io/github/v/release/MicheleGrecoDev/Grimorio?label=Scarica%20APK&style=for-the-badge&color=6750A4&logo=android" alt="Scarica ultimo APK" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/Licenza-GPLv3-blue?style=for-the-badge" alt="Licenza GPLv3" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=for-the-badge&logo=android" alt="Android API 26+" />
</p>

---

## 📲 Scarica e Installa su Smartphone Android

Puoi scaricare direttamente l'ultimo pacchetto **APK firmato (`grimorio-v1.0.0-universal.apk`)** dal tuo smartphone Android visitando la pagina ufficiale delle Release:

👉 **[Scarica l'ultimo APK di Grimorio da GitHub Releases](https://github.com/MicheleGrecoDev/Grimorio/releases/latest)**

1. Dal tuo smartphone apri il link qui sopra e tocca il file **`grimorio-v1.0.0-universal.apk`** sotto la voce *Assets*.
2. Apri il file scaricato e conferma l'installazione.
3. Per gli aggiornamenti futuri ti basterà aprire **Grimorio → Impostazioni → Info e aggiornamenti → Controlla aggiornamenti** direttamente dall'app!

<p align="center">
  <img src="docs/images/recap.jpeg" alt="Grimorio — Leggi in ogni formato con Material 3 Expressive" width="100%" />
</p>

---

## Indice
1. [Filosofia e Vincoli Architetturali](#1-filosofia-e-vincoli-architetturali)
2. [Requisiti di Sistema e di Sviluppo](#2-requisiti-di-sistema-e-di-sviluppo)
3. [Come Avviare e Compilare il Progetto](#3-come-avviare-e-compilare-il-progetto)
4. [Come Funziona Grimorio](#4-come-funziona-grimorio)
5. [Architettura del Codice e Database Room](#5-architettura-del-codice-e-database-room)
6. [Pubblicazione Automatica Nuove Release (CI/CD)](#6-pubblicazione-automatica-nuove-release-cicd)
7. [Changelog Versione per Versione](#7-changelog-versione-per-versione)
8. [Licenza](#8-licenza)

---

## 1. Filosofia e Vincoli Architetturali

**Grimorio** nasce per offrire un'esperienza di lettura locale di livello flagship su Android rispettando tre principi non negoziabili:

- **100% Local-First & Privacy-First:** Nessun account, nessun cloud, nessun SDK di analisi o telemetria, zero chiamate di rete all'avvio o in background. Il permesso `android.permission.INTERNET` viene utilizzato **esclusivamente** su azione manuale esplicita dell'utente in due soli casi:
  1. Pulsante *"Controlla aggiornamenti"* (interrogazione delle release ufficiali su `MicheleGrecoDev/Grimorio`).
  2. Schermata *"Grimorio Wi-Fi Drop"* (server HTTP LAN locale attivo unicamente finché la schermata resta visibile in primo piano e spento istantaneamente in `ON_STOP`).
- **Invariante Non-Distruttiva:** I file originali nella cartella selezionata dall'utente tramite Android Storage Access Framework (**SAF**) non vengono **mai** spostati, rinominati, riconvertiti o modificati. Qualsiasi personalizzazione di titolo, autore, serie, numero volume, categoria o copertina viene salvata come override nel database locale (`isUserEdited = true`) e protetta durante tutte le scansioni future.
- **SAF Random-Access ad Alte Prestazioni:**
  - **Zero `DocumentFile.listFiles()`:** La scansione ricorsiva interroga direttamente `ContentResolver` tramite `DocumentsContract.buildChildDocumentsUriUsingTree(...)` leggendo tutte le colonne metadati in bulk.
  - **Zero copie intere in cache:** Gli archivi `CBZ`/`ZIP`, `EPUB` e i documenti `PDF` vengono aperti in sola lettura tramite `ParcelFileDescriptor` (`"r"`) + `FileChannel` (`SeekableByteChannel`) per l'accesso diretto random-access alle singole pagine, con decodifica subsampled e tiling regionale (`BitmapRegionDecoder` / `PdfRenderer` + `Matrix`) anti-`OutOfMemoryError`.

---

## 2. Requisiti di Sistema e di Sviluppo

### Dispositivo Android (Runtime)
- **Sistema Operativo:** Android 8.0 Oreo (**Min SDK 26**) o superiore (Target SDK 35, Compile SDK 37).
- **Formati supportati:** `.cbz`, `.zip` (con ordinamento naturale delle pagine e `ComicInfo.xml`), `.pdf` (nativo vettoriale), `.epub` (EPUB 2 & EPUB 3 `.opf` + capitoli XHTML e illustrazioni).

### Ambiente di Sviluppo (Build)
- **IDE consigliato:** Android Studio **2025.3 / 2026.x+** (con JetBrains Runtime **JBR 25** incluso).
- **JDK:**
  - Il daemon Gradle (`Gradle 9.6.0` + `AGP 9.5.3`) utilizza **JDK 25** (scaricabile automaticamente tramite toolchain o fornito dal JBR di Android Studio).
  - Il bytecode Android compilato mantiene compatibilità **JVM Target 17**.
- **Android SDK:** Piattaforma **API 37** (Compile SDK) + Build-Tools aggiornati installati tramite SDK Manager.

---

## 3. Come Avviare e Compilare il Progetto

### A. Clona la Repository e Apri in Android Studio
```bash
git clone https://github.com/MicheleGrecoDev/Grimorio.git
cd Grimorio
```
1. Apri **Android Studio** e seleziona **Open** scegliendo la cartella `Grimorio`.
2. Attendi il completamento del **Gradle Sync** (Android Studio genererà automaticamente `local.properties` con il percorso del tuo SDK).
3. Seleziona un dispositivo fisico o un emulatore (API 26+) e premi **Run (`▶`)**.

### B. Da Riga di Comando (Terminale)

```bash
# 1. Eseguire tutta la suite di Unit Test (JUnit 4)
./gradlew testDebugUnitTest

# 2. Compilare l'APK di Debug (generato in app/build/outputs/apk/debug/)
./gradlew assembleDebug

# 3. Installare direttamente su un dispositivo/emulatore collegato via ADB
./gradlew installDebug

# 4. Compilare l'APK di Release ottimizzato con R8 / Resource Shrinking
./gradlew assembleRelease
```

---

## 4. Come Funziona Grimorio

### 1. Onboarding, Scansione Differenziale & Riconoscimento File Spostati
- Al primo avvio scegli la cartella principale dei tuoi libri tramite il selettore di sistema (`ACTION_OPEN_DOCUMENT_TREE`), oppure **ripristina subito un backup `.zip` locale** prima ancora di selezionare la cartella.
- `LibrarySyncWorker` (WorkManager) avvia la scansione in background senza bloccare la UI:
  - Confronta `(uri, fileSize, lastModified)` per saltare in `O(1)` i file invariati senza riaprire gli archivi.
  - Calcola un **`partialHash` ultraveloce** (primi 64 KB + ultimi 64 KB + dimensione totale) per riconoscere automaticamente i volumi spostati o rinominati in altre sottocartelle, preservando progressi, segnalibri, note e metadati modificati.
  - Estrae metadati offline da `ComicInfo.xml` (CBZ/ZIP), pacchetti `.opf` (EPUB 2/3), dizionari PDF e `SmartFilenameParser` (Regex per tag scanlation/volumi), rilevando anche copertine esterne `cover.jpg` / `cover.png` / `folder.jpg` / `folder.png` nelle sottocartelle.

### 2. Home / Libreria, Smart Shelves & Scaffale Protetto
- **Carosello "Continua a leggere"** con barra di avanzamento e ripresa immediata.
- **Vista Tutti i File vs Vista Cartelle/Serie** con conteggio volumi completati e anteprima copertine.
- **Floating Toolbar Material 3 Expressive** in basso per filtrare (*Tutti*, *Manga*, *Comics*, *Libri*), cercare istantaneamente e ordinare con **Natural Sort** (`Vol. 2` prima di `Vol. 10`).
- **Scaffali Dinamici (Smart Shelves):** *Letture brevi* ($\le 60$ pagine), *Dimenticati* (fermi da oltre 30 giorni), *Appena aggiunti*.
- **"Sorprendimi":** Icona dado nella barra superiore (o **scuotimento fisico del telefono** tramite accelerometro se attivato) per estrarre un volume `UNREAD` casuale filtrabile per categoria.
- **Scaffale Protetto:** Tieni premuto a lungo sul titolo **"Grimorio"** in Home (oppure aprilo dal menu o da *Impostazioni*) per accedere tramite **`BiometricPrompt`** (impronta, volto o PIN di sistema) alle sottocartelle nascoste. I volumi protetti spariscono da Home, Ricerca, Cronologia, Smart Shelves e Scrapbook, e l'area si riblocca automaticamente in `ON_STOP`.

### 3. Scheda Dettaglio Volume & Cronologia a 2 Livelli
- **Transizioni Shared Element** fluide sulla copertina e **Colore Dinamico estratto dalla copertina** (`Palette` → schema tonale M3).
- Mostra il **percorso leggibile in memoria SAF**, l'avanzamento esatto, lo **stato interattivo** (`Da iniziare`, `In corso`, `Terminato`) e la **stima del tempo rimanente** calcolata sulla tua velocità media di lettura reale registrata in locale.
- Editor **Modifica Metadati & Copertina** non-distruttivo, accesso rapido al **Glossario della Serie** e ai ritagli **Scrapbook** del volume.
- **Cronologia Letture** raggruppata per data (*Oggi*, *Ieri*, *Questa settimana*, *Mese scorso*, *Più vecchi*) con **cancellazione a 2 livelli** (rimuovi solo le sessioni dalla cronologia oppure azzera anche la pagina corrente del volume, oltre a *"Cancella tutta la cronologia"*).

### 4. Reader Universale Immersivo (Next-Gen)
- **Modalità di lettura:** **RTL** (Manga), **LTR** (Comics, PDF, EPUB) e **Verticale Continuo** (Webtoon), salvabili per singolo volume o per intera cartella/serie.
- **Zoom & Subsampling Anti-OOM:** Pinch-to-zoom fino a `5x` e doppio tocco elastico con caricamento dinamico ad alta definizione della sola porzione visibile (`renderPageRegion`).
- **Aree di tocco (Tap Zones) personalizzabili:** *Standard (L/R)*, *A forma di L (una mano)*, *Bordi ampi (35%)* o *Solo swipe*.
- **Auto-Crop Margini & Double-Page Spreads:** Rifilo automatico offline dei bordi bianchi/neri delle scansioni (`MarginAutoCropper`) e adattamento panoramico automatico delle tavole doppie.
- **Dark Mode Intelligente Manga B/N:** Analisi rapida `64x64px` in spazio colore HSV; inverte i toni su nero scuro/AMOLED **solo** sulle tavole monocromatiche, lasciando intatte copertine e pagine a colori.
- **Tinta Carta (Color Grading GPU):** Filtro `Multiply` (*Avorio*, *Pergamena*, *Grigio Caldo*) con cursore di intensità.
- **Smart Panel View (100% Offline):** Algoritmo ricorsivo XY-cut (`PanelDetector`) che individua automaticamente i margini/gutter delle vignette e permette di navigare vignetta per vignetta nell'ordine di lettura LTR o RTL.
- **Quick Peek (Pin della Mappa):** Fissa mappe o schede personaggi e richiamale istantaneamente in sovrimpressione con uno **swipe orizzontale dal bordo destro** o tenendo premuto il chip laterale.
- **Azioni rapide in-reader:** Segnalibri, *"Imposta questa pagina come copertina"*, **Glossario Personale della Serie** e **Cattura Scrapbook** (ritaglio vignetta interattivo con riquadro trascinabile e preset vignette rilevate, pagina intera o citazione testuale).

### 5. Collezionismo, Statistiche Heatmap & Utility Local-First
- **Ordini di Lettura (Reading Orders):** Playlist trasversali tra cartelle diverse (es. crossover Comics) riordinabili con **Drag & Drop** + pulsante automatico *"Prossimo nell'ordine"* a fine volume nel Reader.
- **Galleria Scrapbook:** Raccolta raggruppata per opera di vignette, tavole e citazioni con note personali, salto diretto alla pagina ed **esportazione PNG** tramite `FileProvider`.
- **Statistiche Locali:** **Calendario Heatmap** a 20 settimane in stile GitHub, **velocità media (pagine/ora)**, pagine totali, tempo di lettura e serie di giorni consecutivi (*streak*).
- **Motore Temi & Accessibilità:** Anteprima live in tempo reale, *Sistema / Chiaro / Scuro* + **Nero Puro AMOLED (`#000000`)**, **Monet** + 6 palette OKLCH (*Grimorio Indaco*, *Pergamena & Seppia*, *Foresta*, *Cremisi*, *Lavanda*, *Monocromo*), font ad alta leggibilità **Atkinson Hyperlegible**, **Contrasto Elevato** (`1.dp`), **Riduci Animazioni**, **Filtro Lettura Notturna** (dimmer software sotto la luminosità minima hardware), **Scala di Grigi**, **Tasti Volume** (+ inversione) e supporto completo **TalkBack**.
- **Grimorio Wi-Fi Drop:** Server HTTP LAN locale con **QR Code generato 100% offline** e interfaccia web Drag & Drop embedded in `assets/wifidrop/index.html`. Scrive i nuovi file direttamente in SAF (con deduplicazione automatica del nome per non sovrascrivere mai nulla) e avvia subito la scansione differenziale.
- **Backup `.zip` & GitHub Updater:** Esportazione/ripristino completo `.zip` (funzionante anche in Onboarding pre-scansione grazie al ricollegamento via `partialHash`) e controllo manuale degli aggiornamenti su GitHub Releases (`MicheleGrecoDev/Grimorio`) con selezione automatica dell'APK per ABI (`arm64-v8a` / `universal`).

---

## 5. Architettura del Codice e Database Room

La codebase adotta **Clean Architecture + MVVM reattivo (`StateFlow` / Coroutines)** organizzata in layer rigorosi all'interno di `app/src/main/kotlin/com/grimorio/`:

| Layer / Package | Responsabilità Principale |
| :--- | :--- |
| `app.di`, `app.navigation`, `app.ui.theme` | `AppContainer` DI zero-reflection, `GrimorioNavHost` type-safe con `SharedTransitionLayout`, sistema temi OKLCH/AMOLED/Expressive e icone vettoriali `GrimorioIcons`. |
| `core.model`, `core.preferences` | Modelli di dominio puri, `NaturalSortComparator`, `UserPreferencesRepository` su Jetpack DataStore. |
| `core.database` | `GrimorioDatabase` (Room SQLite v3 + KSP + schemi JSON esportati e migrazioni `MIGRATION_1_2`, `MIGRATION_2_3`) con 11 tabelle: `library_items`, `reading_progress`, `reader_settings_overrides`, `bookmarks`, `reading_history`, `reading_orders`, `reading_order_items`, `scrapbook_entries`, `series_notes`, `pinned_references`, `hidden_folders`. |
| `core.storage`, `core.metadata`, `core.updater` | `SafFastScanner`, `PartialFileHasher`, `DifferentialLibraryScanner`, `LibrarySyncWorker`, `CoverCacheManager` (WebP + `cover.jpg`/`folder.png`), `ScrapbookStorageManager`, `LocalBackupManager` (`.zip`), parser `ComicInfoXmlParser`, `EpubOpfParser`, `PdfMetadataExtractor`, `SmartFilenameParser` e `GitHubUpdaterRepository`. |
| `engine.api`, `engine.comic`, `engine.pdf`, `engine.ebook`, `engine.image` | Contratto random-access `ReaderEngine`, `ReaderPageCoilFetcher` (Coil 3), `ComicReaderEngine`, `PdfReaderEngine`, `EpubReaderEngine`, `PageColorAnalyzer`, `PanelDetector`, `MarginAutoCropper`. |
| `feature.*` | `onboarding`, `library`, `details`, `reader`, `glossary`, `collections` (Scrapbook + Statistiche Heatmap), `orders`, `history`, `protectedshelf`, `wifidrop`, `settings`. |

---

## 6. Pubblicazione Automatica Nuove Release (CI/CD)

La repository include due workflow GitHub Actions pronti all'uso:
- **`.github/workflows/ci.yml`:** Esegue automaticamente tutti i test unitari e verifica la compilazione ad ogni push o Pull Request su `main`.
- **`.github/workflows/release.yml`:** Ad ogni creazione di un tag Git con prefisso `v` (es. `git tag v1.1.0 && git push origin v1.1.0`) — oppure manualmente tramite il pulsante *Run workflow* su GitHub — compila l'APK di Release firmato con R8, calcola il checksum SHA-256 e pubblica automaticamente la nuova **GitHub Release** notificabile dall'updater interno dell'app.

---

## 7. Changelog Versione per Versione

### `v1.0.0` — Release Completa Next-Gen & Utility Local-First *(2026-12-25)*
- **Motore EPUB & Pipeline Copertine Estesa:**
  - Aggiunto supporto completo al formato `.epub` (`BookFormat.EPUB`), estrazione metadati/copertina/spine offline `EpubOpfParser` (EPUB 2 & EPUB 3 `.opf`) e motore `EpubReaderEngine` su `SeekableByteChannel` con impaginazione `StaticLayout` nitida a qualsiasi livello di zoom.
  - Aggiunto rilevamento automatico delle copertine di cartella (`cover.jpg`, `cover.png`, `folder.jpg`, `folder.png`, `.webp`) in `SafFastScanner`, `CoverCacheManager` e `DifferentialLibraryScanner`.
- **Database Room v3 & Reader Universale Potenziato:**
  - Migrazione non-distruttiva `MIGRATION_2_3` con colonna `auto_crop` in `reader_settings_overrides` e algoritmo offline `MarginAutoCropper` integrato nella pipeline Coil 3.
  - Aggiunti 4 preset **Tap Zones** personalizzabili (*Standard*, *A forma di L*, *Bordi ampi*, *Solo swipe*) e adattamento automatico delle **Double-Page Spreads**.
  - Aggiunto gesto di **swipe orizzontale dal bordo** per richiamare le mappe fissate in *Quick Peek*.
- **Collezionismo, Glossario Serie, Scrapbook & Statistiche Heatmap:**
  - Implementato il **Glossario Personale della Serie** (`SeriesGlossarySheet`) richiamabile direttamente durante la lettura e dalla Scheda Dettaglio.
  - Implementata la **Cattura Scrapbook** nel Reader (ritaglio vignetta interattivo con preset `PanelDetector`, pagina intera, citazione testuale) e la schermata **Galleria Scrapbook** raggruppata per opera con esportazione PNG via `FileProvider`.
  - Implementata la schermata **Statistiche Locali** con **Calendario Heatmap** a 20 settimane, calcolo velocità media (pagine/ora), streak e **stima del tempo rimanente** nella Scheda Dettaglio.
- **Backup `.zip`, Grimorio Wi-Fi Drop & Branding Definitivo:**
  - Implementato `LocalBackupManager` per esportare e ripristinare l'intero ecosistema locale (incluso ripristino diretto dalla schermata **Onboarding** con ricollegamento automatico via `partialHash`).
  - Implementato **Grimorio Wi-Fi Drop**: server HTTP LAN locale (`WifiDropServer`) vincolato rigorosamente al ciclo di vita della schermata (`ON_START`/`ON_STOP`), generatore **QR Code ISO/IEC 18004 100% offline** (`QrCodeGenerator`) e web app Drag & Drop embedded con scrittura streaming diretta in SAF.
  - Integrata l'identità visiva ufficiale di Grimorio (Adaptive Icon Android + pipeline CI/CD firmata su `MicheleGrecoDev/Grimorio`).

### `v0.2.0` — Material 3 Expressive, Accessibilità, Cronologia & Scaffali Intelligenti
- Introdotto il motore temi **Material 3 Expressive** (`MotionScheme.expressive()`, Shared Element Transitions) con Anteprima Live, **Nero Puro AMOLED**, **Monet** + 6 palette OKLCH e **Colore Dinamico da Copertina**.
- Suite completa di **Accessibilità per la lettura**: font *Atkinson Hyperlegible*, Contrasto Elevato, Riduci Animazioni, Filtro Notturno software, Scala di Grigi, Tasti Volume e descrizioni TalkBack.
- Schema **Room v2** (`MIGRATION_1_2`) con **Cronologia Letture** raggruppata per data e cancellazione a 2 livelli, **Ordini di Lettura** con Drag & Drop, **Smart Shelves**, estrazione casuale **"Sorprendimi"** (dado + shake accelerometro) e **Scaffale Protetto** con `BiometricPrompt`.
- Aggiunti nel Reader: **Dark Mode Intelligente Manga B/N** (`64x64` HSV), **Tinta Carta** (`Multiply`), **Smart Panel View** offline (`PanelDetector`) e **Quick Peek**.
- Implementato l'aggiornamento manuale da **GitHub Releases** (`GitHubUpdaterRepository` + `SemanticVersion` + selezione ABI + `FileProvider`).

### `v0.1.0-mvp` — Fondamenta Local-First, Scanner SAF & Motori CBZ/PDF
- Setup architettura Android (Min SDK 26, Jetpack Compose, Room v1, DataStore, WorkManager, Coil 3 offline).
- Implementati `SafFastScanner` (`DocumentsContract.buildChildDocumentsUriUsingTree`), `PartialFileHasher` (64KB + 64KB + size) e `DifferentialLibraryScanner` non-distruttivo (`isUserEdited = true`).
- Pipeline metadati offline (`ComicInfoXmlParser`, `PdfMetadataExtractor`, `SmartFilenameParser`) e cache copertine WebP (`CoverCacheManager`).
- Implementati `ComicReaderEngine` (`SeekableByteChannel` + `NaturalSortComparator` + `BitmapRegionDecoder`) e `PdfReaderEngine` (`PdfRenderer` + `Matrix`), con lettore RTL/LTR/Webtoon e salvataggio progressi con debounce `500ms` + flush garantito in `ON_PAUSE`.

---

## 8. Licenza

Distribuito sotto licenza software libero **GNU General Public License v3.0 (GPLv3)** — vedi il file [LICENSE](LICENSE). Nessun tracciamento, nessun lock-in: i tuoi libri e i tuoi dati restano esclusivamente tuoi.
