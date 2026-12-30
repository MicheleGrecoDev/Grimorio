<p align="center">
  <img src="docs/images/banner.jpeg" alt="Grimorio — Libri, fumetti e manga in un unico spazio" width="100%" />
</p>

<h1 align="center">Grimorio</h1>

<p align="center">
  <strong>Reader digitale universale open-source per Android (Manga, Comics, EPUB, MOBI, AZW3 e PDF)</strong><br/>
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

Puoi scaricare direttamente l'ultimo pacchetto **APK firmato (`grimorio-v1.4.0-universal.apk`)** dal tuo smartphone Android visitando la pagina ufficiale delle Release:

👉 **[Scarica l'ultimo APK di Grimorio da GitHub Releases](https://github.com/MicheleGrecoDev/Grimorio/releases/latest)**

1. Dal tuo smartphone apri il link qui sopra e tocca il file **`grimorio-v1.4.0-universal.apk`** sotto la voce *Assets*.
2. Apri il file scaricato e conferma l'installazione.
3. Per gli aggiornamenti futuri ti basterà aprire **Impostazioni → Informazioni → Aggiorna** direttamente dall'app!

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

- **100% Local-First & Privacy-First:** Nessun account, nessun cloud, nessun SDK di analisi o telemetria, zero chiamate di rete all'avvio o in background. TTS, dizionario/traduzione, evidenziazioni e tutti i motori di lettura funzionano **interamente offline**. Il permesso `android.permission.INTERNET` viene utilizzato **esclusivamente** su azione manuale esplicita dell'utente dentro *Impostazioni → Informazioni → Aggiorna* (interrogazione delle release ufficiali su `MicheleGrecoDev/Grimorio`).
- **Invariante Non-Distruttiva (Permesso SAF `READ`-Only):** Grimorio richiede esclusivamente il permesso di lettura (`FLAG_GRANT_READ_URI_PERMISSION`) sull'unica cartella libreria scelta dall'utente (`rootFolderUri`). I file originali non vengono **mai** spostati, rinominati, riconvertiti o modificati. Qualsiasi personalizzazione di titolo, autore, serie, numero volume, categoria o copertina viene salvata nel database locale (`isUserEdited = true`) e protetta durante tutte le scansioni future.
- **SAF Random-Access ad Alte Prestazioni:**
  - **Zero `DocumentFile.listFiles()`:** La scansione ricorsiva (`SafFastScanner`) interroga direttamente `ContentResolver` tramite `DocumentsContract.buildChildDocumentsUriUsingTree(...)` rilevando i volumi per estensione case-insensitive (`.cbz`, `.cbr`, `.cb7`, `.zip`, `.pdf`, `.epub`, `.mobi`, `.azw3`).
  - **Zero decompressione completa su disco:** Gli archivi `CBZ`/`ZIP`, `CBR` (RAR4 & RAR5) e `CB7` (7-Zip via `libarchive` NDK/JNI allineato a 16 KB), gli ebook `EPUB`, `MOBI`, `AZW3` e i documenti `PDF` vengono letti direttamente dal `ParcelFileDescriptor` SAF (`"r"`) con decodifica subsampled e tiling regionale ad alta definizione (`BitmapRegionDecoder` / `PdfRenderer` + `Matrix`) anti-`OutOfMemoryError`.

---

## 2. Requisiti di Sistema e di Sviluppo

### Dispositivo Android (Runtime)
- **Sistema Operativo:** Android 8.0 Oreo (**Min SDK 26**) o superiore (Target SDK 35, Compile SDK 37, nativo allineato a pagine da 16 KB).
- **Formati supportati:**
  - **Fumetti & Manga:** `.cbz`, `.cbr` (RAR4 e **RAR5** nativo), `.cb7` (**7-Zip** nativo), `.zip` (con ordinamento naturale e `ComicInfo.xml`).
  - **Ebook & Documenti:** `.epub` (EPUB 2 & 3), `.mobi` (PalmDOC / MOBI6), `.azw3` (Kindle Format 8 / KF8 senza DRM), `.pdf` (nativo vettoriale con estrazione testo offline).
- **Integrazione di sistema "Apri con":** Grimorio si registra come lettore di sistema Android per aprire istantaneamente file `.cbz`, `.cbr`, `.cb7`, `.zip`, `.pdf`, `.epub`, `.mobi` e `.azw3` da qualsiasi File Manager o app esterna.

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

### 1. Guida Interattiva al Primo Avvio & Scanner Differenziale Parallelo
- **Guida Interattiva a 3 Step (`OnboardingScreen`):** Alla prima accensione guida l'utente nella scelta/creazione della cartella locale SAF, nell'esplorazione della Home/Scheda Contenuto e nei controlli del Lettore, con pulsante **"Salta guida"** sempre accessibile in basso a destra.
- **Unica cartella radice (`rootFolderUri`):** Configurabile in Onboarding o da **Impostazioni → Cartella libreria (SAF)**, con supporto al ripristino da backup locale `.zip`.
- **Pipeline a 2 fasi ottimizzata (`DifferentialLibraryScanner`):**
  - *Fase 1 (Indicizzazione lampo):* Query batch SQLite (zero N+1), ricollegamento file spostati tramite `partialHash` e skip istantaneo degli ebook non modificati.
  - *Fase 2 (Arricchimento parallelo controllato):* Estrae metadati (`ComicInfo.xml` anche da `.cbr`/`.cb7`, `.opf`, tag `EXTH` di `MOBI`/`AZW3`, PDF `/Info`), genera miniature copertina WebP e calcola il numero totale di pagine con concorrenza limitata.

### 2. Home Pulita, Scheda Contenuto Coerente & Transizioni Fluide
- **Default alla prima accensione:** Tema **Scuro** + palette **Grimorio Viola**.
- **Home editoriale pulita:** Hero Card **"In lettura"** con bordo statico adattivo alla palette attiva, sezioni *I miei libri*, *I miei comics* e *I miei manga* con ordinamento e raggruppamento eseguiti su `Dispatchers.Default` (zero I/O sul Main Thread).
- **Transizione calma Home ↔ Impostazioni:** Scorrimento morbido a tendina da sinistra verso destra tra Home e Impostazioni (rispettando *"Riduci animazioni"*).
- **Scheda Contenuto (`DetailsScreen`):** Eredita sempre fedelmente il tema e la palette attiva (Chiaro, Scuro, AMOLED), con Shared Element sulla copertina, stima del tempo di lettura, stato, segnalibri ed editor metadati/copertina non-distruttivo.

### 3. Lettore Avanzato (Full-Screen, Doppia Pagina, Prossimo Volume, TTS & Dizionario Offline)
- **Schermo Intero Reale & Zoom/Pan Libero Anti-Conflitto:**
  - Modalità immersiva con Status Bar e Navigation Bar nascoste (`WindowInsetsControllerCompat`), pillola flottante *"Esci da schermo intero"* e gestione dedicata di `BackHandler`.
  - Pinch-to-zoom (`1x..5x`), doppio tap a molla (`1x ↔ 2.5x`) centrato sul tocco, pan libero con clamping dinamico e blocco automatico dello swipe pager quando `scale > 1.05f`.
- **Supporto Tablet & Doppia Pagina (Landscape / `Expanded`):**
  - Attiva automaticamente la visualizzazione a **2 pagine affiancate** per Manga (RTL) e Comics (LTR) in orizzontale o su tablet/foldable (`≥ 840dp`).
  - Toggle **"Sfalsa copertina"** (attivo di default nel lettore e in *Impostazioni → Lettura*): mantiene la Pagina 1 singola così che tutte le doppie tavole interne (`2-3`, `4-5`, …) combacino alla perfezione.
- **Fine Volume & *"Prossimo Volume"* Intelligente (`NextVolumeResolver`):**
  - Oltre l'ultima pagina compare la schermata di completamento M3 Expressive con il pulsante diretto **"Inizia [Nome Prossimo Volume] →"**.
  - **Manga:** sempre attivo nella stessa cartella con `NaturalSortComparator`.
  - **Comics e Libri:** attivo **esclusivamente** in presenza dello stesso titolo base e di chiara sequenzialità numerica (`Vol. 01 → Vol. 02`, `#1 → #2`), evitando proposte scollegate per volumi indipendenti.
- **Sintesi Vocale Offline (`Ascolta (TTS)`) per EPUB, PDF, MOBI e AZW3:**
  - Basata sul motore nativo `android.speech.tts.TextToSpeech` (zero peso extra sull'APK, zero rete) con Play/Pausa/Stop, avanzamento automatico per paragrafo/pagina, velocità (`0.75x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`), **Sleep Timer** (`15/30/45/60 min` e `Fine capitolo/pagina`), gestione `AudioFocus` e rilascio sicuro all'uscita.
- **Evidenziazione Locale, Copia & Dizionario/Traduzione Offline:**
  - In modalità testo interattiva su `EPUB`, `PDF`, `MOBI` e `AZW3`, la selezione di parole/frasi apre un menu contestuale rapido a 3 azioni: **Evidenzia** (salvata localmente in Room v5 e consultabile da *Indice e strumenti*), **Copia** e **Dizionario / Traduci** (`Intent.ACTION_PROCESS_TEXT` / `ACTION_SEND` verso dizionari e traduttori offline di sistema).
- **Strumenti Next-Gen & QoL:** Direzioni RTL/LTR/Webtoon, luminosità dedicata, *Tinta Carta*, *Dimmer Notturno*, *Dark Mode Intelligente Manga B/N*, *Smart Panel View*, *Auto-Crop margini* bulk-optimized, *Quick Peek*, *Glossario Serie*, *Tasti Volume* e *Feedback Aptico*.

### 4. Impostazioni Complete (Estetica, QoL e Utilizzo)
- **Aspetto & Estetica:** Tema (*Sistema / Chiaro / Scuro* + **Nero Puro AMOLED**), Colore principale (**Monet** + palette OKLCH curate), Stile animazioni (*Fantasy Fluido / Essenziale / Ridotte 0ms*), Layout libreria Home, Dimensione testo UI e **Font Alta Leggibilità (Atkinson Hyperlegible)**.
- **Lettura & Quality of Life:** Direzione e adattamento predefiniti, **Sfalsa copertina**, Avvio automatico a schermo intero, Luminosità dedicata, Filtro comfort visivo, Mantieni schermo acceso, Tasti volume, Feedback aptico e Conferma uscita.
- **Libreria & Utilizzo:** Cartella libreria (SAF), Comportamento al clic in Home, Scansione automatica all'avvio, Cache copertine e **Backup/Ripristino locale `.zip`** (inclusi progressi, segnalibri, note ed evidenziazioni).
- **Informazioni:** Versione corrente, controllo aggiornamenti GitHub Releases on-demand e crediti.

---

## 5. Architettura del Codice e Database Room

La codebase adotta **Clean Architecture + MVVM reattivo (`StateFlow` / Coroutines)** in `app/src/main/kotlin/com/grimorio/`:

| Layer / Package | Responsabilità Principale |
| :--- | :--- |
| `app.di`, `app.navigation`, `app.ui.*` | `AppContainer` DI zero-reflection, `GrimorioNavHost` type-safe con `SharedTransitionLayout` e transizione calma Home ↔ Impostazioni, temi OKLCH/AMOLED/Expressive e set minimale di icone `GrimorioIcons`. |
| `core.model`, `core.preferences` | `BookFormat` (`CBZ`, `CBR`, `CB7`, `ZIP`, `PDF`, `EPUB`, `MOBI`, `AZW3`), `NaturalSortComparator`, `NextVolumeResolver`, `SafPathFormatter`, `UserPreferences` e `UserPreferencesRepository` su DataStore. |
| `core.database` | `GrimorioDatabase` (Room SQLite **v5** + KSP + schemi JSON esportati e migrazioni `MIGRATION_1_2`..`MIGRATION_4_5`) per `library_items`, `reading_progress`, `reader_settings_overrides`, `bookmarks`, `reading_history`, `series_notes`, `pinned_references` e `text_highlights`. |
| `core.storage`, `core.metadata`, `core.updater` | `SafFastScanner`, `PfdSeekableByteChannel`, `SeekableSafDescriptor`, `PartialFileHasher`, `DifferentialLibraryScanner` parallelo, `CoverCacheManager`, `LocalBackupManager` (`.zip`), `MobiAzw3Parser`, `EpubOpfParser`, `ComicInfoXmlParser`, `PdfMetadataExtractor` e `GitHubUpdaterRepository`. |
| `engine.*` | `ReaderEngine`, `TextCapableReaderEngine`, `ComicReaderEngine` + `LibArchiveSafReader` (NDK `libarchive` RAR4/RAR5/7z), `PdfReaderEngine` + `PdfOfflineTextExtractor`, `EpubReaderEngine` + `MobiAzw3ReaderEngine` + `EbookPageRenderer` condiviso, `PageColorAnalyzer`, `PanelDetector`, `MarginAutoCropper`. |
| `feature.*` | `onboarding` (Guida 3 step), `library`, `details`, `reader` (Doppia pagina, EndOfVolume, TTS, selezione testo), `glossary`, `settings`. |

---

## 6. Pubblicazione Automatica Nuove Release (CI/CD)

- **`.github/workflows/ci.yml`:** Esegue automaticamente unit test e `assembleDebug` ad ogni push o Pull Request su `main`.
- **`.github/workflows/release.yml`:** Ad ogni push di un tag `v*` (es. `v1.4.0`), esegue i test, compila l'APK di Release firmato con R8, genera il checksum `.sha256` e pubblica la **GitHub Release** rilevabile dall'updater interno dell'app.

---

## 7. Changelog Versione per Versione

### `v1.4.0` — Guida Interattiva, Doppia Pagina, Prossimo Volume, TTS & Dizionario Offline, CBR/CB7 (libarchive) & MOBI/AZW3 + Debloat Completo *(2026-12-30)*
- **UI, Temi & Guida Interattiva:**
  - Rimosso il filtro/tinta giallo dalla **Scheda Contenuto** (`DetailsScreen` eredita sempre fedelmente il tema e la palette attiva).
  - Impostati **Tema Scuro + Grimorio Viola** come predefiniti alla prima accensione.
  - Pulizia Home: rimossa la cornice animata arcobaleno dalla Hero Card *"In lettura"* (ora bordo statico adattivo) e spostato l'updater esclusivamente dentro *Impostazioni*.
  - Aggiunta **transizione calma a tendina da sinistra verso destra** per il passaggio Home ↔ Impostazioni.
  - Nuova **Guida Interattiva a 3 step** alla prima accensione con selezione diretta della cartella SAF e pulsante **"Salta guida"** sempre visibile in basso a destra.
- **Lettura Avanzata 100% Offline:**
  - **Modalità Doppia Pagina Landscape / Tablet (`Expanded`)** per Manga (RTL) e Comics (LTR) con toggle **"Sfalsa copertina"** (attivo di default).
  - **Schermata di Fine Volume M3 Expressive** con pulsante **"Inizia [Nome Prossimo Volume] →"** intelligente (sempre attivo per Manga nella stessa cartella; attivo solo su serie con stesso titolo base e sequenzialità numerica per Comics e Libri).
  - **Sintesi Vocale Offline (`TextToSpeech`)** per EPUB, PDF, MOBI e AZW3 con Play/Pausa/Stop, avanzamento paragrafo/pagina, velocità (`0.75x..2.0x`), **Sleep Timer** (`15/30/45/60 min`, `Fine capitolo/pagina`) e gestione `AudioFocus`.
  - **Evidenziazione locale in Room v5, Copia & Dizionario/Traduzione Offline** (`ACTION_PROCESS_TEXT` / `ACTION_SEND`) alla selezione del testo su EPUB, PDF, MOBI e AZW3.
- **Nuovi Formati Extra:**
  - Integrazione nativa **`libarchive` NDK/JNI** (allineata a 16 KB) per lettura diretta da SAF di **`.cbr` (RAR4 & RAR5)** e **`.cb7` (7-Zip)** senza estrazione su disco, incluso `ComicInfo.xml`.
  - Nuovo parser e motore offline per ebook **`.mobi`** e **`.azw3` (KF8)** senza DRM, pienamente compatibile con TTS, evidenziazioni e dizionario offline.
- **Debloat Completo, Bug-Fix & Prestazioni:**
  - Rimosse le dipendenze `androidx.palette` e `junrar`, 13 icone inutilizzate, preferenze/modificatori morti e ~460 righe duplicate unificate in `EbookPageRenderer` (con cache immagini LRU da 8 MB).
  - Risolte query SQLite N+1 e ri-scansioni ridondanti degli ebook in `DifferentialLibraryScanner` (con arricchimento parallelo controllato), spostato il raggruppamento di `LibraryViewModel` su `Dispatchers.Default`, eliminato il secondo `SettingsViewModel` in Home, ottimizzato `MarginAutoCropper` con bulk `getPixels()`, protetto `PdfOfflineTextExtractor` da OOM e risolto il bug di navigazione `<` sull'ultimo spread in doppia pagina.

### `v1.3.0` — Lettore Full-Screen, Zoom Libero Anti-Conflitto, Animazioni Fantasy & Impostazioni QoL *(2026-12-28)*
- Lettore Full-Screen reale con `WindowInsetsControllerCompat`, pinch-to-zoom (`1x..5x`) anti-conflitto pager, pannelli `FlowRow` senza troncamenti e Impostazioni QoL ampliate.

### `v1.2.2` — Fix Regex ICU Android (`uq2`) & Flusso Permessi SAF `READ`-Only *(2026-12-28)*
- Corretto pattern Regex ICU in `SmartFilenameParser`, permessi SAF `READ`-only e guardia anti-race su `ON_RESUME`.

### `v1.2.1` — Integrazione "Apri con Grimorio", `rootFolderUri` Unico & Scanner SAF a 2 Fasi *(2026-12-28)*
- `<intent-filter>` completi in `AndroidManifest.xml`, `rootFolderUri` unico su DataStore e pipeline SAF a 2 fasi.

### `v1.2.0` – `v1.0.0` — Redesign Material 3 Expressive & Release Iniziale
- Motori random-access offline per `CBZ`/`ZIP`/`CBR`, `PDF` ed `EPUB`, database Room con migrazioni non-distruttive, backup `.zip` locale e updater manuale da GitHub Releases.

---

## 8. Licenza

Distribuito sotto licenza software libero **GNU General Public License v3.0 (GPLv3)** — vedi il file [LICENSE](LICENSE). Nessun tracciamento, nessun lock-in: i tuoi libri e i tuoi dati restano esclusivamente tuoi.
