# Direttiva: Architettura di Iris Mobile

## Obiettivo
Definire e preservare l'architettura modulare di **Iris Mobile**, mantenendo la parità funzionale con Iris Desktop (`v1.6.0`, vedi `directives/parity_sync.md`) e la portabilità Kotlin Multiplatform (KMP).

## Struttura Moduli
- **`:core-photo`** (`kotlin("jvm")`, zero dipendenze Android/AndroidX):
  - `core/model`: modelli immutabili (`PhotoAsset` con `relativeParent` e `primaryRef()`, `AssetKind`, `PickFlag`, `CullingMetadata`, `ExifInfo`, `SortOrder`, `FilterMode`, `FileRef`).
  - `core/io`: astrazioni I/O pure (`RandomAccessSource`, `PhotoFileEntry` con `relativeParent`, `ByteArrayRandomAccessSource`) disaccoppiate da `java.io.File` / SAF `ParcelFileDescriptor`.
  - `core/scanner`: `FolderScanner` con raggruppamento `RAW+JPG+XMP` isolato per sottocartella (`relativeParent`), ID univoci monotonici (`AtomicLong`), 12 estensioni RAW, 4 standard, doppio formato XMP Lightroom + Darktable, e `compareAssets()` con ordinamento naturale per `(relativeParent, stem)`.
  - `core/raw`: estrattori binari zero-demosaic (`RafFastPath`, `Cr3PreviewExtractor`, `TiffPreviewExtractor` incluso tipo TIFF `13` `IFD`, `JpegHeaderInspector` con `inspectEmbeddedColorProfile()`, `PreviewExtractor`) con soglia `MIN_PREVIEW_LONG_EDGE = 800`.
  - `core/exif`: `ExifSanitizer` (troncamento `NUL`, pulizia caratteri di controllo Viltrox/Fujifilm, formattazione pill EXIF e dimensioni file).
  - `core/histogram`: `HistogramEngine` con formula intera Rec.709 e normalizzazione anti-spike sui bin interni `1..254`.
  - `core/xmp`: `XmpCodec` non distruttivo (comment-safe) per lettura/aggiornamento `xmp:Rating` e `digiKam:PickLabel` preservando verbatim `crs:*`, `darktable:*` e tag preesistenti.
  - `core/culling`: `CollisionResolver` (lookup case-insensitive per SD FAT32/exFAT, `SkipIdentical` / `_1.._9999` / guardia stessa directory), `TargetSyncState`/`TargetAssetStatus`, `TargetBackupMatcher` (verifica reale su Target per nome + byte size e suffissi anti-collisione) e `UndoManager` thread-safe LIFO a 30 livelli (inclusi `DirectPickAndCopy`, `RemovedFromTarget`, e `relativeParent` su `Trashed`/`MovedToSelected`).
- **`:app`** (Android Application — Jetpack Compose Material 3 Dark):
  - `minSdk = 31`, `targetSdk = 35`, `compileSdk = 35`, `android:largeHeap="true"`.
  - Namespace: `io.github.newtonh725.irismobile`.
  - Dipende da `project(":core-photo")`.
  - Zero NDK/C++, zero permessi `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`.
  - `storage/`: backend ibrido `PosixStorageBackend` (scansione ricorsiva con protezione cicli symlink, esclusione directory nascoste e cartella Target attiva) + fallback trasparente `SafStorageBackend` (scansione ricorsiva SAF, `resolveSubdirPath`, cache `subDirCache`, copia verificata e prevenzione duplicati `.xmp`), `AndroidPhotoStorage` con Fast-Open in 2 fasi (lista immediata + idratazione XMP parallela), persistenza preferenze unificata `ConfigRepository` (`DataStore<Preferences>`), esecutore culling `AndroidCullingExecutor` (scrittura atomica `.tmp`/`.iris_tmp` + `fsync` + `renameTo` nella sottocartella reale dell'asset, cestino reversibile `.iris_trash/` verificato anche su SAF, copia diretta verificata in Target + guardia `SameDirectoryBlocked` POSIX/SAF + sync `.xmp` + rimozione sicura `removeTargetRefsVerified`, `Selezionate/` singolo & batch ottimizzato) e coda asincrona serializzata `TargetSyncQueue` (coalescenza XMP con segnalazione errori + copia diretta cancellabile con pulizia orfani).
  - `decoder/`: `AndroidImageDecoder` (zero-demosaic + decodifica subsampled via `FileDescriptor`, tracciamento `alreadyOriented` anti-doppia rotazione EXIF, rilevazione `TAG_COLOR_SPACE` + `APP2 ICC`, cancellazione cooperativa `isCancelled`, backfill completo EXIF lazy, `SHARED_THUMB_DECODE_EDGE = 320`, cap `4096 px` / `80 MB` `ARGB_8888`) + `ImageCacheManager` (doppia `LruCache` 25%/10% heap con guardia dimensione item, `requestEpoch` anti-stale, deduplicazione in-flight `CompletableDeferred`, prefetch parallelo con debounce `30 ms`, emissione `decodeErrors`, soglia spinner `120 ms`).
  - `ui/`: tema scuro Iris (`IrisTheme`), `ui/adaptive/` (`IrisLayoutProfile` `sw600dp` + `LocalIrisLayout`), dispatcher `IrisMainScreen` (con focus tastiera automatico e Drag & Drop in `MainActivity`) con `IrisScreenCallbacks` e due layout dedicati nello stesso APK (`ui/screen/tablet/TabletMainScreen` con bottoni flottanti `<`/`>`, `FilterMenuButton` con etichetta attiva e anti-collisione `< 760dp`, e `ui/screen/phone/PhoneMainScreen` + `PhoneTopBar` + `PhoneCullingBar` con accesso EXIF anche in landscape), `IrisViewModel` (aggiornamenti O(1) di `FilterCounts`, timer fullscreen indipendenti `2s` overlay / `5s` TopBar, copia diretta su Pick, preferenza `phoneGridColumns` 2–5), canvas GPU `IrisCanvas` (preservazione zoom/pan al resize, 3 livelli `FilterQuality`), `IrisZoomBar` (disabilitazione su estremi Fit/max), `IrisGridView` (`ContentScale.Fit` + menu contestuale long-press per culling touch) e `IrisFilmstrip` (`ContentScale.Fit` + bordo attivo esterno), `ThumbCullingRail`, `ExifCullingPill` (EXIF compatto su tutti i form factor), `FilterAndBatchMenus`, modalità **Quick Cull (`Q`)**, `KeyboardShortcutHandler` (`Shift+Canc`, `Q`, `Shift+A`, `?` layout-indipendente, blocco con dialoghi update), `compose_stability.conf` per i modelli `:core-photo`.
  - `updater/`: `GitHubUpdater` (check GitHub Releases API, parser SemVer, download streaming 64 KB, verifica SHA-256 obbligatoria con eliminazione su mismatch) + `ApkInstaller` (controllo `canRequestPackageInstalls` + `FileProvider` `cache/updates/`).
  - `res/`: icona Adaptive Android ereditata da **RAW Manager (Android)** (`ic_launcher_background` `#181818`, `ic_launcher_foreground` glifo diaframma a 6 lamelle `0xf612` `#FFC107` centrato in safe zone `64.8dp / 108dp`, `ic_launcher_monochrome` Material You, più fallback raster `mipmap-*dpi/ic_launcher*.png`) e icona filtro `ic_funnel_symbolic`.

## Invarianti & Vincoli
1. **Zero import `android.*` / `androidx.*` in `:core-photo`**: verificato staticamente e tramite compilazione pura `kotlin("jvm")`.
2. **Parsing difensivo**: tutti gli estrattori binari validano offset e lunghezze prima di allocare buffer (prevenzione OOM su file corrotti o troncati) e non propagano eccezioni non gestite.
3. **Sicurezza microSD / SAF & limiti Canvas**:
   - `FolderScanner` ignora i file nascosti/AppleDouble (`.*`, es. `._DSC0001.JPG`, `.trashed-*`) presenti su schede SD exFAT/FAT32.
   - `PosixStorageBackend.resolveTreeUri` verifica la leggibilità effettiva di un file campione prima di attivare POSIX, ripiegando su `SafStorageBackend` su volumi rimovibili con restrizioni FUSE/SELinux.
   - Tutte le bitmap full-res vengono limitate a `4096 px` sul lato lungo e `<= 80 MB` in `ARGB_8888` per evitare `RecordingCanvas: trying to draw too large bitmap` e limiti `GL_MAX_TEXTURE_SIZE`.
4. **Priorità estrazione preview**:
   1. `JPG/PNG/WebP` diretto per `RAW_PLUS_JPG` e `JPG_ONLY`.
   2. `RafFastPath` per `.raf`.
   3. `Cr3PreviewExtractor` per `.cr3`.
   4. `TiffPreviewExtractor` per tutti gli altri RAW (IFD0, IFD1, SubIFDs, ExifIFD).
   5. `PreviewResult.RequiresPlatformFallback` se nessun JPEG `>= 800 px` è presente.
