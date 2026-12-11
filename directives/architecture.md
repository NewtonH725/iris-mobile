# Direttiva: Architettura di Iris Mobile

## Obiettivo
Definire e preservare l'architettura modulare di **Iris Mobile**, replicando al 100% le regole funzionali di Iris Desktop v1.4.0 mantenendo la portabilità Kotlin Multiplatform (KMP).

## Struttura Moduli
- **`:core-photo`** (`kotlin("jvm")`, zero dipendenze Android/AndroidX):
  - `core/model`: modelli immutabili (`PhotoAsset`, `AssetKind`, `PickFlag`, `CullingMetadata`, `ExifInfo`, `SortOrder`, `FilterMode`, `FileRef`).
  - `core/io`: astrazioni I/O pure (`RandomAccessSource`, `PhotoFileEntry`, `ByteArrayRandomAccessSource`) disaccoppiate da `java.io.File` / SAF `ParcelFileDescriptor`.
  - `core/scanner`: `FolderScanner` con raggruppamento `RAW+JPG+XMP` (12 estensioni RAW, 4 standard, doppio formato XMP Lightroom + Darktable) e ordinamento naturale (`BigInteger` senza overflow, tie-breaker su lunghezza).
  - `core/raw`: estrattori binari zero-demosaic (`RafFastPath`, `Cr3PreviewExtractor`, `TiffPreviewExtractor`, `JpegHeaderInspector`, `PreviewExtractor`) con soglia `MIN_PREVIEW_LONG_EDGE = 800`.
  - `core/exif`: `ExifSanitizer` (troncamento `NUL`, pulizia caratteri di controllo Viltrox/Fujifilm, formattazione pill EXIF e dimensioni file).
  - `core/histogram`: `HistogramEngine` con formula intera Rec.709 e normalizzazione anti-spike sui bin interni `1..254`.
  - `core/xmp`: `XmpCodec` non distruttivo per lettura/aggiornamento `xmp:Rating` e `digiKam:PickLabel` preservando verbatim `crs:*`, `darktable:*` e tag preesistenti.
  - `core/culling`: `CollisionResolver` (`SkipIdentical` / `_1.._9999` / guardia stessa directory), `TargetSyncState`/`TargetAssetStatus`, `TargetBackupMatcher` (verifica reale su Target per nome + byte size e suffissi anti-collisione) e `UndoManager` LIFO a 30 livelli (inclusi `DirectPickAndCopy` e `RemovedFromTarget`).
- **`:app`** (Android Application — Jetpack Compose Material 3 Dark):
  - `minSdk = 31`, `targetSdk = 35`, `compileSdk = 35`, `android:largeHeap="true"`.
  - Namespace: `io.github.newtonh725.irismobile`.
  - Dipende da `project(":core-photo")`.
  - Zero NDK/C++, zero permessi `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`.
  - `storage/`: backend ibrido `PosixStorageBackend` (accesso diretto quando `MANAGE_EXTERNAL_STORAGE` è attivo e l'URI mappa a `/storage/...`) + fallback trasparente `SafStorageBackend` (`DocumentsContract` + `FileChannel` con cache `subDirCache` e copia verificata), `AndroidPhotoStorage` con Fast-Open in 2 fasi (lista immediata + idratazione XMP parallela), persistenza preferenze unificata `ConfigRepository` (`DataStore<Preferences>`), esecutore culling `AndroidCullingExecutor` (scrittura atomica `.tmp`/`.iris_tmp` + `fsync` + `renameTo`, cestino reversibile `.iris_trash/`, copia diretta verificata in Target + sync `.xmp` + rimozione sicura `removeTargetRefsVerified`, `Selezionate/` singolo & batch ottimizzato) e coda asincrona serializzata `TargetSyncQueue` (coalescenza XMP + copia diretta cancellabile).
  - `decoder/`: `AndroidImageDecoder` (zero-demosaic + decodifica subsampled via `FileDescriptor`, cancellazione cooperativa `isCancelled`, EXIF/istogramma lazy su richiesta, `SHARED_THUMB_DECODE_EDGE = 320`, cap `4096 px` / `80 MB` `ARGB_8888`) + `ImageCacheManager` (doppia `LruCache` 25%/10% heap, `requestEpoch` anti-stale, debounce prefetch `30 ms`, riuso `fullCache` per thumbnail, soglia spinner `120 ms`).
  - `ui/`: tema scuro Iris (`IrisTheme`), `ui/adaptive/` (`IrisLayoutProfile` `sw600dp` + `LocalIrisLayout`), dispatcher `IrisMainScreen` con `IrisScreenCallbacks` e due layout dedicati nello stesso APK (`ui/screen/tablet/TabletMainScreen` e `ui/screen/phone/PhoneMainScreen` + `PhoneTopBar` + `PhoneCullingBar`), `IrisViewModel` (aggiornamenti O(1) di `FilterCounts`, copia diretta su Pick, preferenza `phoneGridColumns` 2–5), canvas GPU `IrisCanvas` (zoom/pan letti localmente da `IrisCanvasController` senza ricomporre l'albero principale), `IrisZoomBar`, `IrisGridView` (adattiva tablet / colonne fisse `compact` phone) e `IrisFilmstrip` (normale / `compact` phone), `ThumbCullingRail`, `ExifCullingPill`, `FilterAndBatchMenus` (`OverflowMenuButton` adattivo), modalità opzionale **Quick Cull (`Q`)** stile RAW Manager, `KeyboardShortcutHandler` (`Shift+Canc`, `Q`, `Shift+A`), `compose_stability.conf` per i modelli `:core-photo`.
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
