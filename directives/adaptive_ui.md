# Direttiva: Dualismo UI Adattivo (Smartphone & Tablet)

## Obiettivo
Garantire che **Iris Mobile** offra un'esperienza professionale, minimale e gesture-first sia su smartphone (es. Google Pixel 9) sia su tablet (es. Galaxy Tab S10 Ultra) all'interno di un **unico APK**, condividendo un layout Single View unificato e adattando dinamicamente i dettagli strutturali alle dimensioni della finestra corrente.

## Regola di Classificazione (`sw600dp`)
Definita in `ui/adaptive/IrisLayoutProfile.kt` (Kotlin puro, testata in `IrisLayoutProfileTest.kt`):
- `PHONE`: `min(widthDp, heightDp) < 600f` (smartphone in portrait/landscape, tablet in split-screen stretto).
- `TABLET`: `min(widthDp, heightDp) >= 600f` (tablet in portrait/landscape, foldable aperti).
- `isLandscape`: `widthDp > heightDp`.
- `useExifSidebar`: `isTablet && widthDp >= 840f` (sidebar EXIF fissa da `320.dp`; altrimenti `ExifBottomSheet`).
- `showGridSizeSlider`: `useExifSidebar` (slider continuo su tablet espanso; colonne fisse `2..5` o preset nel menu `⋮` su schermi stretti).

`IrisMainScreen` calcola `IrisLayoutProfile.resolve(maxWidth.value, maxHeight.value)` in un `BoxWithConstraints` radice e lo espone tramite `LocalIrisLayout`, mantenendo `IrisCanvasController` sollevato così che zoom e pan sopravvivano a rotazioni, resize e cambi di postura.

## Architettura Unificata & Differenze Intenzionali
- **Top Bar Minimale Unificata (`ui/screen/IrisTopBar.kt`)**: una sola riga sottile traslucida con gradiente scuro (`#121212` `72% -> 0%`):
  - Sinistra: `Apri cartella`, nome file troncato + contatore (`DSCF1042.RAF · 12 / 340`), badge formato (`RAW+JPG`/`RAW`/`JPG`) e pillola zoom solo quando zoommato.
  - Destra: slider griglia (solo in Griglia quando `showGridSizeSlider == true`), toggle `Griglia / Singola (G)`, `Filtra`, menu overflow `⋮` (con tutte le azioni secondarie e sottomenu `Azioni batch & Target`).
- **Workspace Condiviso (`ui/screen/IrisWorkspace.kt`)**:
  - `IrisPhotoPager` a pieno schermo con **Culling Gesture-First** (Swipe Up = Pick, Swipe Down = Scarta in modalità `Fit`, con badge animato `700 ms`) e `IrisCanvas` (handoff 1:1 orizzontale e ai bordi zoom).
  - `FloatingCullingDock` unico condiviso (sostituisce le vecchie `PhoneCullingBar` e `ThumbCullingRail` rimosse): pillola compatta di stato a riposo, espansione orizzontale con i 5 controlli vitali (Pick, selettore stelle compatto `0..5`, Scarta, Target, Cestino) + auto-chiusura (`3.5 s`, tap su foto, cambio scatto) e offset animato sopra la Filmstrip.
  - `IrisFilmstrip` **aperta di default** (`72.dp` su `PHONE`, `104.dp` su `TABLET`) con maniglia integrata (`20.dp` aperta / `22.dp` linguetta chiusa) per aprire/chiudere con swipe o tap.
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
- **Fullscreen & Quick Cull**: in `quickCullMode` spariscono Filmstrip, handle e pannello EXIF; `FloatingCullingDock` scende vicino al bordo inferiore (`14.dp`).
- **Rotazione**: `MainActivity` dichiara `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|..."` quindi Compose ricompone in tempo reale preservando stato e zoom.
