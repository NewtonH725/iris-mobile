# Direttiva: Dualismo UI Adattivo (Smartphone & Tablet)

## Obiettivo
Garantire che **Iris Mobile** offra un'esperienza professionale dedicata sia su smartphone (es. Google Pixel 9) sia su tablet (es. Galaxy Tab S10 Ultra) all'interno di un **unico APK**, rilevando dinamicamente le dimensioni della finestra corrente.

## Regola di Classificazione (`sw600dp`)
Definita in `ui/adaptive/IrisLayoutProfile.kt` (Kotlin puro, testata in `IrisLayoutProfileTest.kt`):
- `PHONE`: `min(widthDp, heightDp) < 600f` (smartphone in portrait/landscape, tablet in split-screen stretto).
- `TABLET`: `min(widthDp, heightDp) >= 600f` (tablet in portrait/landscape, foldable aperti).
- `isLandscape`: `widthDp > heightDp`.
- `useExifSidebar`: `isTablet && widthDp >= 840f` (sidebar EXIF fissa da `320.dp`; altrimenti `ExifBottomSheet`).
- `showGridSizeSlider`: `useExifSidebar` (slider continuo su tablet espanso; colonne fisse `2..5` su smartphone).

`IrisMainScreen` calcola `IrisLayoutProfile.resolve(maxWidth.value, maxHeight.value)` in un `BoxWithConstraints` radice e lo espone tramite `LocalIrisLayout`, mantenendo `IrisCanvasController` sollevato così che zoom e pan sopravvivano a rotazioni, resize e cambi di postura.

## Mappa dei File
- **Core Adattivo**:
  - `ui/adaptive/IrisLayoutProfile.kt`
  - `ui/adaptive/LocalIrisLayout.kt`
- **Dispatcher & Condivisi**:
  - `ui/screen/IrisMainScreen.kt` (dispatcher, `IrisEmptyState`, `IrisDialogs`, `Snackbar` con `PhoneLayoutMetrics`)
  - `ui/screen/IrisScreenCallbacks.kt` (`@Immutable` callback bundle)
  - `ui/screen/SharedTopBarParts.kt` (`TopBarZoomPill`)
- **Progetto Tablet (`ui/screen/tablet/`)**:
  - `TabletMainScreen.kt` (top bar gradiente, rail laterali, pill + zoom bar, filmstrip `104.dp`, sidebar EXIF `320.dp`)
- **Progetto Smartphone (`ui/screen/phone/`)**:
  - `PhoneMainScreen.kt` (portrait: colonna impilata senza overlay sulla foto; landscape: immagine massimizzata con rail `safeDrawing` e top bar overlay)
  - `PhoneTopBar.kt` (barra compatta a 2 righe con menu adattato)
  - `PhoneCullingBar.kt` (barra inferiore one-hand con stelle e 6 target touch `48.dp`)
  - `PhoneLayoutMetrics.kt` (calcolo offset `Snackbar`)
- **Componenti Condivisi**:
  - `IrisGridView.kt` (`compact`, `fixedColumns`), `IrisFilmstrip.kt` (`compact`), `ThumbCullingRail.kt` (`TargetRailButton`, `RailActionButton`), `FilterAndBatchMenus.kt` (`OverflowMenuButton(isPhone = ...)`).

## Checklist Obbligatoria per Nuove Feature UI
1. Implementare il supporto sia in `TabletMainScreen` sia in `PhoneMainScreen` (portrait e landscape).
2. Verificare che su smartphone portrait nessun controllo fluttui sopra la foto e che i target touch siano almeno `48.dp`.
3. Se la feature aggiunge controlli nella top bar tablet, mapparli in `PhoneTopBar` o nel menu `OverflowMenuButton(isPhone = true)`.
4. Eseguire `python3 execution/verify_android_build.py` (incluso `IrisLayoutProfileTest`).
5. Eseguire la verifica visiva su emulatore per entrambi i form factor.

## Procedura di Verifica su Emulatore (Solo `adb`)
1. Avviare l'emulatore AVD (es. `Medium_Phone_API_37.0`) e installare l'APK debug.
2. Concedere accesso storage senza dialog:
   `adb shell appops set io.github.newtonh725.irismobile MANAGE_EXTERNAL_STORAGE allow`
3. Catturare schermate smartphone (portrait & landscape via `adb shell settings put system user_rotation 1`) con:
   `adb exec-out screencap -p > .tmp/screens/<nome>.png`
   e usare `adb shell uiautomator dump /sdcard/ui.xml` per localizzare i pulsanti.
4. Simulare tablet (es. Galaxy Tab S10 Ultra) live con l'app aperta:
   `adb shell wm size 1848x2960 && adb shell wm density 340`
   Catturare Single View, Grid View e landscape, verificando il cambio live senza crash (`adb logcat -d -b crash`).
5. Ripristinare sempre il display:
   `adb shell wm size reset && adb shell wm density reset`

## Casi Limite
- **Split-screen & Foldable**: la classificazione usa le dimensioni della finestra corrente, non quelle fisiche del display; l'app passa automaticamente a UI phone in split-screen stretto.
- **Fullscreen & Quick Cull**: in `quickCullMode` spariscono pillole EXIF/zoom/filmstrip e il pulsante EXIF dalla `PhoneCullingBar`.
- **Rotazione**: `MainActivity` dichiara `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|..."` quindi Compose ricompone in tempo reale preservando stato e zoom.
