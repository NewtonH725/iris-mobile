package io.github.newtonh725.irismobile.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.core.scanner.FolderScanner
import io.github.newtonh725.irismobile.core.xmp.XmpCodec
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class OpenedLocation(
    val folderTitle: String,
    val backendLabel: String,
    val assets: List<PhotoAsset>,
    val initialIndex: Int,
    val treeUri: Uri?,
    val posixDir: File?,
    val needsBackgroundXmpHydration: Boolean = false,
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
        selectedTargetUri: String? = null,
    ): Result<OpenedLocation> = withContext(Dispatchers.IO) {
        runCatching {
            takePersistablePermissionIfPossible(treeUri, persistPermission)
            if (persistPermission) {
                val keepUris = buildSet {
                    if (treeUri.scheme == "content") add(treeUri)
                    selectedTargetUri
                        ?.takeIf { it.isNotBlank() && it != IrisConfig.LOCAL_SELEZIONATE_SENTINEL }
                        ?.let { runCatching { it.toUri() }.getOrNull() }
                        ?.takeIf { it.scheme == "content" }
                        ?.let(::add)
                }
                prunePersistedUriPermissions(keepUris)
            }
            configRepository.setLastOpenedFolderUri(treeUri.toString())

            val posixDir = posix.resolveTreeUri(treeUri)
            if (posixDir != null) {
                val excludedPosixDir = resolveExcludedPosixTargetDir(posixDir, selectedTargetUri)
                val entries = posix.listDirectoryEntries(
                    dir = posixDir,
                    recursive = true,
                    excludedDir = excludedPosixDir,
                )
                val xmpCount = entries.count { it.name.endsWith(".xmp", ignoreCase = true) }
                val deferXmp = xmpCount > 0
                val assets = FolderScanner.scan(
                    entries = entries,
                    sortOrder = sortOrder,
                    xmpReader = if (deferXmp) { _ -> CullingMetadata() } else ::readXmpMetadata,
                )
                OpenedLocation(
                    folderTitle = posixDir.name.ifBlank { posixDir.absolutePath },
                    backendLabel = "POSIX",
                    assets = assets,
                    initialIndex = 0,
                    treeUri = treeUri,
                    posixDir = posixDir,
                    needsBackgroundXmpHydration = deferXmp,
                )
            } else {
                saf.invalidateSubDirCache(treeUri)
                val excludedSubDirName = if (selectedTargetUri == IrisConfig.LOCAL_SELEZIONATE_SENTINEL) {
                    AndroidCullingExecutor.DEFAULT_SELECTED_DIR_NAME
                } else {
                    null
                }
                val excludedDocId = resolveExcludedSafDocId(treeUri, selectedTargetUri)
                val entries = saf.listTreeEntries(
                    treeUri = treeUri,
                    recursive = true,
                    excludedDocId = excludedDocId,
                    excludedSubDirName = excludedSubDirName,
                )
                val hasXmp = entries.any { it.name.endsWith(".xmp", ignoreCase = true) }
                val assets = FolderScanner.scan(
                    entries = entries,
                    sortOrder = sortOrder,
                    xmpReader = { CullingMetadata() },
                )
                OpenedLocation(
                    folderTitle = saf.resolveTreeDisplayName(treeUri),
                    backendLabel = "SAF",
                    assets = assets,
                    initialIndex = 0,
                    treeUri = treeUri,
                    posixDir = null,
                    needsBackgroundXmpHydration = hasXmp,
                )
            }
        }
    }

    private fun resolveExcludedPosixTargetDir(sourceDir: File, selectedTargetUri: String?): File? {
        if (selectedTargetUri.isNullOrBlank()) return null
        if (selectedTargetUri == IrisConfig.LOCAL_SELEZIONATE_SENTINEL) {
            return File(sourceDir, AndroidCullingExecutor.DEFAULT_SELECTED_DIR_NAME)
        }
        val targetUri = runCatching { selectedTargetUri.toUri() }.getOrNull() ?: return null
        return posix.resolveTreeUri(targetUri)
    }

    private fun resolveExcludedSafDocId(sourceTreeUri: Uri, selectedTargetUri: String?): String? {
        if (selectedTargetUri.isNullOrBlank() || selectedTargetUri == IrisConfig.LOCAL_SELEZIONATE_SENTINEL) {
            return null
        }
        val targetUri = runCatching { selectedTargetUri.toUri() }.getOrNull() ?: return null
        if (targetUri.authority != sourceTreeUri.authority) return null
        return runCatching { android.provider.DocumentsContract.getTreeDocumentId(targetUri) }.getOrNull()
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

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val xmpHydrationDispatcher = Dispatchers.IO.limitedParallelism(4)

    suspend fun readXmpBatch(assets: List<PhotoAsset>): Map<Long, CullingMetadata> =
        withContext(xmpHydrationDispatcher) {
            val withXmp = assets.filter { it.xmpRef != null }
            if (withXmp.isEmpty()) return@withContext emptyMap()
            coroutineScope {
                withXmp.map { asset ->
                    async {
                        val ref = asset.xmpRef ?: return@async null
                        val meta = runCatching { readXmpMetadata(ref) }.getOrDefault(CullingMetadata())
                        asset.id to meta
                    }
                }.awaitAll().filterNotNull().toMap()
            }
        }

    fun openRandomAccess(ref: FileRef): RandomAccessSource? =
        if (isContentUri(ref.uriOrPath)) {
            saf.openRandomAccess(ref.uriOrPath.toUri())
        } else {
            posix.openRandomAccess(ref.uriOrPath)
        }

    fun readBytes(ref: FileRef, maxBytes: Int = Int.MAX_VALUE): ByteArray? =
        if (isContentUri(ref.uriOrPath)) {
            saf.readBytes(ref.uriOrPath.toUri(), maxBytes)
        } else {
            posix.readBytes(ref.uriOrPath, maxBytes)
        }

    fun readXmpMetadata(xmpRef: FileRef): CullingMetadata {
        val xml = if (isContentUri(xmpRef.uriOrPath)) {
            saf.readText(xmpRef.uriOrPath.toUri())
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

    fun prunePersistedUriPermissions(keepUris: Set<Uri>) {
        runCatching {
            val resolver = context.contentResolver
            for (perm in resolver.persistedUriPermissions) {
                if (perm.uri in keepUris) continue
                var flags = 0
                if (perm.isReadPermission) flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (perm.isWritePermission) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                if (flags != 0) {
                    runCatching { resolver.releasePersistableUriPermission(perm.uri, flags) }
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
