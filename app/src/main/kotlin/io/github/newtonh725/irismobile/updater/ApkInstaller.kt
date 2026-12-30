package io.github.newtonh725.irismobile.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.security.MessageDigest

/**
 * Handles Android package-install permission checks, APK package/signature verification,
 * and launching the system Package Installer for a verified APK stored under `cache/updates/`.
 */
object ApkInstaller {
    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri(),
        )

    fun verifyApkPackageAndSignature(context: Context, apkFile: File): Result<Unit> = runCatching {
        if (!apkFile.exists() || !apkFile.isFile) {
            throw SecurityException("APK di aggiornamento non trovato")
        }
        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoWithSignatures(pm, apkFile.absolutePath)
            ?: throw SecurityException("Impossibile leggere i metadati dell'APK scaricato")

        if (archiveInfo.packageName != context.packageName) {
            throw SecurityException("ID pacchetto APK non corrispondente (${archiveInfo.packageName})")
        }

        val installedInfo = getInstalledPackageInfoWithSignatures(pm, context.packageName)
            ?: throw SecurityException("Impossibile verificare la firma dell'app installata")

        val installedDigests = extractSigningCertSha256Set(installedInfo)
        val archiveDigests = extractSigningCertSha256Set(archiveInfo)
        if (installedDigests.isEmpty() || archiveDigests.isEmpty() ||
            installedDigests.intersect(archiveDigests).isEmpty()
        ) {
            throw SecurityException("Firma digitale APK non corrispondente alla versione installata")
        }
    }

    fun buildInstallApkIntent(context: Context, apkFile: File): Intent? {
        if (verifyApkPackageAndSignature(context, apkFile).isFailure) {
            runCatching { apkFile.delete() }
            return null
        }
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        }.getOrNull() ?: return null

        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @Suppress("DEPRECATION")
    private fun getPackageArchiveInfoWithSignatures(
        pm: PackageManager,
        archiveFilePath: String,
    ): PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageArchiveInfo(
            archiveFilePath,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
        )
    } else {
        pm.getPackageArchiveInfo(archiveFilePath, PackageManager.GET_SIGNING_CERTIFICATES)
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfoWithSignatures(
        pm: PackageManager,
        packageName: String,
    ): PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(
            packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
        )
    } else {
        pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    }

    private fun extractSigningCertSha256Set(info: PackageInfo): Set<String> {
        val signingInfo = info.signingInfo ?: return emptySet()
        val signers = signingInfo.apkContentsSigners?.takeIf { it.isNotEmpty() }
            ?: signingInfo.signingCertificateHistory
            ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return signers.map { sig ->
            md.digest(sig.toByteArray()).joinToString(separator = "") { b -> "%02x".format(b) }
        }.toSet()
    }
}
