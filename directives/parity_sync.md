# Direttiva: Sync di Parità Iris Desktop → Iris Mobile

## Stato Sincronizzazione
- **Data audit & sync**: `2026-12-11`
- **Repository sorgente**: `NewtonH725/iris`
- **Tag sincronizzato**: `v1.6.0` (commit `23da2e85c30ce2307c7716e029a932d35e8b7b61`)
- **Delta esaminato**: Audit completo codebase + changelog release `v1.4.0` → `v1.4.1` → `v1.5.0` → `v1.5.1` → `v1.6.0`

## Funzionalità, Fix e Miglioramenti Portati / Allineati

### 1. `:core-photo` (Pure Kotlin JVM — KMP-ready)
- **Scansione ricorsiva & isolamento per sottocartella (`v1.6.0`)**:
  - `PhotoFileEntry.relativeParent` e `PhotoAsset.relativeParent` per tracciare il percorso relativo della sottocartella.
  - `FolderScanner.scan()` isola il raggruppamento `RAW + JPG + XMP` per coppia `(relativeParent, stem)` senza fondere file con lo stesso stem in sottocartelle diverse.
  - ID univoci monotonici `AtomicLong` al posto di `fnv1a64(stem)` per evitare collisioni tra sottocartelle diverse o risincronizzazioni.
  - `FolderScanner.compareAssets()` ordina `NATURAL_NAME` per `(relativeParent, stem)` e `MODIFIED_TIME` per `(modifiedTsSeconds, relativeParent, stem)`.
- **Estrattori RAW & Colore**:
  - `TiffPreviewExtractor`: aggiunto supporto al tipo TIFF `13` (`IFD`, 4 byte) per attraversare correttamente i `SubIFDs` (`0x014A`) in DNG/RAW, prefetch header iniziale in **1 lettura da 64 KB**, selezione Dual-Tier (`PreviewTier.THUMBNAIL >= 320 px` vs `PreviewTier.FULL >= 800 px`) e `RawPreviewIndex` riutilizzabile via `cachedIndex`.
  - `RafFastPath` e `Cr3PreviewExtractor`: allineati a `PreviewTier` (`THMB >= 320 px` vs `PRVW >= 800 px` per CR3) e bypass tramite `cachedIndex`.
  - `JpegHeaderInspector.inspectEmbeddedColorProfile()`: distingue assenza di chunk `APP2 ICC_PROFILE` (`null`) da profilo `sRGB` esplicito, consentendo il fallback al tag EXIF `ColorSpace`.
- **Chiave Cache Deterministica**: `ThumbCacheKey` (SHA-256 esadecimale da URI/percorso normalizzato, byte size e timestamp modifica).
- **Culling, Collisioni, XMP & Thread-Safety**:
  - `CollisionResolver`: lookup case-insensitive dei file di destinazione contro sovrascritture silenziose su schede SD FAT32/exFAT.
  - `UndoManager`: sincronizzazione thread-safe con lock interno su tutte le operazioni (`push`, `pop`, `peek`, `clear`, `size`, `canUndo`).
  - `UndoAction.Trashed` & `UndoAction.MovedToSelected`: aggiunto `relativeParent` per ripristino esatto nelle sottocartelle SAF.
  - `XmpCodec`: rimosso `!!` su regex group e filtrati i commenti XML (`<!--...-->`) prima del parsing.

### 2. `:app` — Storage, Coda I/O, Decoder & Cache
- **Scansione ricorsiva POSIX/SAF & esclusione cartella Target (`v1.6.0`)**:
  - `PosixStorageBackend.listDirectoryEntries(recursive = true, excludedDir)` attraversa le sottocartelle non nascoste, previene cicli symlink (saltando directory symlink come su Desktop) ed esclude l'eventuale sottocartella Target attiva.
  - `SafStorageBackend.listTreeEntries(recursive = true, excludedDocId, excludedSubDirName)` attraversa iterativamente le sottocartelle SAF tramite singola `ContentResolver.query()` su `DocumentsContract.buildChildDocumentsUriUsingTree` con sole 4 colonne (`ID`, `DISPLAY_NAME`, `SIZE`, `LAST_MODIFIED`, oltre a MIME fallback interno) popolando `relativeParent` e `subDirCache`; in `AndroidPhotoStorage`/`IrisViewModel` l'idratazione `.xmp` avviene in background a batch reattivi da 50 asset senza bloccare il primo frame.
  - `AndroidPhotoStorage.openTree(..., selectedTargetUri)` esclude automaticamente `Selezionate/` (con sentinella locale) o la cartella Target personalizzata se interna alla cartella sorgente.
- **Integrità File, Sidecar & Coda (`v1.5.0` hardening)**:
  - `AndroidCullingExecutor`: scrittura `.xmp` e raccolta file sincronizzati nella reale sottocartella dell'asset (`relativeParent`) anziché sempre in root; guardia `SameDirectoryBlocked` corretta anche su SAF tramite ID canonico `authority|docId`; `syncXmpInTarget` non ricrea directory Target eliminate; rollback XMP Target solo se appena creato; tracciamento `FileRef` anche su `SkipIdentical` nei batch; copia/ripristino SAF `.iris_trash/` verificata per dimensione byte e con controllo collisioni in restore; prevenzione duplicati `.xmp` su SAF in `writeOrCreateDocumentInParent`.
  - `TargetSyncQueue`: rimozione immediata (`removeTargetRefsVerified`) in caso di cancellazione tardiva post-copia (zero file orfani in Target) e callback `onSourceXmpFailed` propagata via Snackbar.
- **Decoder, EXIF & Cache Predittiva**:
  - Fix doppia rotazione EXIF in `AndroidImageDecoder`: `ImageDecoder.decodeBitmap` (`alreadyOriented = true`) non viene più ruotato una seconda volta da `applyExifOrientation`.
  - Supporto completo tag `ExifInterface.TAG_COLOR_SPACE` (`sRGB`, `Adobe RGB`, `Uncalibrated`) con override da `APP2 ICC_PROFILE`.
  - `populateHistogramAndExtendedExif`: backfill completo di tutti i campi EXIF mancanti (`cameraModel`, `lensModel`, `focalLengthMm`, `focalLength35mm`, `shutterSpeed`, `aperture`, `iso`, `colorProfile`, `dateTaken`).
  - `ImageCacheManager` & `DiskThumbnailCache`: cache persistente WebP lossy q=80 (`iris_thumbs/`, `360 px` già ruotati EXIF, budget 512 MB con eviction LRU throttled), decodifica miniature `RGB_565` single-pass (`ARGB_8888` solo per Vista Singola), coda miniatura LIFO + riuso `RawPreviewIndex`, prefetch parallelo sui 2 worker di `fullDispatcher`, deduplicazione in-flight con `CompletableDeferred`, **rendering progressivo a 2 stadi** in Vista Singola (placeholder miniatura RAM/Disco + swap trasparente alla Full Preview), guardia dimensione massima prima di `LruCache.put`, e pulizia `_currentPhoto` + evento `decodeErrors` su fallimento decodifica.

### 3. `:app` — ViewModel, Canvas, UI Adattiva, Scorciatoie & Guida
- **Fullscreen 2s vs 5s & Interazioni**:
  - Corretto `showTopBar` su `TabletMainScreen` e `PhoneMainScreen`: `topBarVisibleInFullscreen` resta indipendente dal timer `2s` di `overlaysVisible`, rendendo operativo il timer `5s` quando `autoHideTopBarFullscreen` è attivo; aggiunta zona hover/tap sul bordo superiore e `onUserInteraction()` su tutti i controlli (culling, zoom, pinch/pan/scroll).
  - Tap singolo in fullscreen attivo anche da zoommati (`!isFitMode`) e handle di ripristino in Griglia fullscreen.
- **Canvas & Zoom Bar**:
  - `IrisCanvas`: preservato zoom/pan custom durante il resize del viewport (es. apertura pannello EXIF / Filmstrip); rendering a 3 fasce (`High` ≤ 100%, `Medium` ≤ 200%, `None` > 200%).
  - `IrisZoomBar`: stati disabilitati coerenti per `-` (`isFitMode`) e `+` (`>= maxZoom`), più disponibilità anche su Phone Landscape largo (`>= 720 dp`).
- **UI & Adattività Desktop → Android**:
  - Bottoni flottanti `<` / `>` in Vista Singola su Tablet quando `filteredAssets.size > 1`.
  - Anti-collisione `ExifCullingPill` vs `IrisZoomBar` su tablet impilando sotto `760 dp` (copre anche `840 dp` con sidebar EXIF aperta).
  - `ExifCullingPill` mostra il riepilogo EXIF compatto anche in modalità `compact`.
  - `FilterMenuButton` su Tablet mostra icona + etichetta del filtro attivo; titolo TopBar mostra `"Nessuna foto per il filtro"` su filtro vuoto; spinner centrale mostra `"Decodifica…"` / `"Scansione…"` / `"Elaborazione…"`.
  - `IrisFilmstrip` e `IrisGridView`: `ContentScale.Fit` (zero ritaglio in culling), bordo attivo giallo esterno che preserva il bordo verde/rosso interno, stelle centrate in Filmstrip, scroll automatico al rientro in Griglia.
  - `PhoneTopBar` & `PhoneMainScreen`: badge formato visibile anche in Quick Cull, pillola gialla `"Quick"` per uscire, e accesso al pannello EXIF garantito anche in **Phone Landscape** (pulsante `Info` in `ThumbCullingRightRail` + voce in `OverflowMenuButton`).
  - `IrisGridView`: **menu contestuale su pressione lunga** per culling touch/stilo diretto dalla Griglia (Pick, Scarta, Rimuovi flag, Stelle 1–5, Copia/Sposta in Selezionate, Rimuovi copia da Target, Condividi RAW, Cestino), **fling debounce `80 ms`** su miss RAW con hit immediati RAM/Disco, più preset dimensione miniature su Tablet `600–839 dp`.
  - `FilterAndBatchMenus` (`OverflowMenuButton`): Sezione 1 allineata con **"Ispeziona singolo file…"** (`Icons.Outlined.ImageSearch`) sopra `"Seleziona cartella SELEZIONATE…"` e aggiunta voce **"Pulisci cache"** (su Tablet e Phone) con indicatore dimensione `iris_thumbs/` su disco, reset cache RAM/Disco/indici + rigenerazione viewport e `Snackbar`.
  - `IrisMainScreen`, `TabletMainScreen`, `PhoneTopBar` & `KeyboardShortcutHandler` & `MainActivity`: gerarchia apertura ibrida (`Apri cartella` primario in giallo in `EmptyState` e come azione diretta nelle `TopAppBar`, `Ispeziona singolo file` come link testuale sottolineato in `EmptyState` + voce nel menu hamburger), `Ctrl+O` → **Apri cartella**, `Ctrl+Shift+O` → **Ispeziona singolo file**, focus automatico tastiera su root, blocco scorciatoie con dialoghi di aggiornamento aperti, supporto `?` layout-indipendente, e **Drag & Drop** file/cartelle su tablet/DeX.
  - `UpdateDialog`, `GuideDialog`, `ShortcutsDialog`: note rilascio selezionabili, testo progresso download live, documentazione offline aggiornata.

## Elementi Volutamente Esclusi (Specifici Desktop)
- Stack UI GTK4 / Libadwaita, CSS custom, `adw::OverlaySplitView`, `WindowControls`.
- Binding FFI C/C++ `libraw_r` e demosaic software `half_size` (sostituiti da estrattori Pure Kotlin + fallback `ImageDecoder` per vincolo 100% Pure Kotlin / 16 KB page-size).
- Cestino di sistema FreeDesktop / Windows Recycle Bin (sostituito dal cestino reversibile `.iris_trash/` compatibile POSIX/SAF).
- Packaging OS desktop: Inno Setup Windows (`iris.iss`), `winresource`, `.desktop`/MIME Ubuntu (`install_local.py`), `AttachConsole`, e CLI `--bench` / `--check-update`.
- Dimensioni finestra persistite (`window_width`, `window_height`, `is_maximized`) e cursore mouse nascosto `gdk::Cursor("none")`.

## Adattamenti UX per Android / Tablet / Phone
- **Dualismo Tablet (`sw600dp`) + Phone**: sidebar EXIF `320 dp` su tablet `>= 840 dp` vs `ExifBottomSheet` su phone/finestre strette; `PhoneCullingBar` verticale in portrait vs rail laterali in landscape.
- **Equivalenza Touch/Stilo per tutte le scorciatoie Grid/Single**: long-press su ogni card di `IrisGridView`, rail touch laterali, pillola `"Quick"` in TopBar, e frecce `<` / `>`.
- **Storage ibrido POSIX + SAF**: ogni operazione (scansione ricorsiva, esclusione Target, scrittura `.xmp`, `.iris_trash/`, copia/rimozione Target) funziona sia su memoria interna POSIX sia su lettori SD/USB-C SAF.
