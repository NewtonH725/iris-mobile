# Direttiva: Dualismo UI Adattivo (Smartphone & Tablet)

## Obiettivo
Garantire che **Iris Mobile** offra un'esperienza professionale, minimale e gesture-first sia su smartphone (es. Google Pixel 9) sia su tablet (es. Galaxy Tab S10 Ultra) all'interno di un **unico APK**, condividendo un layout Single View unificato e adattando dinamicamente i dettagli strutturali alle dimensioni della finestra corrente.

## Regola di Classificazione (`sw600dp`)
Definita in `ui/adaptive/IrisLayoutProfile.kt` (Kotlin puro, testata in `IrisLayoutProfileTest.kt`):
- `PHONE`: `min(widthDp, heightDp) < 600f` (smartphone in portrait/landscape, tablet in split-screen stretto).
- `TABLET`: `min(widthDp, heightDp) >= 600f` (tablet in portrait/landscape, foldable aperti).
- `isLandscape`: `widthDp > heightDp`.
- `useExifSidebar`: `isTablet && widthDp >= 840f` (sidebar EXIF fissa da `320.dp` a tutta altezza con divisore verticale sinistro e clearance superiore animato; altrimenti `ExifBottomSheet` con `sheetMaxWidth = 460.dp`).
- `showGridSizeSlider`: `isTablet` (slider continuo su tutti i tablet `>= 600dp`; chip colonne `2..5` in menu `⋮` su smartphone).
- `isPhoneLandscape`: `isPhone && isLandscape` (riduce altezza Filmstrip a `56.dp` per preservare lo spazio foto).

`IrisMainScreen` calcola `IrisLayoutProfile.resolve(maxWidth.value, maxHeight.value)` in un `BoxWithConstraints` radice e lo espone tramite `LocalIrisLayout`, mantenendo `IrisCanvasController` sollevato così che zoom e pan sopravvivano a rotazioni, resize e cambi di postura.

## Architettura Unificata & Differenze Intenzionali
- **Design System "Iris Darkroom" (`ui/theme/IrisTheme.kt`, `ui/components/IrisDesignAtoms.kt`)**:
  - `IrisColors`, `IrisShapes` (`6/10/16/20/28.dp`), `IrisTypography` con `IrisTextStyles.TABULAR_NUMS` (`tnum`) per contatori, zoom ed EXIF.
  - Componenti atomici unificati: `IrisFormatBadge`, `IrisStatusBadges` (icone vettoriali `Icons.Rounded.Check` verde per Pick, `Close` rosso per Scarta, `CloudDone` ciano `#38BDF8` per Target copiato), `IrisStarRatingBadge` (`★N` compatto su phone) e `Modifier.irisCardOutline` (bordo selezione senza rimpicciolimento card).
- **Top Bar Minimale Unificata (`ui/screen/IrisTopBar.kt`)**: una sola riga sottile traslucida con gradiente scuro (`#121212` `80% -> 0%`):
  - Sinistra: `Apri cartella`, nome file (o `folderTitle` in Griglia, con prefisso `relativeParent/` su Tablet) troncato + contatore fisso `tnum` non troncabile (`· 12 / 340`), `IrisFormatBadge`, pillola zoom e badge `Quick` (`>= 44.dp` hit-box).
  - Destra: slider griglia (in Griglia su tutto `isTablet`), `Annulla` rapido (Tablet se `canUndo`), `EXIF (I)` rapido (Tablet), toggle `Griglia / Singola (G)`, `Filtra` (pillola con etichetta su Tablet, icona su Phone), menu overflow `⋮` snellito + `SettingsDialog`.
- **Workspace Condiviso (`ui/screen/IrisWorkspace.kt`)**:
  - `IrisPhotoPager` a pieno schermo con **Culling Gesture-First** (Swipe Up = Pick, Swipe Down = Scarta in modalità `Fit`, con badge animato `700 ms`) e `IrisCanvas` (handoff 1:1 orizzontale e ai bordi zoom).
  - `FloatingCullingDock` unico condiviso: pillola compatta a riposo, espansione orizzontale con i 5 controlli vitali + striscia stelle `0..5` (auto-compattazione sotto `380.dp`, ancoraggio stabile a destra su Tablet, centratura su Phone espanso) e singolo `WindowInsets.safeDrawing` orizzontale+inferiore.
  - Micro-pillola EXIF rapida in basso a sinistra in Vista Singola quando il pannello EXIF è chiuso; `IrisFilmstrip` **aperta di default** (`72.dp` Phone, `56.dp` Phone Landscape, `104.dp` Tablet, auto-nascosta su file singolo) con maniglia integrata.
  - `IrisGridView`: `WindowInsets.safeDrawing` dinamici, **tap singolo** su Phone per aprire subito la Vista Singola (`longPress` per menu culling), selezione + doppio tap su Tablet.
- **Uniche differenze `PHONE` vs `TABLET`**:
  - Pannello EXIF & Istogramma: sidebar 2-pane da `320.dp` con `useExifSidebar == true` (`>= 840dp`), `ExifBottomSheet` sotto gli `840dp`.
  - Altezza Filmstrip: `72.dp` (`PHONE`) vs `104.dp` (`TABLET`).
  - Controlli dimensione Griglia: slider in Top Bar (`>= 840dp`) vs opzioni nel menu `⋮` (`< 840dp`).
  - Frecce flottanti `<` / `>` in Vista Singola su Tablet per navigazione rapida mouse/stilo.

## Mappa dei File
- **Core Adattivo**: `ui/adaptive/IrisLayoutProfile.kt`, `ui/adaptive/LocalIrisLayout.kt`
- **Shell & Condivisi**: `ui/screen/IrisMainScreen.kt`, `ui/screen/IrisTopBar.kt`, `ui/screen/IrisWorkspace.kt`, `ui/screen/IrisScreenCallbacks.kt`, `ui/screen/SharedTopBarParts.kt`
- **Form Factor**: `ui/screen/tablet/TabletMainScreen.kt`, `ui/screen/phone/PhoneMainScreen.kt`, `ui/screen/phone/PhoneLayoutMetrics.kt`
- **Componenti Condivisi**: `ui/components/FloatingCullingDock.kt`, `ui/components/IrisFilmstrip.kt`, `ui/components/IrisGridView.kt`, `ui/components/FilterAndBatchMenus.kt`

## Checklist Obbligatoria per Nuove Feature UI
1. Implementare il supporto in `IrisWorkspace` / `IrisTopBar` / `OverflowMenuButton` verificando entrambi i profili `PHONE` e `TABLET`.
2. Rispettare i target touch minimi (`>= 44.dp`, `>= 48.dp` per controlli primari) e verificare che `FloatingCullingDock` non si sovrapponga a `IrisFilmstrip` o `Snackbar`.
3. Eseguire `python3 execution/verify_android_build.py` (incluso `IrisLayoutProfileTest` e `AppSanityTest`).
4. Eseguire la verifica visiva su emulatore per entrambi i form factor.

## Procedura di Verifica su Emulatore (Solo `adb`)
1. Avviare l'emulatore AVD (es. `Medium_Phone_API_37.0`) e installare l'APK debug.
2. Concedere accesso storage senza dialog:
   `adb shell appops set io.github.newtonh725.irismobile MANAGE_EXTERNAL_STORAGE allow`
3. Catturare schermate smartphone (portrait & landscape via `adb shell settings put system user_rotation 1`) con:
   `adb exec-out screencap -p > .tmp/screens/<nome>.png`
   e usare `adb shell uiautomator dump /sdcard/ui.xml` per localizzare i pulsanti.
4. Simulare tablet (es. Galaxy Tab S10 Ultra) live con l'app aperta:
   `adb shell wm size 1848x2960 && adb shell wm density 340`
   Catturare Single View (dock compatto/espanso + striscia stelle + filmstrip aperta/chiusa), Grid View e sidebar EXIF 2-pane, verificando il cambio live senza crash (`adb logcat -d -b crash`).
5. Ripristinare sempre il display:
   `adb shell wm size reset && adb shell wm density reset`

## Casi Limite
- **Split-screen & Foldable**: la classificazione usa le dimensioni della finestra corrente, non quelle fisiche del display; l'app passa automaticamente al profilo `PHONE` o nasconde la sidebar EXIF sotto gli `840dp`.
- **Fullscreen & Modalità Valutativa**: in `evaluationMode == false` (default) `FloatingCullingDock` e `FilterMenuButton` restano nascosti e nessun file `.xmp` viene generato; se la Filmstrip è chiusa o nascosta in Single View, sul margine superiore compare il badge verde `Backup` per le foto già copiate in Target.
- **Rotazione**: `MainActivity` dichiara `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|..."` quindi Compose ricompone in tempo reale preservando stato e zoom.
