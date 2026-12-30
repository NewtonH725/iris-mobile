# Iris Mobile — Snapshot Completo Architetturale e Funzionale (`v1.6.0`)

> **Scopo del documento**: Specifica tecnica e funzionale esaustiva di **Iris Mobile v1.6.0** (`versionCode = 14`, commit `a505455`), progettata per essere fornita direttamente ad **Antigravity** sul repository **Iris (Desktop)** (`NewtonH725/iris`) affinché la versione desktop possa implementare e mantenere la parità parallela con tutte le nuove varianti introdotte su Mobile dopo il sync `v1.6.0`.

---

## 1. Identità, Versione e Contesto di Sincronizzazione

- **Applicazione**: Iris Mobile (`io.github.newtonh725.irismobile`)
- **Versione attuale**: `v1.6.0` (`versionCode = 14`, commit `a505455`)
- **Licenza**: `GPL-3.0`
- **Stack**: Kotlin (JVM puro per `:core-photo` KMP-ready + Jetpack Compose Material 3 Dark per `:app`, `minSdk = 31`, `targetSdk = 35`, Java 17, 100% Pure Kotlin senza NDK/C++).
- **Ultimo allineamento completo con Iris Desktop**: `v1.6.0` di `NewtonH725/iris` (commit desktop `23da2e85c30ce2307c7716e029a932d35e8b7b61`, importato in Iris Mobile `v1.3.0`, commit `06bfd65`).
- **Evoluzioni successive su Iris Mobile (`v1.3.1` → `v1.6.0`)**: rappresentano le **nuove varianti** da esportare sulla versione Desktop.

---

## 2. Delta Esplicito: Nuove Varianti di Iris Mobile rispetto a Iris Desktop v1.6.0

| # | Area | Comportamento in Desktop v1.6.0 / Mobile v1.3.0 | Nuova Variante in Iris Mobile v1.6.0 (da esportare) |
|---|------|-----------------------------------------------|------------------------------------------------------|
| 1 | **Workflow Backup-First (`evaluationMode = false` default)** | Culling centrato su Pick/Reject (`P`/`X`) + stelle + scrittura `.xmp` continua | Di default (`evaluationMode = false`) **niente Pick/Reject, niente stelle, nessuna lettura/scrittura `.xmp`**. L'azione primaria (`Spazio` / Swipe Up / Long-press Griglia) copia direttamente l'asset nella cartella Target; l'azione inversa (`Backspace` / Swipe Down / Long-press su card già copiata) rimuove la copia da Target. |
| 2 | **Modalità Valutativa opzionale (`evaluationMode`)** | Sempre attiva | Toggle esplicito nel menu opzioni (`Modalità valutativa`): abilita stelle `0..5`, idratazione `.xmp` in background a batch da `50`, scrittura/sync `.xmp`, `FloatingCullingDock`, `FilterMenuButton` (`Tutte`, `★ ≥ 1`, `★ ≥ 3`, `★ = 5`) e azione batch `Copia foto con ★ ≥ 3`. Disattivandola, il filtro torna a `ALL` e i sidecar `.xmp` non vengono più toccati. |
| 3 | **Dual-Tier Preview Engine + `RawPreviewIndex` + Cache WebP Disco** | Estrazione preview singola (soglia 800 px) e sola cache RAM | `PreviewTier.THUMBNAIL` (`>= 320 px`) vs `PreviewTier.FULL` (`>= 800 px`); prefetch iniziale di **64 KB** dell'header TIFF per mappare IFD0/IFD1/`SubIFDs` in `RawPreviewIndex` riutilizzabile tra Griglia e Vista Singola; cache persistente su disco `iris_thumbs/` (`WebP lossy q=80`, `360 px` già ruotati EXIF, budget `512 MB` LRU) indicizzata da `ThumbCacheKey` SHA-256; comando **Pulisci cache** con indicatore spazio su disco. |
| 4 | **Rendering Progressivo a 2 Stadi + Navigazione 1:1** | Cambio foto con attesa decode Full | Mostra istantaneamente (`0–10 ms`) la miniatura da RAM o Disco come placeholder (`isProgressivePlaceholder = true`), poi sostituisce con la Full Preview preservando zoom/pan se l'utente ha già interagito; spinner `Decodifica…` mostrato solo se non c'è placeholder e il decode supera `120 ms`. |
| 5 | **Gerarchia Apertura Ibrida** | Apri cartella / file sullo stesso piano | `Apri cartella` azione primaria gialla (`Ctrl+O`), `Riapri ultima cartella` quando disponibile, `Ispeziona singolo file…` azione secondaria (`Ctrl+Shift+O`, link testuale sottolineato in EmptyState + prima voce in `⋮`). |
| 6 | **Design System "Iris Darkroom" & UI Unificata** | Barre separate e controlli sparsi | TopBar minimale traslucida unificata (`#121212` `CC -> 66 -> 00`), `FloatingCullingDock` (compatto/espanso con `CompactStarStrip` `0..5` e auto-chiusura `3.5s`), micro-pillola EXIF rapida in basso a sinistra, `SettingsDialog` dedicato, `IrisFilmstrip` aperta di default con maniglia `20/22 dp`, badge verde `Backup` / `Backup…` in alto se Filmstrip chiusa, `GestureFeedbackBadge` (`1200 ms`), frecce `<`/`>` su schermi larghi. |
| 7 | **Grid Long-Press Toggle & Fling Debounce** | Doppio click / selezione in Griglia | Pressione lunga su card in Griglia esegue toggle diretto backup/rimozione Target; durante lo scroll veloce (fling) della Griglia, debounce `80 ms` **solo** sui miss RAW lasciando istantanei gli hit da RAM/Disco. |
| 8 | **Security & I/O Hardening** | Controlli base | Updater con allowlist host HTTPS, max `5` redirect, limiti payload, verifica SHA-256 obbligatoria e firma/package check; `TargetSyncQueue` con pulizia file orfani se una copia viene cancellata subito dopo l'avvio/completamento; guardie path canonici e `CollisionResolver` case-insensitive FAT32/exFAT. |

---

## 3. Architettura & Modello Dati (`:core-photo`)

### 3.1 Tipi ed Enum Fondamentali (`core/model/PhotoModels.kt`)
- `AssetKind`: `RAW_ONLY`, `JPG_ONLY`, `RAW_PLUS_JPG`.
- `PickFlag(xmpValue: Int)`: `NONE(0)`, `REJECTED(1)`, `PICKED(3)` (mantenuto nel modello per compatibilità XMP `digiKam:PickLabel`, ma nel flusso Backup-First non viene più esposto per Pick/Reject manuale).
- `CullingMetadata(rating: Int = 0, pick: PickFlag = PickFlag.NONE)`: `rating` sempre clampato in `0..5`.
- `PhotoAsset`:
  - `id: Long` (ID monotonico univoco `AtomicLong`)
  - `stem: String`
  - `rawRef: FileRef?`, `jpgRef: FileRef?`, `xmpRef: FileRef?`
  - `kind: AssetKind`
  - `fileSizeBytes: Long` (somma `rawRef` + `jpgRef`)
  - `modifiedTsSeconds: Long` (`max(raw, jpg)`)
  - `culling: CullingMetadata`
  - `relativeParent: String = ""` (percorso relativo normalizzato con `/` e senza `/` iniziali/finali)
  - `primaryRef(): FileRef? = rawRef ?: jpgRef`
  - `matches(filter: FilterMode)`: supporta `ALL`, `PICKED_ONLY`, `HIDE_REJECTED`, `MIN_RATING_1`, `MIN_RATING_3`, `RATING_5` (in UI attualmente esposti `ALL`, `MIN_RATING_1`, `MIN_RATING_3`, `RATING_5`).
- `ExifInfo`:
  - `cameraModel: String?`, `lensModel: String?`, `focalLengthMm: Double?`, `focalLength35mm: Int?`, `shutterSpeed: String?`, `aperture: Double?`, `iso: Int?`, `colorProfile: String = "sRGB"`, `orientation: Int = 1`, `dateTaken: String?`.
  - `formatExifPill()`: es. `"33mm  ·  f/1.4  ·  1/500s  ·  ISO 160  ·  sRGB"` (separatore doppio spazio + punto mediano + doppio spazio).
- `SortOrder`: `NATURAL_NAME`, `MODIFIED_TIME`.
- `FilterMode`: `ALL`, `PICKED_ONLY`, `HIDE_REJECTED`, `MIN_RATING_1`, `MIN_RATING_3`, `RATING_5`.
- `PreviewTier`: `THUMBNAIL`, `FULL`.
- `RawPreviewIndex`: `smallOffset: Long?`, `smallLen: Int?`, `fullOffset: Long?`, `fullLen: Int?`, `orientation: Int = 1`, `sourceLabel: String = ""`.

### 3.2 `FolderScanner` (`core/scanner/FolderScanner.kt`)
- **12 estensioni RAW supportate** (case-insensitive): `raf`, `dng`, `arw`, `nef`, `cr2`, `cr3`, `orf`, `rw2`, `pef`, `srw`, `rwl`, `3fr`.
- **4 estensioni standard** con priorità di abbinamento: `jpg` (0) > `jpeg` (1) > `png` (2) > `webp` (3).
- **File ignorati**: nomi vuoti, file/cartelle nascosti (`.*`, inclusi AppleDouble `._*` e `.trashed-*`), directory symlink (prevenzione cicli), e la cartella Target se interna alla sorgente.
- **Raggruppamento isolato per sottocartella**: chiave `(relativeParentLower, stemLower)`. File con lo stesso `stem` in sottocartelle diverse non vengono mai fusi.
- **Sidecar XMP**:
  - Priorità 1 (Lightroom / digiKam): `<stem>.xmp`.
  - Priorità 2 (Darktable): `<stem>.<ext>.xmp` (solo se `<ext>` è una delle 16 estensioni immagine supportate).
- **Ordinamento `compareAssets()`**:
  - `NATURAL_NAME`: `naturalCompare(a.relativeParent, b.relativeParent)` poi `naturalCompare(a.stem, b.stem)`.
  - `MODIFIED_TIME`: `modifiedTsSeconds` crescente, spareggio su `(relativeParent, stem)` naturale.
  - `naturalCompare`: confronta sequenze contigue di cifre ASCII numericamente **senza overflow** (`compareDigitRuns` salta gli zeri iniziali e confronta lunghezza significativa poi cifre; a parità di valore numerico vince la sequenza più corta, es. `"2"` prima di `"02"`).

### 3.3 `ThumbCacheKey` (`core/cache/ThumbCacheKey.kt`)
- Chiave cache persistente: `SHA-256` esadecimale (64 hex chars) della stringa `"$normalizedPathOrUri|$fileSizeBytes|$modifiedTsSeconds"`.
- Normalizzazione path: trim, conversione `\` → `/`, collasso `//` → `/` (URI `scheme://...` mantenuti intatti). Auto-invalida la miniatura su disco se dimensione o timestamp cambiano.

---

## 4. Motore di Decodifica RAW, Cache Multi-Livello, EXIF e Istogramma

### 4.1 Estrazione Preview Dual-Tier (`PreviewExtractor`)
Ordine di priorità deterministico:
1. `DirectStandardImage`: usa `jpgRef` per `RAW_PLUS_JPG` e `JPG_ONLY` (con fallback a `RAW_ONLY` se il JPG risulta corrotto/non decodificabile).
2. `RafFastPath` per `.raf`.
3. `Cr3PreviewExtractor` per `.cr3` (ISOBMFF: `THMB >= 320 px`, `PRVW >= 800 px`).
4. `TiffPreviewExtractor` per tutti gli altri RAW:
   - Prefetch iniziale di **64 KB** in RAM per attraversare IFD0, IFD1, `SubIFDs` (`0x014A`, incluso tipo TIFF `13` = `IFD` 4 byte) e `ExifIFD`.
   - Costruzione di `RawPreviewIndex` con offset/lunghezza della migliore preview per `THUMBNAIL` (`>= 320 px`) e `FULL` (`>= 800 px`).
   - Se `cachedIndex` è già noto e ha la slice per il tier richiesto, esegue **una singola lettura mirata** saltando il parsing IFD.
5. `RequiresPlatformFallback`: se nessun JPEG incorporato soddisfa la soglia (`>= 320 px` per `THUMBNAIL`, `>= 800 px` per `FULL`), delega al decoder di piattaforma (su Android `ImageDecoder` con `ALLOCATOR_SOFTWARE` e `MEMORY_POLICY_LOW_RAM`; su Desktop `libraw_r` / `half_size`).

### 4.2 Decoder & Limiti (`AndroidImageDecoder`)
- **Miniature**: `SHARED_THUMB_DECODE_EDGE = 360 px`, decodifica single-pass subsampled in `RGB_565` (dimezza consumo RAM).
- **Full Preview**: decodifica in `ARGB_8888`, cap sul lato lungo `MAX_FULL_DECODE_EDGE = 4096 px` e cap memoria bitmap `<= 80 MB` per evitare limiti GPU texture (`GL_MAX_TEXTURE_SIZE`).
- **Orientamento EXIF**: traccia `alreadyOriented` (se il decoder di piattaforma applica già l'EXIF orientation) per evitare doppie rotazioni.
- **Profilo colore**: legge `ExifInterface.TAG_COLOR_SPACE` (`sRGB`, `Adobe RGB`, `Uncalibrated`) con override da `JpegHeaderInspector.inspectEmbeddedColorProfile()` su chunk `APP2 ICC_PROFILE` (distinguendo assenza ICC `null` da `sRGB` esplicito).
- **Backfill EXIF lazy**: `cameraModel`, `lensModel`, `focalLengthMm`, `focalLength35mm`, `shutterSpeed`, `aperture`, `iso`, `colorProfile`, `dateTaken`. Solo quando il pannello EXIF è aperto (o alla stabilizzazione della pagina) si calcolano istogramma ed EXIF estesi.

### 4.3 `ExifSanitizer` (`core/exif/ExifSanitizer.kt`)
- `sanitizeString` / `sanitizeBytes`: tronca al primo `NUL` (`0x00`), rimuove caratteri di controllo `< 0x20` e `0x7F` (risolve quirk Viltrox/Fujifilm), collassa whitespace multipli.
- Formattazioni:
  - Shutter speed: `< 1s` → `"1/500s"` (o `"1s"` se denom=1); `>= 1s` → `"2s"` se distanza da intero `< 0.05`, altrimenti `"1.5s"`.
  - Aperture: `"f/1.4"`, `"f/4"`.
  - Focale: `"33 mm (50 mm eq.)"` se `focal35mm` è presente e diverso da `focalMm.roundToInt()`, altrimenti `"33 mm"`.
  - Dimensione file: `< 1024 B` → `"B"`, `< 1 MB` → `"KB"` (0 decimali), `>= 1 MB` → `"MB"` (1 decimale).

### 4.4 Cache Multi-Livello (`ImageCacheManager` & `DiskThumbnailCache`)
- **RAM Full LRU**: 25% dell'heap massimo, clampato in `[48 MB, 256 MB]`.
- **RAM Thumb LRU**: 10% dell'heap massimo, clampato in `[16 MB, 64 MB]`.
- **Disk Cache (`iris_thumbs/`)**:
  - Formato `WebP lossy q=80`, `360 px` **già ruotati EXIF** (nessuna rotazione a runtime in lettura).
  - Budget massimo `512 MB`.
  - Scrittura atomica `.tmp` + `renameTo`.
  - Eviction LRU throttled: ogni `50` scritture, se supera `512 MB`, elimina i file meno recenti fino all'`85%` del budget (`435.2 MB`). Ripulisce eventuali `.tmp` orfani più vecchi di `60s`.
  - `clearAll()`: svuota RAM + disco + `RawPreviewIndex`, incrementa `cacheGeneration` per rigenerare la viewport e notifica i MB liberati.
- **Concorrenza e Priorità**:
  - `fullDispatcher`: `2` worker paralleli.
  - `thumbDispatcher`: `2` worker paralleli con **coda LIFO** (le miniature visibili in fondo allo scroll vengono servite per prime; le richieste di epoch precedenti vengono scartate).
  - `diskWriteDispatcher`: `1` worker serializzato.
  - Deduplicazione in-flight con `CompletableDeferred<DecodedPhoto?>`.
  - **Prefetch predittivo**: dopo `10 ms` dalla selezione, pre-decodifica in parallelo `currentIndex + 1` e `currentIndex - 1`.
  - **Soglia spinner**: `isDecodingSlow` diventa `true` solo se la decodifica supera `120 ms` e non è disponibile un placeholder progressivo.

### 4.5 `HistogramEngine` (`core/histogram/HistogramEngine.kt`)
- Campionamento adattivo a ~`150.000` pixel: `step = (totalPixels / 150_000).coerceAtLeast(1)`.
- Formula intera Rec.709: `y = ((54 * r + 183 * g + 19 * b + 128) ushr 8).coerceIn(0, 255)`.
- Normalizzazione anti-spike: calcola il picco sui **bin interni `1..254`** per evitare che clipping a `0` o `255` schiacci il resto del grafico; fallback su `0..255` solo se tutti i bin interni sono `0`.

---

## 5. Flusso Backup-First, Target Sync & Modalità Valutativa

### 5.1 Stati di Sincronizzazione (`CullingModels.kt`)
- `TargetSyncState`: `NOT_COPIED`, `QUEUED`, `COPYING`, `COPIED`, `ERROR`.
- `TargetAssetStatus(state, targetRefs, errorMessage)`:
  - `isBackedUp = (state == COPIED)`
  - `isPending = (state == QUEUED || state == COPYING)`

### 5.2 Regole Target & Esclusione Scansione
- La cartella Target può essere:
  1. Non impostata (`null`, label `"Scegli Target…"`): alla prima azione di backup apre il folder picker e accoda automaticamente l'asset al ritorno.
  2. Cartella locale `Selezionate/` nella cartella sorgente (sentinella `"__LOCAL_SELEZIONATE__"`, label `"Selezionate (cartella corrente)"`).
  3. Cartella esterna scelta dall'utente.
- Se la cartella Target risiede dentro la cartella sorgente, viene **automaticamente esclusa** dalla scansione ricorsiva.
- All'apertura di una cartella o al cambio Target, `TargetBackupMatcher.matchAssetsAgainstTarget()` scansiona i file in Target e marca `COPIED` tutti gli asset già presenti per **nome esatto** (o con suffisso `_1.._9999`) e **byte size identica** (includendo eventuale JPG e `.xmp` associato).

### 5.3 `CollisionResolver` (`core/culling/CollisionResolver.kt`)
- Confronto nomi **case-insensitive** (sicuro per FAT32/exFAT).
- Se `normalizeDirId(sourceDirId) == normalizeDirId(destDirId)` → `SameDirectoryBlocked`.
- Se il file non esiste in Target → `UseTargetName(sourceFileName)`.
- Se esiste con **stessa dimensione in byte** → `SkipIdentical` (il matcher/batch lo traccia comunque come `COPIED` senza riscriverlo).
- Se esiste con **dimensione diversa** → prova `<stem>_1.<ext>` fino a `<stem>_9999.<ext>`; se tutti occupati con dimensioni diverse → `Exhausted`.

### 5.4 `TargetSyncQueue` (`storage/TargetSyncQueue.kt`)
- Coda asincrona serializzata (`Dispatchers.IO.limitedParallelism(1)`) con **priorità fissa**:
  1. `generalTasks` (rimozione da Target, spostamento in `.iris_trash/`, operazioni Undo su file).
  2. `pendingXmpByAssetId` (scritture `.xmp` **coalescenti per `assetId`**: se l'utente cambia rating rapidamente più volte, viene eseguita solo l'ultima versione; aggiorna anche la copia `.xmp` in Target se l'asset è già `COPIED`, senza ricreare la cartella Target se eliminata).
  3. `pendingCopyQueue` (copie dirette in Target).
- **Cancellazione sicura**: `cancelPendingOrRunningCopy(assetId)` rimuove dalla coda o cancella il `Job` attivo; se la copia era appena terminata prima della notifica, `TargetSyncQueue` elimina immediatamente i file già creati in Target (zero file orfani).
- **Retry**: `retryFailedTargetCopies()` riaccoda tutti gli asset in stato `ERROR`.

### 5.5 Comportamento `evaluationMode = false` (Default) vs `evaluationMode = true`
| Aspetto | `evaluationMode = false` (Default Backup-First) | `evaluationMode = true` (Modalità Valutativa) |
|---------|--------------------------------------------------|----------------------------------------------|
| **Lettura `.xmp` all'apertura** | Differita (`pendingXmpHydration = true`), non legge i sidecar | Idratazione immediata in background a batch da `50` asset |
| **Scrittura `.xmp`** | Mai generati o modificati (né in sorgente né in Target) | Generati/aggiornati atomicamente (`.tmp` + `fsync` + `renameTo`) ad ogni cambio stelle e copiati in Target |
| **Tasti `0..5`** | Disabilitati | Assegnano rating `0..5` (ripeterlo lo azzera a `0`) |
| **`FloatingCullingDock`** | Nascosto | Visibile in basso a destra (o centrato su schermi stretti quando espanso) |
| **`FilterMenuButton`** | Nascosto | Visibile (`Tutte`, `★ ≥ 1`, `★ ≥ 3`, `★ = 5`) |
| **Stelle su card Griglia/Filmstrip** | Nascoste | Visibili |
| **Batch `Copia foto con ★ ≥ 3`** | Nascosto nel sottomenu Target | Visibile ed eseguibile |
| **Disattivazione runtime** | — | Resetta `filterMode` a `FilterMode.ALL` |

### 5.6 `XmpCodec` (`core/xmp/XmpCodec.kt`)
- Non distruttivo: preserva verbatim tutti i tag esistenti (`crs:*`, `darktable:*`, ecc.).
- Ignora i commenti XML (`<!-- ... -->`) prima del parsing; limite sicurezza `MAX_XMP_CHARS = 2 MB`.
- Legge/aggiorna `xmp:Rating` e `digiKam:PickLabel` (sia come elementi `<tag>val</tag>` che come attributi `tag="val"`, gestendo anche self-closing `<tag/>` e dichiarando `xmlns:xmp` / `xmlns:digiKam` su `<rdf:Description>` se assenti).
- Se assente, crea pacchetto minimale `x:xmptk="Iris"`.

---

## 6. Cestino `.iris_trash/`, Operazioni `Selezionate/` & Undo a 30 Livelli

### 6.1 `UndoManager` (`core/culling/UndoManager.kt`)
Stack LIFO thread-safe a **30 livelli** con 6 tipi di azione (`UndoAction`):
1. `MetadataChange(assetId, stem, previous, updated)`: ripristina rating/pick precedente e riscrive `.xmp`.
2. `Trashed(assetId, stem, movedRefs, relativeParent)`: ripristina i file da `.iris_trash/` nella loro `relativeParent` originale (con controllo collisioni) e reinserisce l'asset nelle liste ordinate.
3. `CopiedToSelected(assetId, stem, copiedRefs)`: rimuove i file copiati in `Selezionate/` / Target e azzera lo stato Target.
4. `MovedToSelected(assetId, stem, movedRefs, relativeParent)`: risposa i file da Target alla cartella sorgente (`relativeParent`) e ripristina l'asset nelle liste.
5. `DirectPickAndCopy(assetId, stem, previousMeta, updatedMeta, copiedRefs)`: ripristina metadata + cancella/rimuove i file copiati in Target.
6. `RemovedFromTarget(assetId, stem, removedRefs)`: riaccoda la copia dell'asset in Target (se sorgente e Target sono ancora disponibili).

### 6.2 Cestino `.iris_trash/` & `Selezionate/`
- **Cestino (`Canc`)**: sposta RAW + JPG + XMP in `.iris_trash/` dentro la cartella sorgente (operazione reversibile con `Ctrl+Z` o Snackbar `Annulla`).
- **Svuota cestino**: ispeziona conteggio file e byte totali (`TrashStats`), chiede conferma esplicita in `AlertDialog` prima dell'eliminazione definitiva.
- **Copia/Sposta manuale**: `Copia corrente` (`Shift+C`), `Sposta corrente` (`Shift+M`), `Copia foto con ★ ≥ 3` (solo `evaluationMode`), `Condividi RAW`.
- **Copia anche JPG abbinato (`copyIncludeJpg`)**: se `true` (default) e l'asset è `RAW_PLUS_JPG`, copia/sposta sia RAW che JPG; altrimenti solo il RAW.

---

## 7. UI, Design System "Iris Darkroom", Canvas, Griglia, Filmstrip, EXIF e Dialoghi

### 7.1 Palette "Iris Darkroom" (`ui/theme/IrisTheme.kt`)
- **Superfici**:
  - `CanvasBg = #121212`
  - `SurfacePanel = #18181A`
  - `SurfaceCard = #1E1E22`
  - `SurfaceControl = #28282E`
  - `HistogramBg = #141416`
- **Vetro & Scrim**:
  - `OverlayGlass = #E01C1C1E`, `OverlayGlassDense = #F01C1C1E`
  - `ScrimTopStart = #CC121212`, `ScrimTopMid = #66121212`, `ScrimBadge = #D9121212`
- **Accenti & Semantici**:
  - `AccentYellow = #FFC107`, `AccentHover = #FFB300`, `OnAccent = #121212`
  - `PickedGreen = #22C55E`, `PickedText = #052E16`, `FeedbackPickedBg = #EE112D1E`
  - `TargetCyan = #38BDF8`
  - `RejectedRed = #EF4444`
- **Badge Formato (`IrisFormatBadge`)**:
  - `RAW+JPG`: testo `#93C5FD`, bg `#E6172554`, bordo `#6660A5FA`
  - `RAW`: testo `#FCD34D`, bg `#E63B2A06`, bordo `#66FBBF24`
  - `JPG`: testo `#86EFAC`, bg `#E60E321E`, bordo `#664ADE80`
- **Istogramma**: `HistRed = #EF4444@36%`, `HistGreen = #22C55E@36%`, `HistBlue = #3B82F6@36%`, `HistLuma = #FFFFFF@78%`.
- **Testo & Bordi**: `TextPrimary = #F4F4F5`, `TextSecondary = #A1A1AA`, `BorderSubtle = #FFFFFF@12%`.
- **Tipografia**: `fontFeatureSettings = "tnum"` (numeri tabulari) per contatori, zoom, stelle numeriche ed EXIF.
- **Forme (`IrisShapes`)**: `6 / 10 / 16 / 20 / 28 dp`.

### 7.2 Empty State & Top Bar (`IrisMainScreen.kt`, `IrisTopBar.kt`)
- **Empty State**:
  - Icona/logo centrato, bottone giallo primario **"Apri cartella"** (`Ctrl+O`), bottone secondario **"Riapri ultima cartella"** (se `lastOpenedFolderUri != null`), link testuale sottolineato **"Ispeziona singolo file"** (`Ctrl+Shift+O`).
- **Top Bar unificata** (una riga traslucida con gradiente verticale `#CC121212 -> #66121212 -> Transparent`):
  - **Sinistra**: icona `Apri cartella`, nome file (con prefisso `relativeParent/` su schermi grandi; in Griglia mostra `folderTitle`; se filtro vuoto mostra `"Nessuna foto per il filtro"`), contatore fisso `· pos / total` (o `pos / filtered (su total)`), `IrisFormatBadge`, pillola zoom (se zoommato in Singola, cliccabile per Fit↔100%), pillola spinner coda Target (se `targetQueuePendingCount > 0`).
  - **Destra**: slider dimensione miniature (in Griglia su schermi larghi, range `140..320 dp`), `Annulla` rapido (se `canUndo`), `EXIF (I)`, toggle `Griglia / Singola (G)`, `FilterMenuButton` (solo se `evaluationMode`), menu overflow `⋮`.

### 7.3 Canvas GPU & Navigazione 1:1 (`IrisCanvas.kt` & `IrisPhotoPager.kt`)
- **Controller per-asset**: `IrisCanvasController` mantiene fino a `7` controller isolati (`MAX_CACHED_PAGE_CONTROLLERS = 7`), preservando zoom/pan durante resize del viewport (es. apertura pannello EXIF) e durante lo swap `placeholder → Full`. Le pagine off-screen vengono resettate a `Fit` su `settledPage`.
- **Zoom & Pan**:
  - `minZoom = fitScale`, `maxZoom = max(8.0f, fitScale * 1.5f)`.
  - `1:1` pixel-accurate (`scale == 1.0f`).
  - **Loupe press-and-hold**: `160 ms` (`HOLD_ZOOM_DELAY_MS`) in modalità `Fit` entra temporaneamente a `100%` centrato sul puntatore/dito, permette pan e torna a `Fit` al rilascio.
  - **Doppio tap / `Z`**: toggle ancorato `Fit ↔ 100%`.
  - **Pinch**: snap magnetico a `100%` (`±4%`) e `Fit` (`±5%`).
  - **Rotella mouse/trackpad**: fattore `1.15x` per step centrato sul puntatore, con snap a `100%` (`±3%`) e `Fit` (`<= 1.03 * fitScale`).
  - **Qualità filtro rendering**: `FilterQuality.High` per `scale <= 1.0f`, `Medium` per `1.0f < scale <= 2.0f` (o placeholder progressivo), `FilterQuality.None` (nearest-neighbor nitido) per `scale > 2.0f`.
- **Gesture verticali di Backup (in `Fit`) & Handoff**:
  - Drag verticale in `Fit` (`abs(dy) > abs(dx) * 1.5f`, soglia `56 dp`, feedback visivo verticale max `32 dp` smorzato `0.22x`): **Swipe Up** = Backup in Target, **Swipe Down** = Rimuovi backup da Target.
  - Drag orizzontale in `Fit` o ai bordi in zoom (`tolerancePx = 2 px`, rapporto orizzontale `abs(dx) > abs(dy) * 1.25f`): passa 1:1 al pager orizzontale (`beyondViewportPageCount = 1`, `pageSpacing = 16.dp`, `snapPositionalThreshold = 0.25f`, spring non elastico).
- **Frecce `<` / `>`**: visibili ai lati in Vista Singola su schermi larghi quando `filteredAssets.size > 1` e gli overlay sono visibili.

### 7.4 `FloatingCullingDock` & `GestureFeedbackBadge` (`FloatingCullingDock.kt`)
- Visibile in Vista Singola **solo** quando `evaluationMode == true` e `showCullingPill == true`.
- **Stato compatto**: pillola circolare `48 dp` con icona stella (e numero se `rating > 0`), stato Target (`CloudDone` verde / spinner / errore), freccia espansione.
- **Stato espanso**: capsula con:
  1. Trigger selettore stelle (apre `CompactStarStrip` `0..5` sopra la capsula).
  2. Azione Target/Backup (copia se non copiato, annulla se in coda, rimuove se copiato, riprova se errore).
  3. Cestino (`Canc`).
  4. Pulsante comprimi.
- **Auto-chiusura**: collassa automaticamente dopo `3.500 ms` (`DOCK_AUTO_COLLAPSE_MS`) di inattività o al cambio foto.
- **`GestureFeedbackBadge`**: pillola centrata per `1.200 ms` (`GESTURE_FEEDBACK_MS`) su backup/rimozione (`"Copiato nella destinazione target"` in verde, `"Backup rimosso dalla destinazione target"` / `"Backup annullato"` / `"Nessun backup presente"`).

### 7.5 `IrisFilmstrip` (`IrisFilmstrip.kt`)
- **Aperta di default** (`filmstripOpen = true`), auto-nascosta se la sessione ha `<= 1` foto.
- **Altezza strip**: `104 dp` (Tablet / Desktop-like), `72 dp` (Phone portrait), `56 dp` (Phone landscape); card `116×86 dp` (Tablet) o `76×56 dp` / `64×46 dp`.
- **Maniglia integrata**: `20 dp` sopra la strip aperta (tap o swipe giù `18 dp` per chiudere); tab inferiore `22 dp` (hit-box `40 dp`) quando chiusa.
- **Card**: `ContentScale.Fit`, bordo verde `PickedGreen` se `isBackedUp` + anello esterno giallo `AccentYellow` (`2.2 dp`) se attiva (`irisCardOutline`), badge Target in alto a sx, badge formato in alto a dx, stelle in basso al centro (se `evaluationMode`).
- **Badge superiore**: quando la Filmstrip è chiusa/nascosta in Vista Singola e la foto corrente è `COPIED` o `isPending`, compare in alto al centro la pillola verde `Backup` (o `Backup…`).

### 7.6 `IrisGridView` (`IrisGridView.kt`)
- Griglia adattiva `140–320 dp` (su Tablet/Desktop) o colonne fisse `2..5` (su Phone).
- `ContentScale.Fit` in box `4:3` (`CanvasBg`).
- **Scroll automatico**: all'ingresso in Griglia scorre automaticamente sull'elemento `selectedIndex` se fuori viewport.
- **Fling Debounce**: se la griglia è in scroll veloce e la miniatura non è né in RAM né in Disco, attende fine scroll + `80 ms` (`FLING_DEBOUNCE_MS`) prima di lanciare il decode RAW.
- **Interazioni**:
  - Click su badge Target (se `COPIED`) → apre conferma rimozione copia da Target.
  - Pressione lunga su card → seleziona e fa **toggle diretto** backup/rimozione Target (`toggleGridBackupForAsset`).
  - Doppio click (o click singolo su Phone) → apre Vista Singola.

### 7.7 Pannello EXIF, Fullscreen & Menu `⋮` / `SettingsDialog`
- **Pannello EXIF (`ExifPanel.kt`)**: sidebar fissa `320 dp` su schermi `>= 840 dp` (o `ExifBottomSheet` `460 dp` sotto `840 dp`). Sezioni: `Istogramma RGB`, `Esposizione & Ottica` (Fotocamera, Obiettivo, Lunghezza focale, Tempo di scatto, Diaframma, ISO), `File & Colore` (File + Badge formato, Sottocartella se presente, Profilo colore, Risoluzione `W × H px`, Dimensione, Data scatto, Sorgente decodifica). Tutto selezionabile (`SelectionContainer`).
- **Micro-pillola EXIF**: in Vista Singola, quando la sidebar EXIF non è aperta, pillola compatta in basso a sinistra sopra la Filmstrip; un click apre il pannello EXIF.
- **Fullscreen**:
  - Timer indipendenti: `overlaysVisible` si nasconde dopo `2.000 ms` (`FULLSCREEN_OVERLAY_HIDE_MS`), mentre la TopBar si nasconde dopo `5.000 ms` (`FULLSCREEN_TOPBAR_HIDE_MS`) **solo se** `autoHideTopBarFullscreen == true`.
  - Tap singolo in Vista Singola (in qualsiasi zoom) alterna visibilità overlay/TopBar.
  - Zona superiore `24 dp` rivela la TopBar su hover/press; in Griglia fullscreen compare anche una maniglia centrale per ripristinare la TopBar.
  - `Esc`: chiude dialog → esce da fullscreen → torna in Griglia se entrato in Singola da Griglia.
- **Menu `⋮` (`OverflowMenuButton`)**:
  - **MAIN**: (Annulla su mobile se `canUndo`) → `Ispeziona singolo file…` (`Ctrl+Shift+O`), `EXIF & Istogramma` (mobile), `Apri / Condividi RAW`, `Seleziona cartella SELEZIONATE…`, `Azioni batch & Target >` → *divisore* → `Modalità valutativa` (checkbox), `Mostra Filmstrip` (`B`), `Schermo intero` (`F11`), controlli griglia (se no slider), `Ordina per nome naturale`, `Ordina per data modifica` → *divisore* → `Impostazioni & Manutenzione…`, `Guida` (`F1`), `Scorciatoie & Gesti` (`?`), `Controlla aggiornamenti`, `Informazioni su Iris`.
  - **Sottopagina `TARGET_ACTIONS`**: `Torna al menu`, `Cartella Target: <nome>`, `Usa Selezionate/ in cartella corrente`, `Chiedi Target alla prossima selezione` (se custom), `Copia anche JPG abbinato` (checkbox), `Rimuovi copia da Target` (`Shift+Canc`, se `COPIED`), `Riprova copie fallite (N)` (se `failedTargetCount > 0`), `Copia corrente` (`Shift+C`), `Sposta corrente` (`Shift+M`), `Copia foto con ★ ≥ 3` (solo se `evaluationMode`).
- **`SettingsDialog`**:
  - *Flusso Backup & Target*: `Auto-Advance dopo Backup (Shift+A)`, `Copia anche JPG abbinato`.
  - *Schermo & Aggiornamenti*: `Nascondi barra superiore in Fullscreen`, `Controlla aggiornamenti all'avvio`.
  - *Archiviazione & Manutenzione*: `Backend I/O attivo`, `Pulisci cache miniature` (con dimensione attuale `iris_thumbs/`), `Svuota cestino (.iris_trash)`.

---

## 8. Tabella Completa Scorciatoie da Tastiera & Gesti

### 8.1 Tastiera (`KeyboardShortcutHandler.kt`)
| Tasto / Combinazione | Azione | Note / Condizioni |
|----------------------|--------|-------------------|
| `Ctrl+O` | Apri cartella | Globale (anche in EmptyState) |
| `Ctrl+Shift+O` | Ispeziona singolo file | Globale (anche in EmptyState) |
| `F1` | Apri Guida | Globale |
| `?` / `Shift+/` / `Ctrl+/` | Apri Scorciatoie & Gesti | Globale, layout-indipendente (`unicodeChar == '?'`) |
| `Ctrl+Z` | Annulla (Undo 30 livelli) | — |
| `Spazio` | Backup foto corrente in Target | Sostituisce vecchio Pick |
| `Backspace` | Rimuovi backup da Target | Sostituisce vecchio Unpick/Clear |
| `0`..`5` (anche NumPad) | Imposta rating `0..5` (ripetere azzera) | Attivo **solo** se `evaluationMode == true` |
| `Canc` (`Delete`) | Sposta nel cestino `.iris_trash/` | Reversibile con `Ctrl+Z` |
| `Shift+Canc` | Richiedi rimozione copia da Target | Con dialog di conferma |
| `Shift+C` | Copia corrente in `Selezionate/` / Target | — |
| `Shift+M` | Sposta corrente in `Selezionate/` / Target | — |
| `Shift+A` | Toggle Auto-Advance dopo Backup | — |
| `←` / `PgUp` | Foto precedente | — |
| `→` / `PgDown` | Foto successiva | — |
| `Home` / `End` | Prima / Ultima foto | — |
| `G` | Toggle Griglia / Vista Singola | — |
| `Invio` (in Griglia) | Apri Vista Singola sulla foto selezionata | — |
| `B` | Toggle Filmstrip | — |
| `Z` (in Singola) | Toggle Zoom Fit ↔ 100% | — |
| `I` | Toggle Pannello EXIF & Istogramma | — |
| `Tab` | Toggle visibilità `FloatingCullingDock` | — |
| `F` / `F11` | Toggle Schermo intero | — |
| `Ctrl + +` / `Ctrl + -` (in Griglia) | Aumenta / Riduci miniature (`±24 dp`) | Su Phone regola colonne |
| `Esc` | Chiudi dialog → Esci Fullscreen → Torna a Griglia | Gerarchico |

*Nota*: tutte le scorciatoie (eccetto `Esc` su dialoghi non-update) sono bloccate quando un dialogo è aperto o `Alt` è premuto.

### 8.2 Gesti Touch & Mouse
- **Swipe Orizzontale (Fit o bordo zoom)**: cambio foto 1:1.
- **Swipe Up (in Fit)**: Backup foto in Target.
- **Swipe Down (in Fit)**: Rimuovi backup foto da Target.
- **Press-and-Hold (`160 ms`) in Fit**: Loupe `100%` con pan e ritorno a `Fit` al rilascio.
- **Doppio Tap / Click**: Toggle Fit ↔ `100%` ancorato.
- **Pinch / Rotella Mouse**: Zoom continuo con snap magnetico a `Fit` e `100%`.
- **Long-press su card Griglia**: Toggle diretto Backup / Rimozione Target.
- **Tap / Swipe su maniglia Filmstrip**: Apri / Chiudi Filmstrip.

---

## 9. Preferenze Persistite (`IrisConfig` / `ConfigRepository.kt`)

| Chiave | Tipo | Default | Vincoli / Significato |
|--------|------|---------|-----------------------|
| `exif_panel_open` | `Boolean` | `false` | Stato aperto/chiuso pannello EXIF & Istogramma |
| `filmstrip_open` | `Boolean` | `true` | Filmstrip visibile di default in Vista Singola |
| `grid_thumb_size_dp` | `Int` | `210` | Dimensione miniature Griglia (`140..320`) |
| `phone_grid_columns` | `Int` | `3` | Colonne Griglia su schermi compatti (`2..5`) |
| `check_updates_on_startup` | `Boolean` | `true` | Check release GitHub all'avvio |
| `selected_target_uri` | `String?` | `null` | URI/percorso Target o `"__LOCAL_SELEZIONATE__"` |
| `auto_hide_fullscreen_topbar` | `Boolean` | `false` | Nasconde TopBar dopo `5s` in fullscreen |
| `last_tree_uri` | `String?` | `null` | Ultima cartella aperta per bottone "Riapri" |
| `copy_include_jpg` | `Boolean` | `true` | Include JPG abbinato nelle copie/spostamenti Target |
| `auto_advance_on_pick` | `Boolean` | `false` | Avanza automaticamente dopo backup in Vista Singola |
| `evaluation_mode` | `Boolean` | `false` | Attiva stelle `0..5`, filtri rating e lettura/scrittura `.xmp` |

---

## 10. Hardening di Sicurezza & Differenze Specifiche Android vs Desktop

- **Hardening portato/applicabile anche su Desktop**:
  - `GitHubUpdater`: allowlist host HTTPS (`github.com`, `api.github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`), no userInfo negli URL, max `5` redirect validati ad ogni hop, cap payload (`1 MB` JSON API, `4 KB` `.sha256`, `200 MB` installer), verifica SHA-256 obbligatoria.
  - `XmpCodec`: `MAX_XMP_CHARS = 2 MB`, strip commenti XML prima del parsing.
  - `PosixStorageBackend`: attraversamento ricorsivo che salta directory symlink per prevenire cicli infiniti e verifica path canonici.
  - `TargetSyncQueue`: cancellazione file orfani se la copia viene annullata durante o subito dopo il completamento.
- **Elementi specifici Android da NON copiare letteralmente su Desktop** (tradurre negli equivalenti GTK4/Libadwaita/OS):
  - `SafStorageBackend` / `MANAGE_EXTERNAL_STORAGE` / `prunePersistedUriPermissions` / `ApkInstaller` (`FileProvider`, verifica certificato APK).
  - Dualismo `sw600dp` (`PhoneMainScreen` / `PhoneLayoutMetrics` / `ExifBottomSheet`): su Desktop resta la finestra ridimensionabile con `OverlaySplitView` / sidebar EXIF e slider griglia.
  - Fallback `ImageDecoder` Android 12+: su Desktop resta `libraw_r` + `half_size` quando `PreviewExtractor` restituisce `RequiresPlatformFallback`.

---

## 11. Checklist di Porting Consigliata per Iris Desktop (`NewtonH725/iris`)

1. **Introdurre `evaluation_mode` (default `false`)** nella config persistita e disaccoppiare il flusso **Backup-First** (Target copy/remove con `Spazio`/`Backspace`, nessuna lettura/scrittura `.xmp`, niente stelle/filtri rating finché non si abilita `Modalità valutativa`).
2. **Aggiungere `RemovedFromTarget` all'`UndoManager`** e la cancellazione con pulizia orfani nella coda I/O Target, più l'azione `Riprova copie fallite`.
3. **Portare il Dual-Tier Preview Engine (`PreviewTier.THUMBNAIL >= 320 px` vs `FULL >= 800 px`) + `RawPreviewIndex`** (prefetch 64 KB header TIFF + riuso offset tra Griglia e Vista Singola) + **Cache persistente su disco** (`iris_thumbs/` WebP `360 px` già ruotati, chiave SHA-256, budget `512 MB` LRU) + voce **Pulisci cache** con indicatore dimensione su disco.
4. **Implementare il Rendering Progressivo a 2 stadi** in Vista Singola (placeholder istantaneo da cache miniature → swap Full Preview con preservazione zoom/pan) e soglia spinner `> 120 ms`.
5. **Allineare la Gerarchia Apertura Ibrida**: `Apri cartella` primario (`Ctrl+O`), `Riapri ultima cartella`, `Ispeziona singolo file…` secondario (`Ctrl+Shift+O`).
6. **Allineare UI/UX "Iris Darkroom"**: `IrisFilmstrip` aperta di default con maniglia richiudibile e badge verde `Backup` in alto quando chiusa, `FloatingCullingDock` (visibile solo in `evaluation_mode`) con auto-chiusura `3.5s`, micro-pillola EXIF rapida in basso a sinistra, `GestureFeedbackBadge` (`1200 ms`), `SettingsDialog` strutturato in 3 sezioni (`Flusso Backup & Target`, `Schermo & Aggiornamenti`, `Archiviazione & Manutenzione`).
7. **Allineare le Scorciatoie**: verificare `Spazio` (Backup), `Backspace` (Rimuovi backup), `0..5` condizionali a `evaluation_mode`, `Shift+Canc` (Rimuovi copia Target), `Shift+A` (Auto-Advance), `Ctrl+Shift+O` (Singolo file), `?` layout-indipendente.
8. **Verificare i 2 timer indipendenti Fullscreen** (`2s` overlay / `5s` TopBar se `autoHideTopBarFullscreen`) e l'allowlist HTTPS + limiti payload nell'auto-updater Desktop.
