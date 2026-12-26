# Direttiva: Rilascio e Aggiornamenti

## Obiettivo
Definire il processo standard per versioning, firma persistente APK, tag Git, pubblicazione su GitHub Releases e verifica auto-updater per `NewtonH725/iris-mobile`.

## Versioning
- Semantic Versioning (`MAJOR.MINOR.PATCH`), sincronizzato in `app/build.gradle.kts` (`versionName` e `versionCode` monotonicamente crescente).
- Fase 1 bootstrap: `versionName = "0.1.0"`, `versionCode = 1`.
- Rilascio iniziale completo: `versionName = "1.0.0"`, `versionCode = 1`.

## Firma APK Coerente per Aggiornamenti In-Place
Android consente l'aggiornamento in-place (`Intent.ACTION_VIEW` / Package Installer) **solo se il nuovo APK è firmato con la stessa identica chiave crittografica** dell'APK installato sul dispositivo.

> [!IMPORTANT]
> Il keystore di release va generato **una sola volta** localmente, salvato al sicuro (mai committato su Git: `*.keystore` e `*.jks` sono esclusi in `.gitignore`) e caricato nei GitHub Repository Secrets.

Comando una-tantum per generare il keystore release:
```bash
keytool -genkeypair -v \
  -keystore iris-mobile-release.jks \
  -alias iris-mobile \
  -keyalg RSA -keysize 4096 -validity 10000
```

Codifica Base64 e secrets richiesti su GitHub (`Settings → Secrets and variables → Actions`):
- `IRIS_MOBILE_KEYSTORE_BASE64`: output di `base64 -w 0 iris-mobile-release.jks`
- `IRIS_KEYSTORE_PASSWORD`: password del keystore
- `IRIS_KEY_ALIAS`: alias della chiave (es. `iris-mobile`)
- `IRIS_KEY_PASSWORD`: password della chiave

In locale o in assenza delle variabili d'ambiente `IRIS_KEYSTORE_*`, `app/build.gradle.kts` ripiega sulla firma `debug` solo per permettere la compilazione locale; in produzione su CI/CD è obbligatorio avere tutti e 4 i secret configurati.

## Checklist Pre-Rilascio
1. Verificare working tree pulito (`git status`) e assenza di file temporanei tracciati in `.tmp/` o segreti.
2. Aggiornare `versionName` e incrementare `versionCode` in `app/build.gradle.kts`.
3. Eseguire `python3 execution/verify_android_build.py` e confermare 100% verde.
4. Eseguire la verifica visiva su emulatore per entrambi i form factor (smartphone e tablet simulato) secondo `directives/adaptive_ui.md`.
5. Aggiornare `directives/` se la release introduce modifiche architetturali o nuovi requisiti di permessi/SDK.

## Pubblicazione Automatica (CI/CD & `prepare_release.py`)
1. Eseguire lo script canonico di rilascio:
   ```bash
   python3 execution/prepare_release.py
   ```
   Lo script verifica il working tree, riesegue `verify_android_build.py`, crea il tag annotato `v<versionName>` e fa push su `origin main --follow-tags`.
2. Il workflow `.github/workflows/release.yml` si avvia sul tag `v*.*.*`, compila `:app:assembleRelease` firmato, rinomina in `.tmp/iris-mobile-<versionName>-release.apk`, genera `.tmp/iris-mobile-<versionName>-release.apk.sha256` (`<sha256>  iris-mobile-<versionName>-release.apk`) e pubblica su GitHub Releases.
3. In alternativa, per pubblicare manualmente da locale con `gh` CLI e keystore configurato in env:
   ```bash
   python3 execution/prepare_release.py --local-release
   ```

## Flusso Auto-Updater In-App (`GitHubUpdater` + `ApkInstaller`)
- Controllo automatico all'avvio (se `checkUpdatesOnStartup == true`) e manuale dal menu (`Controlla aggiornamenti`).
- Query `GET https://api.github.com/repos/NewtonH725/iris-mobile/releases/latest` (timeout 5s, risposta max 1 MB).
- **Allowlist HTTPS & Redirect Validation**: `GitHubUpdater` accetta solo URL `https://` verso host GitHub ufficiali (`api.github.com`, `github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`) senza `userInfo`, validando manualmente ogni hop di redirect.
- Download streaming a blocchi da 64 KB (timeout 120s, cap 200 MB) in `cacheDir/updates/<apkAssetName>` (es. `iris-mobile-<versionName>-release.apk`).
- **Verifica SHA-256 obbligatoria**: confronta lo SHA-256 reale con `<apkAssetName>.sha256` (max 4 KB); in caso di mismatch o formato non valido elimina immediatamente l'APK.
- **Verifica Firma & PackageName APK**: `ApkInstaller.verifyApkPackageAndSignature` verifica che `archiveInfo.packageName == context.packageName` e che il certificato di firma SHA-256 coincida con l'app installata prima di avviare il Package Installer via `FileProvider`.

## Hardening & Sicurezza
- Release build compilata con R8 (`isMinifyEnabled = true`, `isShrinkResources = true`); in CI (`CI=true`) la build release fallisce se il keystore di firma non è configurato.
- Le GitHub Actions in `.github/workflows/release.yml` sono pinnate a commit SHA completi.
- Rotazione automatica dei grant SAF (`prunePersistedUriPermissions`): quando si apre una nuova cartella o si cambia Target, i vecchi URI persistenti vengono revocati mantenendo solo cartella sorgente corrente e Target.

## Casi Limite
- Non pubblicare mai un APK se `:app:lintDebug`, `:core-photo:test` o `:app:testDebugUnitTest` falliscono.
- Verificare sempre che `AndroidManifest.xml` non contenga permessi di localizzazione (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`) prima del rilascio.
- Il formato canonico degli asset è `iris-mobile-<versionName>-release.apk` e `iris-mobile-<versionName>-release.apk.sha256`; `GitHubUpdater.kt` seleziona dinamicamente la coppia `.apk` + `.apk.sha256` (con fallback retrocompatibile su `iris-mobile-release.apk`).
- In CI (`.github/workflows/release.yml`), non usare `android-actions/setup-android@v3` senza pacchetti espliciti (tenta `sdkmanager tools`, pacchetto rimosso da Google SDK): invocare direttamente `sdkmanager` per `platform-tools`, `platforms;android-35` e `build-tools;35.0.0`.
