package io.github.newtonh725.irismobile.ui.state

import android.app.Application
import io.github.newtonh725.irismobile.BuildConfig
import io.github.newtonh725.irismobile.updater.ApkInstaller
import io.github.newtonh725.irismobile.updater.GitHubUpdater
import io.github.newtonh725.irismobile.updater.UpdateCheckResult
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Encapsulates GitHub release checking, verified APK download, signature check,
 * and unknown-sources permission resumption for [IrisViewModel].
 */
internal class IrisUpdateController(
    private val application: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<IrisUiState>,
    private val showSnackbar: (String) -> Unit,
) {
    private var pendingInstallApkFile: File? = null

    private val _installApkEvents = MutableSharedFlow<File>(extraBufferCapacity = 1)
    val installApkEvents: SharedFlow<File> = _installApkEvents.asSharedFlow()

    init {
        GitHubUpdater.cleanupResidualUpdates(application.cacheDir)
    }

    fun checkForUpdates(manual: Boolean) {
        scope.launch {
            when (val res = GitHubUpdater.checkForUpdates(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    uiState.update { it.copy(availableUpdate = res.release) }
                }
                is UpdateCheckResult.UpToDate -> {
                    if (manual) {
                        showSnackbar("Iris Mobile è aggiornato (v${res.currentVersion})")
                    }
                }
                is UpdateCheckResult.Error -> {
                    if (manual) {
                        showSnackbar(res.message)
                    }
                }
            }
        }
    }

    fun dismissAvailableUpdate() {
        uiState.update { it.copy(availableUpdate = null) }
    }

    fun dismissUnknownSourcesDialog() {
        pendingInstallApkFile = null
        uiState.update { it.copy(needsInstallPackagesPermission = false) }
    }

    fun startUpdateDownloadAndInstall() {
        val release = uiState.value.availableUpdate ?: return
        uiState.update {
            it.copy(
                availableUpdate = null,
                isDownloadingUpdate = true,
                updateDownloadProgress = 0f,
                updateDownloadingVersion = release.versionName,
                updateStatusText = "Connessione al rilascio GitHub…",
            )
        }

        scope.launch {
            val result = GitHubUpdater.downloadAndVerifyApk(
                release = release,
                currentVersion = BuildConfig.VERSION_NAME,
                cacheDir = application.cacheDir,
                onProgress = { progress ->
                    val status = when {
                        progress < 0f -> "Download in corso…"
                        progress >= 0.99f -> "Verifica checksum SHA-256…"
                        else -> "Download in corso… ${(progress * 100).toInt()}%"
                    }
                    uiState.update {
                        it.copy(
                            updateDownloadProgress = progress,
                            updateStatusText = status,
                        )
                    }
                },
            )
            uiState.update { it.copy(isDownloadingUpdate = false) }

            result.fold(
                onSuccess = { apkFile ->
                    val sigCheck = withContext(Dispatchers.IO) {
                        ApkInstaller.verifyApkPackageAndSignature(application, apkFile)
                    }
                    if (sigCheck.isFailure) {
                        withContext(Dispatchers.IO) { runCatching { apkFile.delete() } }
                        showSnackbar(
                            sigCheck.exceptionOrNull()?.message
                                ?: "Verifica firma APK fallita: aggiornamento annullato",
                        )
                        return@fold
                    }
                    pendingInstallApkFile = apkFile
                    if (ApkInstaller.canInstallPackages(application)) {
                        pendingInstallApkFile = null
                        _installApkEvents.tryEmit(apkFile)
                    } else {
                        uiState.update { it.copy(needsInstallPackagesPermission = true) }
                    }
                },
                onFailure = { err ->
                    showSnackbar(err.message ?: "Errore durante il download dell'aggiornamento")
                },
            )
        }
    }

    fun resumePendingApkInstallIfAllowed() {
        val apk = pendingInstallApkFile ?: return
        if (ApkInstaller.canInstallPackages(application)) {
            pendingInstallApkFile = null
            uiState.update { it.copy(needsInstallPackagesPermission = false) }
            if (apk.exists()) {
                _installApkEvents.tryEmit(apk)
            }
        }
    }
}
