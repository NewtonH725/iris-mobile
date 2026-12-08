package io.github.newtonh725.irismobile.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.core.scanner.FolderScanner
import io.github.newtonh725.irismobile.core.xmp.XmpCodec
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class OpenedLocation(
    val folderTitle: String,
    val backendLabel: String,
    val assets: List<PhotoAsset>,
    val initialIndex: Int,
    val treeUri: Uri?,
    val posixDir: File?,
)

/**
 * Hybrid storage facade prioritizing direct POSIX access (when `MANAGE_EXTERNAL_STORAGE` is granted
 * and the URI maps to `/storage/...`) with seamless fallback to SAF (`DocumentsContract` + `FileChannel`).
 */
class AndroidPhotoStorage(
    private val context: Context,
    private val configRepository: ConfigRepository,
) {
    internal val posix = PosixStorageBackend(context)
    internal val saf = SafStorageBackend(context)

    fun isAllFilesAccessGranted(): Boolean = posix.isAllFilesAccessGranted()

    suspend fun openTree(
        treeUri: Uri,
        sortOrder: SortOrder = SortOrder.NATURAL_NAME,
        persistPermission: Boolean = true,
    ): Result<OpenedLocation> = withContext(Dispatchers.IO) {
        runCatching {
            takePersistablePermissionIfPossible(treeUri, persistPermission)
            configRepository.setLastOpenedFolderUri(treeUri.toString())

            val posixDir = posix.resolveTreeUri(treeUri)
            if (posixDir != null) {
                val entries = posix.listDirectoryEntries(posixDir)
                val assets = FolderScanner.scan(
                    entries = entries,
                    sortOrder = sortOrder,
                    xmpReader = ::readXmpMetadata,
                )
                OpenedLocation(
                    folderTitle = posixDir.name.ifBlank { posixDir.absolutePath },
                    backendLabel = "POSIX",
                    assets = assets,
                    initialIndex = 0,
                    treeUri = treeUri,
                    posixDir = posixDir,
                )
            } else {
                val entries = saf.listTreeEntries(treeUri)
                val assets = FolderScanner.scan(
                    entries = entries,
                    sortOrder = sortOrder,
                    xmpReader = ::readXmpMetadata,
                )
                OpenedLocation(
                    folderTitle = saf.resolveTreeDisplayName(treeUri),
                    backendLabel = "SAF",
                    assets = assets,
                    initialIndex = 0,
                    treeUri = treeUri,
                    posixDir = null,
                )
            }
        }
    }

    suspend fun openSingleFile(
        fileUri: Uri,
        sortOrder: SortOrder = SortOrder.NATURAL_NAME,
    ): Result<OpenedLocation> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedFile = posix.resolveSingleFileUri(fileUri)
            if (resolvedFile != null) {
                val parentDir = resolvedFile.parentFile
                if (parentDir != null && parentDir.exists() && parentDir.canRead()) {
                    val entries = posix.listDirectoryEntries(parentDir)
                    val assets = FolderScanner.scan(
                        entries = entries,
                        sortOrder = sortOrder,
                        xmpReader = ::readXmpMetadata,
                    )
                    val targetPath = resolvedFile.absolutePath
                    val targetIndex = assets.indexOfFirst {
                        it.rawRef?.uriOrPath == targetPath || it.jpgRef?.uriOrPath == targetPath
                    }.coerceAtLeast(0)
                    return@runCatching OpenedLocation(
                        folderTitle = parentDir.name.ifBlank { parentDir.absolutePath },
                        backendLabel = "POSIX",
                        assets = assets,
                        initialIndex = targetIndex,
                        treeUri = null,
                        posixDir = parentDir,
                    )
                }
            }

            val singleEntry = saf.querySingleEntry(fileUri)
                ?: error("Impossibile leggere il file selezionato")
            val assets = FolderScanner.scan(
                entries = listOf(singleEntry),
                sortOrder = sortOrder,
            )
            OpenedLocation(
                folderTitle = singleEntry.name,
                backendLabel = "SAF",
                assets = assets,
                initialIndex = 0,
                treeUri = null,
                posixDir = null,
            )
        }
    }

    fun openRandomAccess(ref: FileRef): RandomAccessSource? =
        if (isContentUri(ref.uriOrPath)) {
            saf.openRandomAccess(Uri.parse(ref.uriOrPath))
        } else {
            posix.openRandomAccess(ref.uriOrPath)
        }

    fun readBytes(ref: FileRef, maxBytes: Int = Int.MAX_VALUE): ByteArray? =
        if (isContentUri(ref.uriOrPath)) {
            saf.readBytes(Uri.parse(ref.uriOrPath), maxBytes)
        } else {
            posix.readBytes(ref.uriOrPath, maxBytes)
        }

    fun readXmpMetadata(xmpRef: FileRef): CullingMetadata {
        val xml = if (isContentUri(xmpRef.uriOrPath)) {
            saf.readText(Uri.parse(xmpRef.uriOrPath))
        } else {
            posix.readText(xmpRef.uriOrPath)
        } ?: return CullingMetadata()
        return XmpCodec.parse(xml)
    }

    fun takePersistablePermissionIfPossible(uri: Uri, persistPermission: Boolean = true) {
        if (persistPermission && uri.scheme == "content") {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }.onFailure {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
        }
    }

    fun resolveTreeDisplayName(uri: Uri): String =
        runCatching { posix.resolveTreeUri(uri)?.name ?: saf.resolveTreeDisplayName(uri) }
            .getOrDefault("Cartella")

    internal fun isContentUri(uriOrPath: String): Boolean =
        uriOrPath.startsWith("content://") || uriOrPath.startsWith("file://")
}
