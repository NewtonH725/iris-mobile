package io.github.newtonh725.irismobile.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.SortOrder
import io.github.newtonh725.irismobile.core.scanner.FolderScanner
import io.github.newtonh725.irismobile.core.xmp.XmpCodec
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.irisPrefsDataStore by preferencesDataStore(name = "iris_preferences")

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
class AndroidPhotoStorage(private val context: Context) {
    private val posix = PosixStorageBackend(context)
    private val saf = SafStorageBackend(context)

    val autoHideTopBarFullscreenFlow: Flow<Boolean> =
        context.irisPrefsDataStore.data.map { prefs -> prefs[KEY_AUTO_HIDE_FULLSCREEN_TOPBAR] ?: true }

    fun isAllFilesAccessGranted(): Boolean = posix.isAllFilesAccessGranted()

    suspend fun getSavedTreeUri(): Uri? =
        context.irisPrefsDataStore.data.map { prefs ->
            prefs[KEY_LAST_TREE_URI]?.let(Uri::parse)
        }.first()

    suspend fun setAutoHideTopBarFullscreen(enabled: Boolean) {
        context.irisPrefsDataStore.edit { prefs ->
            prefs[KEY_AUTO_HIDE_FULLSCREEN_TOPBAR] = enabled
        }
    }

    suspend fun openTree(
        treeUri: Uri,
        sortOrder: SortOrder = SortOrder.NATURAL_NAME,
        persistPermission: Boolean = true,
    ): Result<OpenedLocation> = withContext(Dispatchers.IO) {
        runCatching {
            if (persistPermission && treeUri.scheme == "content") {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                runCatching {
                    context.contentResolver.takePersistableUriPermission(treeUri, flags)
                }.onFailure {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            treeUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            }

            context.irisPrefsDataStore.edit { prefs ->
                prefs[KEY_LAST_TREE_URI] = treeUri.toString()
            }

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

    suspend fun writeXmpMetadata(
        asset: PhotoAsset,
        updated: CullingMetadata,
        treeUri: Uri?,
        posixDir: File?,
    ): FileRef? = withContext(Dispatchers.IO) {
        val existingRef = asset.xmpRef
        val existingXml = existingRef?.let {
            if (isContentUri(it.uriOrPath)) saf.readText(Uri.parse(it.uriOrPath))
            else posix.readText(it.uriOrPath)
        }
        val newXml = XmpCodec.updateOrCreate(existingXml, updated)

        if (existingRef != null && !isContentUri(existingRef.uriOrPath)) {
            val ok = posix.writeText(existingRef.uriOrPath, newXml)
            if (ok) {
                return@withContext existingRef.copy(
                    sizeBytes = newXml.toByteArray(Charsets.UTF_8).size.toLong(),
                    modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                )
            }
        }

        if (posixDir != null) {
            val targetName = existingRef?.name ?: "${asset.stem}.xmp"
            val targetFile = File(posixDir, targetName)
            if (posix.writeText(targetFile.absolutePath, newXml)) {
                return@withContext FileRef(
                    name = targetName,
                    uriOrPath = targetFile.absolutePath,
                    sizeBytes = targetFile.length(),
                    modifiedTsSeconds = targetFile.lastModified() / 1000L,
                )
            }
        }

        if (treeUri != null) {
            val targetName = existingRef?.name ?: "${asset.stem}.xmp"
            val existingUri = existingRef?.takeIf { isContentUri(it.uriOrPath) }?.let { Uri.parse(it.uriOrPath) }
            val writtenUri = saf.writeOrCreateDocument(
                treeUri = treeUri,
                existingUri = existingUri,
                fileName = targetName,
                mimeType = "application/rdf+xml",
                content = newXml,
            )
            if (writtenUri != null) {
                return@withContext FileRef(
                    name = targetName,
                    uriOrPath = writtenUri.toString(),
                    sizeBytes = newXml.toByteArray(Charsets.UTF_8).size.toLong(),
                    modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                )
            }
        }

        null
    }

    private fun isContentUri(uriOrPath: String): Boolean =
        uriOrPath.startsWith("content://") || uriOrPath.startsWith("file://")

    private companion object {
        private val KEY_LAST_TREE_URI = stringPreferencesKey("last_tree_uri")
        private val KEY_AUTO_HIDE_FULLSCREEN_TOPBAR = booleanPreferencesKey("auto_hide_fullscreen_topbar")
    }
}
