# Direttiva: Rilascio e Aggiornamenti

## Obiettivo
Definire il processo standard per versioning, tag Git, firma APK e pubblicazione su GitHub Releases per `NewtonH725/iris-mobile`.

## Versioning
- Semantic Versioning (`MAJOR.MINOR.PATCH`), sincronizzato in `app/build.gradle.kts` (`versionName` e `versionCode` monotonicamente crescente).
- Fase 1 bootstrap: `versionName = "0.1.0"`, `versionCode = 1`.

## Checklist Pre-Rilascio
1. Verificare working tree pulito (`git status`) e assenza di file temporanei tracciati in `.tmp/` o segreti.
2. Eseguire `python3 execution/verify_android_build.py` e confermare 100% verde.
3. Aggiornare `directives/` se la release introduce modifiche architetturali o nuovi requisiti di permessi/SDK.

## Pubblicazione (Fasi successive alla Fase 1)
1. Creare tag annotato `v<versionName>` su `main`.
2. Generare APK release firmato (mai committare `*.keystore` o `*.jks`) e calcolare SHA-256 (`sha256sum`).
3. Pubblicare su GitHub Releases tramite `gh release create` allegando APK e file `.sha256`.

## Casi Limite
- Non pubblicare mai un APK se `:app:lintDebug` o `:core-photo:test` falliscono.
- Verificare sempre che `AndroidManifest.xml` non contenga permessi di localizzazione (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`) prima del rilascio.
