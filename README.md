# Iris Mobile

Fast native Android RAW photo viewer and culling tool optimized for tablets and phones — built in 100% Pure Kotlin (zero NDK/C++, 16 KB page-size ready) with a KMP-ready `:core-photo` engine matching **Iris Desktop v1.4.0** 1:1.

## Highlights
- **Zero-Demosaic Instant RAW Previews**: Fast-path binary extractors for Fujifilm `.RAF`, Canon `.CR3` (ISOBMFF), and TIFF/IFD RAWs (`.DNG`, `.ARW`, `.NEF`, `.CR2`, `.ORF`, `.RW2`, `.PEF`, `.SRW`, `.RWL`, `.3FR`), with Android 12+ `ImageDecoder` fallback when no embedded preview ≥ 800 px exists.
- **Hybrid Storage (POSIX + SAF)**: High-speed direct POSIX scanning (`< 50 ms` on hundreds of 100 MB RAWs with `MANAGE_EXTERNAL_STORAGE`) plus automatic transparent SAF (`DocumentsContract` + `FileChannel`) fallback for USB-C card readers and SD cards.
- **GPU Canvas & Pixel-Accurate 1:1 Zoom**:
  - `160 ms` press-and-hold loupe to inspect 100% focus (drag to pan, release to snap back to Fit).
  - Double-tap / `Z` anchored Fit ↔ 100%, pinch-to-zoom with magnetic `100%` / `Fit` snap, logarithmic zoom bar, and crisp nearest-neighbor rendering above 200%.
- **Adaptive Dual UI (Smartphone & Tablet)**:
  - Automatic window-based `sw600dp` detection in a single APK (`IrisLayoutProfile`), adapting seamlessly across phones (e.g. Pixel 9), foldables, split-screen, and large tablets (e.g. Galaxy Tab S10 Ultra).
  - **Tablet**: 2-pane `320.dp` EXIF + live Rec.709 RGB histogram sidebar (`≥ 840.dp`), floating gradient top bar, edge thumb culling rails, bottom EXIF+zoom pill, and resizable grid (`140–320 dp`).
  - **Smartphone**: one-hand portrait layout with compact two-line top bar, full-bleed unobstructed photo canvas, bottom thumb-zone culling bar (`48 dp` targets), fixed-column grid (`2–5`), compact filmstrip (`72 dp`), and modal EXIF bottom sheet (plus edge rails in landscape).
- **Non-Destructive Culling & Safety**:
  - Atomic `.xmp` sidecars (`xmp:Rating`, `digiKam:PickLabel`) preserving `crs:*` and `darktable:*` tags verbatim.
  - Reversible `.iris_trash/` move, `Selezionate/` single & batch copy/move with byte-size dedup (`CollisionResolver`), 30-level `UndoManager`, and `FileProvider` RAW sharing (e.g., Lightroom Mobile).
- **In-App Auto-Updater**: Checks GitHub Releases (`NewtonH725/iris-mobile`), streams APK updates, verifies mandatory SHA-256 checksums, and installs via `FileProvider`.

## Modules
- `:core-photo` — Pure Kotlin JVM library (`io.github.newtonh725.irismobile.core.*`), zero `android.*`/`androidx.*` imports.
- `:app` — Android Jetpack Compose Material 3 Dark application (`minSdk = 31`, `targetSdk = 35`).

## Build & Verification
Run the deterministic DOE verification suite:
```bash
python3 execution/verify_android_build.py
```
This checks KMP isolation, runs `:core-photo:test` and `:app:testDebugUnitTest`, runs `:app:lintDebug`, and assembles `app/build/outputs/apk/debug/iris-mobile-<versionName>-debug.apk`.

## License
Licensed under **GPL-3.0**.
