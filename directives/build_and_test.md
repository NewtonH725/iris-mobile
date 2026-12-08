# Direttiva: Build, Lint e Test

## Obiettivo
Garantire che ogni modifica superi in modo deterministico test unitari JVM (`:core-photo` e `:app`), lint Android e assemblaggio APK Debug prima di qualsiasi commit o rilascio.

## Prerequisiti Ambientali
- JDK compatibile con Gradle / AGP (verificato con Android Studio JBR / OpenJDK 25 con target bytecode JVM 17).
- Toolchain Gradle verificata: Gradle `9.5.0`, AGP `9.3.1` (Kotlin built-in su `:app`, non applicare `org.jetbrains.kotlin.android`), Kotlin `2.2.10` con `kotlin.plugin.compose` su `:app` (`compose-bom = 2025.09.00`) e `explicitApi()` su `:core-photo`.
- Android SDK con `platforms;android-35` e `build-tools` installati (`ANDROID_HOME` impostato o `local.properties` generato automaticamente in locale).
- Wrapper Gradle (`./gradlew`) configurato nella root del repository.

## Script di Esecuzione
Eseguire sempre lo script canonico:
```bash
python3 execution/verify_android_build.py
```

Lo script esegue in sequenza rigida (fail-fast al primo errore):
1. `./gradlew :core-photo:test`
2. `./gradlew :app:testDebugUnitTest`
3. `./gradlew :app:lintDebug`
4. `./gradlew :app:assembleDebug`

## Output Attesi
- Exit code `0` e riepilogo verde di tutti e 4 gli step.
- Report test generati nelle rispettive cartelle `build/test-results/` (escluse da Git).
- APK debug generato in `app/build/outputs/apk/debug/iris-mobile-<versionName>-debug.apk`.

## Casi Limite & Troubleshooting
- Se `ANDROID_HOME` non è esportato in una shell non interattiva, assicurarsi che `local.properties` (non committato) punti a `$HOME/Android/Sdk` oppure esportare `ANDROID_HOME`.
- In caso di fallimento di `:core-photo:test`, verificare che nessuna dipendenza Android sia stata introdotta e controllare gli edge case binari nei fixture sintetici.
- Applicare sempre il **Loop di Auto-correzione**: analizzare lo stack trace, correggere codice o script, rieseguire `python3 execution/verify_android_build.py` e aggiornare questa direttiva se emerge un nuovo vincolo di toolchain.
