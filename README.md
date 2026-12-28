<p align="center">
  <img src="docs/images/banner.jpeg" alt="Grimorio — Libri, fumetti e manga in un unico spazio" width="100%" />
</p>

<h1 align="center">Grimorio</h1>

<p align="center">
  <strong>Reader digitale universale open-source per Android (Manga, Comics occidentali, Ebook EPUB e PDF)</strong><br/>
  100% Local-First • Privacy-First • Non-Distruttivo • Material 3 Expressive &amp; Fantasy Fluid Motion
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

Puoi scaricare direttamente l'ultimo pacchetto **APK firmato (`grimorio-v1.3.0-universal.apk`)** dal tuo smartphone Android visitando la pagina ufficiale delle Release:

👉 **[Scarica l'ultimo APK di Grimorio da GitHub Releases](https://github.com/MicheleGrecoDev/Grimorio/releases/latest)**

1. Dal tuo smartphone apri il link qui sopra e tocca il file **`grimorio-v1.3.0-universal.apk`** sotto la voce *Assets*.
2. Apri il file scaricato e conferma l'installazione.
3. Per gli aggiornamenti futuri ti basterà toccare **"Aggiorna app"** in alto nella Home oppure aprire **Impostazioni → Informazioni → Aggiorna** direttamente dall'app!

<p align="center">
  <img src="docs/images/recap.jpeg" alt="Grimorio — Leggi in ogni formato con Material 3 Expressive" width="100%" />
</p>

---

## Indice
1. [Filosofia e Vincoli Architetturali](#1-filosofia-e-vincoli-architetturali)
2. [Requisiti di Sistema e di Sviluppo](#2-requisiti-di-sistema-e-di-sviluppo)
3. [Come Avviare e Compilare il Progetto](#3-come-avviare-e-compilare-il-progetto)
4. [Funzionalità Principali](#4-funzionalità-principali)
5. [Architettura del Codice e Database Room](#5-architettura-del-codice-e-database-room)
6. [Pubblicazione Automatica Nuove Release (CI/CD)](#6-pubblicazione-automatica-nuove-release-cicd)
7. [Changelog Versione per Versione](#7-changelog-versione-per-versione)
8. [Licenza](#8-licenza)

---

## 1. Filosofia e Vincoli Architetturali

**Grimorio** nasce per offrire un'esperienza di lettura locale di livello flagship su Android rispettando tre principi non negoziabili:

- **100% Local-First & Privacy-First:** Nessun account, nessun cloud, nessun SDK di analisi o telemetria, zero chiamate di rete all'avvio o in background. Il permesso `android.permission.INTERNET` viene utilizzato **esclusivamente** su azione manuale esplicita dell'utente quando tocca *"Aggiorna app"* (interrogazione delle release ufficiali su `MicheleGrecoDev/Grimorio`).
- **Invariante Non-Distruttiva (Permesso SAF `READ`-Only):** Grimorio richiede esclusivamente il permesso di lettura (`FLAG_GRANT_READ_URI_PERMISSION`) sull'unica cartella libreria scelta dall'utente (`rootFolderUri`). I file originali non vengono **mai** spostati, rinominati, riconvertiti o modificati. Qualsiasi personalizzazione di titolo, autore, serie, numero volume, categoria o copertina viene salvata nel database locale (`isUserEdited = true`) e protetta durante tutte le scansioni future.
- **SAF Random-Access ad Alte Prestazioni:**
  - **Zero `DocumentFile.listFiles()`:** La scansione ricorsiva (`SafFastScanner`) interroga direttamente `ContentResolver` tramite `DocumentsContract.buildChildDocumentsUriUsingTree(...)` rilevando i volumi per estensione case-insensitive (`.cbz`, `.cbr`, `.zip`, `.pdf`, `.epub`).
  - **Zero copie su disco per file locali:** Gli archivi `CBZ`/`ZIP`, `CBR` (RAR4), `EPUB` e i documenti `PDF` vengono aperti in sola lettura tramite `ParcelFileDescriptor` (`"r"`) e `PfdSeekableByteChannel` (`Os.pread` GC-safe), con decodifica subsampled e tiling regionale ad alta definizione (`BitmapRegionDecoder` / `PdfRenderer` + `Matrix`) anti-`OutOfMemoryError`.

---

## 2. Requisiti di Sistema e di Sviluppo

### Dispositivo Android (Runtime)
- **Sistema Operativo:** Android 8.0 Oreo (**Min SDK 26**) o superiore (Target SDK 35, Compile SDK 37).
- **Formati supportati:** `.cbz`, `.cbr` (RAR4 e ZIP-disguised), `.zip` (con ordinamento naturale delle pagine e `ComicInfo.xml`), `.pdf` (nativo vettoriale), `.epub` (EPUB 2 & EPUB 3 `.opf` + capitoli XHTML e illustrazioni).
- **Integrazione di sistema "Apri con":** Grimorio si registra come lettore di sistema Android per aprire istantaneamente file `.cbz`, `.cbr`, `.pdf`, `.epub` e `.zip` da qualsiasi File Manager o app esterna, anche fuori dalla cartella libreria.

### Ambiente di Sviluppo (Build)
- **IDE consigliato:** Android Studio **2025.3 / 2026.x+** (con JetBrains Runtime **JBR 25** incluso).
- **JDK:** Il daemon Gradle (`Gradle 9.6.0` + `AGP 9.5.3`) utilizza **JDK 25**; il bytecode Android compilato mantiene compatibilità **JVM Target 17**.
- **Android SDK:** Piattaforma **API 37** (Compile SDK).

---

## 3. Come Avviare e Compilare il Progetto

### A. Clona la Repository e Apri in Android Studio
```bash
git clone https://github.com/MicheleGrecoDev/Grimorio.git
cd Grimorio
```
1. Apri **Android Studio** e seleziona **Open** scegliendo la cartella `Grimorio`.
2. Attendi il completamento del **Gradle Sync**.
3. Seleziona un dispositivo fisico o un emulatore (API 26+) e premi **Run (`▶`)**.

### B. Da Riga di Comando (Terminale)

```bash
# 1. Eseguire tutta la suite di Unit Test (JUnit 4)
./gradlew testDebugUnitTest

# 2. Compilare l'APK di Debug (app/build/outputs/apk/debug/)
./gradlew assembleDebug

# 3. Installare su un dispositivo/emulatore collegato via ADB
./gradlew installDebug

# 4. Compilare l'APK di Release ottimizzato con R8 / Resource Shrinking
./gradlew assembleRelease
```

---

## 4. Funzionalità Principali

### 1. Cartella Libreria Unica & Scanner Differenziale a Doppia Fase
- **Unica cartella radice (`rootFolderUri`):** Configurabile al primo avvio (Onboarding) e modificabile in qualsiasi momento da **Impostazioni → Cartella libreria (SAF)**, con supporto al ripristino pre-scansione da backup locale `.zip`.
- **Pipeline a 2 fasi istantanea (`DifferentialLibraryScanner`):**
  - *Fase 1 (Indicizzazione lampo):* Inserisce immediatamente in Room tutti i nuovi file rilevati tramite `SmartFilenameParser` (compatibile con il motore regex ICU di Android ART) così la Home si popola in pochi millisecondi, ricollegando automaticamente i file spostati o rinominati tramite `partialHash` (`SHA-256` su primi 64 KB + ultimi 64 KB + dimensione).
  - *Fase 2 (Arricchimento background):* Estrae metadati embedded (`ComicInfo.xml`, `.opf`, PDF `/Info`), genera miniature copertina WebP (supportando anche `cover.jpg`/`folder.png` di cartella) e calcola il numero totale di pagine.

### 2. Home Editoriale, Animazioni "Fantasy / Grimorio" & Scheda Contenuto
- **Home organizzata per esperienza di lettura:**
  - **Hero Card *"In lettura"*** con avanzamento rapido e sottile bordo luminoso animato (lavanda/oro antico).
  - **I miei libri** (file singoli EPUB / PDF con densità card personalizzabile *Compatta / Bilanciata / Ampia* e badge/barre opzionali).
  - **I miei comics** e **I miei manga** raggruppati automaticamente per cartelle di serie con ordinamento naturale dei volumi (`Vol. 01`, `Vol. 02`, …, `Vol. 10`).
- **Scheda Contenuto completa (`DetailsScreen`):** Transizioni Shared Element sulla copertina, **Colore Dinamico estratto dalla copertina**, conteggio pagine (`Pagina X di Y`), **stima intelligente del tempo di lettura**, selettore rapido stato (`Da iniziare`, `In corso`, `Terminato`), segnalibri salvati ed editor non-distruttivo di metadati e copertina.
- **Fisica e Micro-interazioni Fantasy:** Transizioni tra schermate a molla morbida (`spring` + slide + fade + micro-scale `0.96f → 1f`), pressione elastica (`0.97f`) su card e pulsanti, apparizione a cascata (*staggered entry*) e rispetto istantaneo dell'opzione *"Ridotte (0ms)"* e di `ANIMATOR_DURATION_SCALE` di sistema.

### 3. Lettore Full-Screen Immersivo & Zoom/Pan Libero Anti-Conflitto
- **Schermo Intero Reale:** Pulsante dedicato nella barra superiore (e opzione di *Avvio automatico a schermo intero*) che nasconde Status Bar, Navigation Bar (`WindowInsetsControllerCompat` con `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`) e controlli HUD lasciando il 100% del display alla tavola. Un tocco centrale mostra la pillola flottante discreta *"Esci da schermo intero"*, mentre il gesto *Indietro* esce prima dallo schermo intero senza chiudere il volume.
- **Pinch-to-Zoom (`1x..5x`) & Pan Libero Anti-Conflitto:**
  - Blocco automatico dello swipe di `HorizontalPager` / `LazyColumn` quando `scale > 1.05f` (nessun cambio pagina accidentale mentre esplori una tavola zoomata) con clamping dinamico preciso ai bordi reali dell'immagine e caricamento tile HD (`renderPageRegion`).
  - **Doppio tap a molla (`1x ↔ 2.5x`)** centrato esattamente sul punto toccato e reset automatico a `1x` al cambio pagina.
  - **Curva di profondità e parallasse** durante lo sfoglio delle pagine (disattivabile).
- **Strumenti Next-Gen & QoL in Lettura:**
  - Direzioni **Destra → Sinistra (RTL)**, **Sinistra → Destra (LTR)** e **Verticale (Webtoon)** salvabili per singolo volume o intera cartella/serie.
  - **Luminosità dedicata nel lettore**, **Tinta Carta Calda** (*Avorio*, *Pergamena*, *Grigio caldo*), **Dimmer Notturno** sotto la luminosità minima hardware, **Scala di Grigi** e **Dark Mode Intelligente Manga B/N**.
  - **Smart Panel View** offline (navigazione guidata vignetta per vignetta), **Auto-Crop margini**, adattamento automatico **Tavole Doppie**, **Quick Peek** (pagine/mappe fissate richiamabili dal bordo), **Glossario Personale della Serie**, **Tasti Volume** (+ inversione), **Feedback Aptico** e **Conferma Uscita**.

### 4. Impostazioni Complete (Estetica, QoL e Utilizzo)
Riorganizzate in 4 sezioni chiare su Jetpack DataStore (`UserPreferencesRepository`):
- **Aspetto & Estetica:** *Tema* (*Sistema / Chiaro / Scuro* + **Nero Puro AMOLED `#000000`**), *Colore principale* (**Monet** + palette OKLCH *Grimorio Viola*, *Pergamena & Oro*, *Foresta*, *Cremisi*, *Lavanda*, *Monocromo*), *Colore dinamico da copertina*, *Stile animazioni* (*Fantasy Fluido / Essenziale / Ridotte 0ms*), *Layout libreria Home* e *Dimensione testo UI & Font Alta Leggibilità (Atkinson Hyperlegible)*.
- **Lettura & Quality of Life:** Direzione e adattamento predefiniti, *Avvio automatico a schermo intero*, *Luminosità dedicata*, *Filtro comfort visivo*, *Mantieni schermo acceso*, *Tasti volume*, *Feedback aptico* e *Conferma uscita dal lettore*.
- **Libreria & Utilizzo:** *Cartella libreria (SAF)*, *Comportamento al clic in Home* (*Apri Scheda Contenuto* o *Apri subito nel Lettore*), *Scansione automatica all'avvio* e *Gestione cache copertine & Backup `.zip`*.
- **Informazioni:** Versione corrente, controllo aggiornamenti GitHub Releases on-demand e crediti.

---

## 5. Architettura del Codice e Database Room

La codebase adotta **Clean Architecture + MVVM reattivo (`StateFlow` / Coroutines)** in `app/src/main/kotlin/com/grimorio/`:

| Layer / Package | Responsabilità Principale |
| :--- | :--- |
| `app.di`, `app.navigation`, `app.ui.*` | `AppContainer` DI zero-reflection, `GrimorioNavHost` type-safe con `SharedTransitionLayout` e `ExternalReaderDestination`, temi OKLCH/AMOLED/Expressive, modificatori `GrimorioMotion` e icone vettoriali `GrimorioIcons`. |
| `core.model`, `core.preferences` | Modelli di dominio, `NaturalSortComparator`, `SafPathFormatter`, `UserPreferences` e `UserPreferencesRepository` su Jetpack DataStore. |
| `core.database` | `GrimorioDatabase` (Room SQLite v4 + KSP + schemi JSON esportati e migrazioni `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`) per `library_items`, `reading_progress`, `reader_settings_overrides`, `bookmarks`, `reading_history`, `series_notes` e `pinned_references`. |
| `core.storage`, `core.metadata`, `core.updater` | `SafFastScanner`, `PfdSeekableByteChannel`, `SeekableSafDescriptor`, `PartialFileHasher`, `DifferentialLibraryScanner`, `LibrarySyncScheduler`, `CoverCacheManager`, `LocalBackupManager` (`.zip`), parser metadati offline e `GitHubUpdaterRepository`. |
| `engine.*` | `ReaderEngine`, `ReaderPageCoilFetcher` (Coil 3), `ComicReaderEngine` (CBZ/ZIP/CBR), `PdfReaderEngine`, `EpubReaderEngine`, `PageColorAnalyzer`, `PanelDetector`, `MarginAutoCropper`. |
| `feature.*` | `onboarding`, `library`, `details`, `reader`, `glossary`, `settings`. |

---

## 6. Pubblicazione Automatica Nuove Release (CI/CD)

- **`.github/workflows/ci.yml`:** Esegue automaticamente unit test e `assembleDebug` ad ogni push o Pull Request su `main`.
- **`.github/workflows/release.yml`:** Ad ogni push di un tag `v*` (es. `v1.3.0`), esegue i test, compila l'APK di Release firmato con R8, genera il checksum `.sha256` e pubblica la **GitHub Release** rilevabile dall'updater interno dell'app.

---

## 7. Changelog Versione per Versione

### `v1.3.0` — Lettore Full-Screen, Zoom Libero Anti-Conflitto, Animazioni Fantasy & Impostazioni QoL *(2026-12-28)*
- **Lettore Full-Screen Reale & Gesti Avanzati:**
  - Aggiunto pulsante dedicato **Schermo Intero** con `WindowInsetsControllerCompat` (Status Bar + Navigation Bar nascoste), pillola flottante discreta *"Esci da schermo intero"* al tap centrale e `BackHandler` che esce dallo schermo intero prima di chiudere il volume.
  - Nuovo motore **Pinch-to-Zoom (`1x..5x`) & Pan libero** con blocco automatico dello scorrimento di `HorizontalPager` / `LazyColumn` quando `scale > 1.05f`, clamping dinamico ai bordi reali della pagina, doppio tap a molla (`1x ↔ 2.5x`) centrato sul punto toccato e reset automatico al cambio pagina.
  - Risolto ogni troncamento nei pannelli Impostazioni Rapide di lettura con layout `FlowRow` adattivi e chip pillola anti-overflow (`minHeight = 40.dp`, `softWrap = false`).
- **Animazioni "Fantasy / Grimorio" & Cura Estetica:**
  - Transizioni schermate a molla morbida (`spring` + slide + fade + micro-scale `0.96f → 1f`), effetto profondità/parallasse nello sfoglio pagine, pressione elastica (`0.97f`), *staggered entry* e sottile bordo luminoso animato lavanda/oro sulla Hero Card *"In lettura"* e sulla CTA *"Apri nel lettore"*.
- **Espansione Impostazioni QoL, Estetica e Utilizzo (DataStore):**
  - Nuove opzioni per *Stile animazioni* (*Fantasy Fluido / Essenziale / Ridotte*), *Layout libreria Home* (densità card, badge formato, barre avanzamento), *Scala dimensione testo UI*, *Avvio automatico a schermo intero*, *Luminosità dedicata nel lettore*, *Filtro comfort visivo*, *Feedback aptico*, *Conferma uscita dal lettore*, *Comportamento al clic in Home*, *Scansione automatica all'avvio* e *Gestione/svuotamento cache copertine*.

### `v1.2.2` — Fix Regex ICU Android (`uq2`) & Flusso Permessi SAF `READ`-Only *(2026-12-28)*
- Corretto pattern Regex in `SmartFilenameParser` per piena compatibilità con il motore ICU di Android ART in build Release R8.
- Acquisizione sincrona esclusiva di `FLAG_GRANT_READ_URI_PERMISSION` su `OpenDocumentTree` ed eliminazione della race condition con `ON_RESUME` durante il cambio cartella.

### `v1.2.1` — Integrazione "Apri con Grimorio", `rootFolderUri` Unico & Scanner SAF a 2 Fasi *(2026-12-28)*
- Aggiunti `<intent-filter>` completi in `AndroidManifest.xml` e gestione `ACTION_VIEW` in `onCreate` / `onNewIntent` per aprire `.cbz`, `.cbr`, `.pdf`, `.epub` e `.zip` esterni direttamente nel Lettore.
- Unificato `rootFolderUri` in `UserPreferencesRepository`, introdotta pipeline SAF a 2 fasi per popolamento istantaneo della Home e risolto il reset offset POSIX `Os.lseek` sugli archivi `.cbr`.

### `v1.2.0` – `v1.1.0` — Refactor UI/UX Figma in Material 3 Expressive
- Redesign editoriale pulito della Home (*In lettura*, *I miei libri*, *I miei comics*, *I miei manga*), Scheda Contenuto con statistiche individuali, alleggerimento profondo delle dipendenze e transizioni Shared Element.

### `v1.0.0` — Release Iniziale Universale Local-First
- Motori random-access offline per `CBZ`/`ZIP`/`CBR`, `PDF` ed `EPUB` (EPUB 2/3), database Room con migrazioni non-distruttive, backup `.zip` locale e updater manuale da GitHub Releases.

---

## 8. Licenza

Distribuito sotto licenza software libero **GNU General Public License v3.0 (GPLv3)** — vedi il file [LICENSE](LICENSE). Nessun tracciamento, nessun lock-in: i tuoi libri e i tuoi dati restano esclusivamente tuoi.
