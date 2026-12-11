# Iris Mobile — DOE Operating Framework

Questo repository adotta il framework operativo **DOE (Directives · Orchestration · Execution)** a 3 livelli per garantire determinismo, tracciabilità e isolamento delle responsabilità tra ragionamento LLM ed esecuzione tecnica.

## Architettura a 3 Livelli

### Livello 1 — Direttive (`directives/`)
SOP (Standard Operating Procedures) vive in formato Markdown. Ogni direttiva definisce:
- **Obiettivo** e perimetro della procedura.
- **Input** richiesti e prerequisiti ambientali.
- **Script / Strumenti** da utilizzare in `execution/`.
- **Output attesi** e criteri di accettazione.
- **Casi limite (Edge Cases)** e vincoli noti.

Le direttive vanno preservate e aggiornate ogni volta che emergono nuovi vincoli (es. compatibilità SDK/Gradle, quirk hardware/SAF, bug risolti). Non sovrascrivere o eliminare sezioni storiche utili senza motivo esplicito.

### Livello 2 — Orchestrazione (Agente AI)
L'agente legge le direttive pertinenti prima di agire, verifica se esiste già uno script deterministico in `execution/`, orchestra i tool e applica rigorosamente il **Loop di Auto-correzione**:
1. Esegui la verifica / comando / script.
2. In caso di errore, leggi l'output completo e lo stack trace.
3. Correggi il codice o lo script in `execution/`.
4. Riesegui la verifica fino al 100% di successo.
5. Aggiorna la direttiva corrispondente in `directives/` con la lezione appresa o il nuovo vincolo.

### Livello 3 — Esecuzione (`execution/`)
Script Python deterministici, ben commentati, idempotenti e testabili da riga di comando. Tutta la logica di build, lint, test, packaging e rilascio deve passare da `execution/` per garantire risultati riproducibili sia in locale sia in CI.

## Intermedi vs Deliverable
- **File Intermedi (`.tmp/`)**: log temporanei, artifact intermedi, fixture generate al volo o output diagnostici vanno scritti **esclusivamente** in `.tmp/` (sempre escluso da Git, mai committato) e devono essere rigenerabili in qualsiasi momento.
- **Deliverable Finali**: codice sorgente versionato su GitHub (`NewtonH725/iris-mobile`), documentazione in `directives/`, script in `execution/`, e build/APK con checksum pubblicati su GitHub Releases.

## Vincoli Permanenti di Progetto
1. **Isolamento KMP-ready (`:core-photo`)**: nessun file dentro `core-photo/` può importare classi `android.*` o `androidx.*`. Tutto il motore core deve rimanere **100% Pure Kotlin (JVM)**, testabile in millisecondi senza emulatore.
2. **100% Pure Kotlin**: zero NDK, zero CMake, zero codice C/C++ (garantisce compatibilità nativa 16 KB page-size su Android 15+).
3. **Zero permessi di localizzazione**: `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION` sono vietati in `AndroidManifest.xml`.
4. **Resilienza parsing binario/XML**: nessuna eccezione non gestita sui parser RAW/TIFF/CR3/JPEG/XMP; input corrotti o troncati devono restituire `Result.failure` o fallback puliti.
5. **Dualismo UI Phone/Tablet**: ogni modifica UI deve essere implementata e verificata per entrambi i form factor (`IrisLayoutProfile` con regola `sw600dp`: `PHONE` < 600dp, `TABLET` >= 600dp); nessuna nuova feature solo-tablet o solo-phone senza esplicita decisione; i componenti condivisi espongono un parametro `compact` o leggono `LocalIrisLayout`; verifica visiva su emulatore phone + tablet simulato prima di ogni rilascio (vedi `directives/adaptive_ui.md`).
