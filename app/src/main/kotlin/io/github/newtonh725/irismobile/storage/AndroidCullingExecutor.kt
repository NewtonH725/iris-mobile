package io.github.newtonh725.irismobile.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import io.github.newtonh725.irismobile.core.culling.CollisionResolution
import io.github.newtonh725.irismobile.core.culling.CollisionResolver
import io.github.newtonh725.irismobile.core.culling.UndoAction
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.PhotoFileEntry
import io.github.newtonh725.irismobile.core.io.SimplePhotoFileEntry
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.xmp.XmpCodec
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class TrashStats(
    val fileCount: Int,
    val totalBytes: Long,
)

data class SelectedOpResult(
    val processedAssets: Int,
    val skippedIdentical: Int,
    val undoActions: List<UndoAction>,
    val movedAssetIds: Set<Long>,
)

/**
 * Synchronized `RAW + JPG + XMP` culling executor on `Dispatchers.IO`:
 * - Atomic `.xmp` writes (`.tmp` + `fsync` + `renameTo` on POSIX, `OutputStream` on SAF)
 * - Reversible `.iris_trash/` move + explicit `emptyIrisTrash`
 * - `Selezionate/` single & batch copy/move with `CollisionResolver`
 * - Full 4-action `UndoManager` execution
 * - `FileProvider` RAW/image sharing toward external editors (e.g. Lightroom Mobile)
 */
class AndroidCullingExecutor(
    private val context: Context,
    private val storage: AndroidPhotoStorage,
) {
    private val posix = storage.posix
    private val saf = storage.saf

    private fun readRefText(ref: FileRef): String? =
        if (storage.isContentUri(ref.uriOrPath)) saf.readText(ref.uriOrPath.toUri())
        else posix.readText(ref.uriOrPath)

    private fun buildUpdatedXmpContent(
        asset: PhotoAsset,
        updated: CullingMetadata,
        existingOverride: FileRef? = null,
    ): String {
        val existingXml = existingOverride?.let(::readRefText) ?: asset.xmpRef?.let(::readRefText)
        return XmpCodec.updateOrCreate(existingXml, updated)
    }

    suspend fun writeXmpAtomic(
        asset: PhotoAsset,
        updated: CullingMetadata,
        treeUri: Uri?,
        posixDir: File?,
    ): FileRef? = withContext(Dispatchers.IO) {
        val existingRef = asset.xmpRef
        val newXml = buildUpdatedXmpContent(asset, updated)

        if (existingRef != null && !storage.isContentUri(existingRef.uriOrPath)) {
            val targetFile = File(existingRef.uriOrPath)
            val parent = targetFile.parentFile ?: resolveMediaPosixDir(asset, posixDir)
            if (parent != null) {
                val written = posix.writeTextAtomic(parent, targetFile.name, newXml)
                if (written != null) {
                    return@withContext FileRef(
                        name = written.name,
                        uriOrPath = written.absolutePath,
                        sizeBytes = written.length(),
                        modifiedTsSeconds = written.lastModified() / 1000L,
                    )
                }
            }
        }

        val mediaPosixDir = resolveMediaPosixDir(asset, posixDir)
        if (mediaPosixDir != null) {
            val targetName = existingRef?.name ?: "${asset.stem}.xmp"
            val written = posix.writeTextAtomic(mediaPosixDir, targetName, newXml)
            if (written != null) {
                return@withContext FileRef(
                    name = written.name,
                    uriOrPath = written.absolutePath,
                    sizeBytes = written.length(),
                    modifiedTsSeconds = written.lastModified() / 1000L,
                )
            }
        }

        if (treeUri != null) {
            val targetName = existingRef?.name ?: "${asset.stem}.xmp"
            val existingUri = existingRef?.takeIf { storage.isContentUri(it.uriOrPath) }?.let { it.uriOrPath.toUri() }
            val parentDocId = saf.resolveSubdirPath(treeUri, asset.relativeParent, createIfMissing = true)?.first
                ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@withContext null
            val writtenUri = saf.writeOrCreateDocumentInParent(
                treeUri = treeUri,
                parentDocId = parentDocId,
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

    suspend fun trashAsset(
        asset: PhotoAsset,
        treeUri: Uri?,
        posixDir: File?,
    ): Result<UndoAction.Trashed> = withContext(Dispatchers.IO) {
        runCatching {
            val refs = collectAllSynchronizedRefs(asset, treeUri, posixDir)
            require(refs.isNotEmpty()) { "Nessun file associato trovato" }

            if (posixDir != null) {
                val trashDir = File(posixDir, TRASH_DIR_NAME).apply { mkdirs() }
                val destSizes = listPosixSizes(trashDir).toMutableMap()
                val movedPairs = ArrayList<Pair<FileRef, FileRef>>(refs.size)

                for (ref in refs) {
                    val srcFile = File(ref.uriOrPath)
                    if (!srcFile.exists()) continue
                    val srcDirId = srcFile.parentFile?.absolutePath ?: posixDir.absolutePath
                    val resolution = CollisionResolver.resolve(
                        sourceFileName = ref.name,
                        sourceSizeBytes = srcFile.length(),
                        sourceDirId = srcDirId,
                        destDirId = trashDir.absolutePath,
                        existingDestSizes = destSizes,
                    )
                    val targetName = when (resolution) {
                        is CollisionResolution.UseTargetName -> resolution.targetName
                        CollisionResolution.SkipIdentical -> "${asset.stem}_${System.currentTimeMillis()}_${ref.name}"
                        CollisionResolution.SameDirectoryBlocked,
                        CollisionResolution.Exhausted -> error("Impossibile spostare ${ref.name} nel cestino")
                    }
                    val dstFile = File(trashDir, targetName)
                    movePosixFile(srcFile, dstFile)
                    destSizes[targetName] = dstFile.length()
                    movedPairs += ref to FileRef(
                        name = targetName,
                        uriOrPath = dstFile.absolutePath,
                        sizeBytes = dstFile.length(),
                        modifiedTsSeconds = dstFile.lastModified() / 1000L,
                    )
                }
                require(movedPairs.isNotEmpty()) { "File sorgenti non trovati" }
                UndoAction.Trashed(asset.id, asset.stem, movedPairs, relativeParent = asset.relativeParent)
            } else if (treeUri != null) {
                val (trashDocId, _) = saf.findOrCreateSubdirectory(treeUri, TRASH_DIR_NAME)
                    ?: error("Impossibile creare .iris_trash su SAF")
                val destSizes = saf.listDirectoryChildren(treeUri, trashDocId)
                    .associate { it.name to it.sizeBytes }
                    .toMutableMap()
                val sourceParentDocId = saf.resolveSubdirPath(treeUri, asset.relativeParent)?.first
                    ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                    ?: ""
                val sourceDirId = safDirId(treeUri, sourceParentDocId)
                val destDirId = safDirId(treeUri, trashDocId)
                val movedPairs = ArrayList<Pair<FileRef, FileRef>>(refs.size)

                for (ref in refs) {
                    val srcUri = ref.uriOrPath.toUri()
                    val resolution = CollisionResolver.resolve(
                        sourceFileName = ref.name,
                        sourceSizeBytes = ref.sizeBytes,
                        sourceDirId = sourceDirId,
                        destDirId = destDirId,
                        existingDestSizes = destSizes,
                    )
                    val targetName = when (resolution) {
                        is CollisionResolution.UseTargetName -> resolution.targetName
                        CollisionResolution.SkipIdentical -> "${asset.stem}_${System.currentTimeMillis()}_${ref.name}"
                        CollisionResolution.SameDirectoryBlocked,
                        CollisionResolution.Exhausted -> error("Impossibile spostare ${ref.name} nel cestino")
                    }
                    val dstUri = saf.copyToDocumentVerified(
                        sourceUri = srcUri,
                        destTreeUri = treeUri,
                        destParentDocId = trashDocId,
                        destFileName = targetName,
                        mimeType = guessMimeType(ref.name),
                        expectedSizeBytes = ref.sizeBytes,
                        checkCancelled = {},
                    ) ?: error("Errore copia SAF in .iris_trash per ${ref.name}")
                    saf.deleteDocument(srcUri)
                    destSizes[targetName] = ref.sizeBytes
                    movedPairs += ref to FileRef(
                        name = targetName,
                        uriOrPath = dstUri.toString(),
                        sizeBytes = ref.sizeBytes,
                        modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                    )
                }
                UndoAction.Trashed(asset.id, asset.stem, movedPairs, relativeParent = asset.relativeParent)
            } else {
                error("Spostamento nel cestino richiede l'apertura della cartella")
            }
        }
    }

    suspend fun inspectTrash(treeUri: Uri?, posixDir: File?): TrashStats = withContext(Dispatchers.IO) {
        if (posixDir != null) {
            val trashDir = File(posixDir, TRASH_DIR_NAME)
            if (!trashDir.exists() || !trashDir.isDirectory) return@withContext TrashStats(0, 0L)
            val files = trashDir.listFiles()?.filter { it.isFile }.orEmpty()
            return@withContext TrashStats(files.size, files.sumOf { it.length() })
        }
        if (treeUri != null) {
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@withContext TrashStats(0, 0L)
            val trashDir = saf.listDirectoryChildren(treeUri, rootDocId)
                .firstOrNull { it.isDirectory && it.name == TRASH_DIR_NAME }
                ?: return@withContext TrashStats(0, 0L)
            val files = saf.listDirectoryChildren(treeUri, trashDir.documentId).filter { !it.isDirectory }
            return@withContext TrashStats(files.size, files.sumOf { it.sizeBytes })
        }
        TrashStats(0, 0L)
    }

    suspend fun emptyIrisTrash(treeUri: Uri?, posixDir: File?): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (posixDir != null) {
                val trashDir = File(posixDir, TRASH_DIR_NAME)
                if (!trashDir.exists()) return@runCatching 0
                val files = trashDir.listFiles()?.filter { it.isFile }.orEmpty()
                var deleted = 0
                for (f in files) {
                    if (f.delete()) deleted++
                }
                runCatching { trashDir.delete() }
                deleted
            } else if (treeUri != null) {
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val trashDir = saf.listDirectoryChildren(treeUri, rootDocId)
                    .firstOrNull { it.isDirectory && it.name == TRASH_DIR_NAME }
                    ?: return@runCatching 0
                val files = saf.listDirectoryChildren(treeUri, trashDir.documentId).filter { !it.isDirectory }
                var deleted = 0
                for (f in files) {
                    if (saf.deleteDocument(f.uri)) deleted++
                }
                runCatching { saf.deleteDocument(trashDir.uri) }
                deleted
            } else {
                0
            }
        }
    }

    suspend fun copyOrMoveAssetsToSelected(
        assetsToProcess: List<PhotoAsset>,
        move: Boolean,
        selectedTargetUri: String?,
        treeUri: Uri?,
        posixDir: File?,
        includeXmp: Boolean = false,
    ): Result<SelectedOpResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(assetsToProcess.isNotEmpty()) { "Nessuna foto da elaborare" }
            val dest = resolveSelectedDestination(selectedTargetUri, treeUri, posixDir)
            val adapter = createTargetIoAdapter(dest, treeUri, posixDir)

            var processedCount = 0
            var skippedCount = 0
            val undoActions = ArrayList<UndoAction>(assetsToProcess.size)
            val movedIds = HashSet<Long>()

            val safChildrenCacheByRelParent = HashMap<String, Map<String, SafStorageBackend.SafDocEntry>>()
            fun getSafChildrenForAsset(asset: PhotoAsset): Map<String, SafStorageBackend.SafDocEntry>? {
                if (posixDir != null || treeUri == null || asset.xmpRef != null) return null
                return safChildrenCacheByRelParent.getOrPut(asset.relativeParent) {
                    val parentDocId = saf.resolveSubdirPath(treeUri, asset.relativeParent)?.first
                        ?: return@getOrPut emptyMap()
                    saf.listDirectoryChildren(treeUri, parentDocId)
                        .filter { !it.isDirectory }
                        .associateBy { it.name.lowercase() }
                }
            }

            for (asset in assetsToProcess) {
                val allRefs = collectAllSynchronizedRefs(asset, treeUri, posixDir, getSafChildrenForAsset(asset))
                val refs = if (includeXmp) {
                    allRefs
                } else {
                    allRefs.filterNot { it.name.endsWith(".xmp", ignoreCase = true) }
                }
                if (refs.isEmpty()) continue

                val sourceDirId = adapter.resolveSourceDirId(asset, refs)
                val copiedRefs = ArrayList<FileRef>()
                val existingIdenticalRefs = ArrayList<FileRef>()
                val movedPairs = ArrayList<Pair<FileRef, FileRef>>()
                var anySkipped = false

                for (ref in refs) {
                    val srcSize = adapter.sourceSizeBytes(ref)
                    val resolution = CollisionResolver.resolve(
                        sourceFileName = ref.name,
                        sourceSizeBytes = srcSize,
                        sourceDirId = sourceDirId,
                        destDirId = adapter.destDirId,
                        existingDestSizes = adapter.existingSizes,
                    )
                    when (resolution) {
                        CollisionResolution.SameDirectoryBlocked -> error("La cartella Selezionate coincide con la sorgente")
                        CollisionResolution.SkipIdentical -> {
                            anySkipped = true
                            adapter.findExistingRef(ref.name.lowercase())?.let { existingIdenticalRefs += it }
                            continue
                        }
                        CollisionResolution.Exhausted -> error("Troppe collisioni per ${ref.name}")
                        is CollisionResolution.UseTargetName -> {
                            val dstRef = adapter.copyOrMove(ref, resolution.targetName, move)
                            if (move) movedPairs += ref to dstRef else copiedRefs += dstRef
                        }
                    }
                }

                if (move && movedPairs.isNotEmpty()) {
                    processedCount++
                    movedIds += asset.id
                    undoActions += UndoAction.MovedToSelected(
                        asset.id,
                        asset.stem,
                        movedPairs,
                        relativeParent = asset.relativeParent,
                    )
                } else if (!move && copiedRefs.isNotEmpty()) {
                    processedCount++
                    undoActions += UndoAction.CopiedToSelected(
                        asset.id,
                        asset.stem,
                        (copiedRefs + existingIdenticalRefs).distinctBy { it.uriOrPath },
                    )
                } else if (anySkipped) {
                    skippedCount++
                }
            }

            SelectedOpResult(
                processedAssets = processedCount,
                skippedIdentical = skippedCount,
                undoActions = undoActions,
                movedAssetIds = movedIds,
            )
        }
    }

    suspend fun listTargetEntries(
        selectedTargetUri: String?,
        treeUri: Uri?,
        posixDir: File?,
    ): List<PhotoFileEntry> = withContext(Dispatchers.IO) {
        if (selectedTargetUri.isNullOrBlank()) return@withContext emptyList()
        if (selectedTargetUri == IrisConfig.LOCAL_SELEZIONATE_SENTINEL) {
            if (posixDir != null) {
                val localDir = File(posixDir, DEFAULT_SELECTED_DIR_NAME)
                if (!localDir.exists() || !localDir.isDirectory) return@withContext emptyList()
                return@withContext posix.listDirectoryEntries(localDir)
            }
            if (treeUri != null) {
                val sub = saf.findSubdirectoryReadOnly(treeUri, DEFAULT_SELECTED_DIR_NAME)
                    ?: return@withContext emptyList()
                return@withContext saf.listDirectoryChildren(treeUri, sub.first)
                    .filter { !it.isDirectory && !it.name.startsWith('.') }
                    .map {
                        SimplePhotoFileEntry(
                            name = it.name,
                            uriOrPath = it.uri.toString(),
                            sizeBytes = it.sizeBytes,
                            modifiedTsSeconds = 0L,
                        )
                    }
            }
            return@withContext emptyList()
        }

        val customUri = selectedTargetUri.toUri()
        val customPosix = posix.resolveTreeUri(customUri)
        if (customPosix != null) {
            return@withContext posix.listDirectoryEntries(customPosix)
        }
        saf.listTreeEntries(customUri)
    }

    suspend fun copySingleAssetToTargetVerified(
        asset: PhotoAsset,
        includeJpg: Boolean,
        includeXmp: Boolean,
        latestMetadata: CullingMetadata,
        selectedTargetUri: String,
        treeUri: Uri?,
        posixDir: File?,
        checkCancelled: () -> Unit,
    ): Result<List<FileRef>> = withContext(Dispatchers.IO) {
        runCatching {
            checkCancelled()
            val dest = resolveSelectedDestination(selectedTargetUri, treeUri, posixDir)
            val adapter = createTargetIoAdapter(dest, treeUri, posixDir)
            val mediaRefs = when (asset.kind) {
                AssetKind.RAW_ONLY -> listOfNotNull(asset.rawRef)
                AssetKind.JPG_ONLY -> listOfNotNull(asset.jpgRef)
                AssetKind.RAW_PLUS_JPG -> if (includeJpg) {
                    listOfNotNull(asset.rawRef, asset.jpgRef)
                } else {
                    listOfNotNull(asset.rawRef)
                }
            }
            require(mediaRefs.isNotEmpty()) { "Nessun file media associato per ${asset.stem}" }

            val createdRefs = ArrayList<FileRef>(3)
            val allTargetRefs = ArrayList<FileRef>(3)
            var primaryTargetStem = asset.stem

            try {
                val sourceDirId = adapter.resolveSourceDirId(asset, mediaRefs)
                mediaRefs.forEachIndexed { index, ref ->
                    checkCancelled()
                    val srcSize = adapter.sourceSizeBytes(ref)
                    val resolution = CollisionResolver.resolve(
                        sourceFileName = ref.name,
                        sourceSizeBytes = srcSize,
                        sourceDirId = sourceDirId,
                        destDirId = adapter.destDirId,
                        existingDestSizes = adapter.existingSizes,
                    )
                    val targetRef = when (resolution) {
                        CollisionResolution.SameDirectoryBlocked -> error("La cartella Target coincide con la sorgente")
                        CollisionResolution.Exhausted -> error("Troppe collisioni per ${ref.name}")
                        CollisionResolution.SkipIdentical -> {
                            adapter.findExistingRef(ref.name.lowercase())?.let { allTargetRefs += it }
                            null
                        }
                        is CollisionResolution.UseTargetName -> {
                            val dstRef = adapter.copyVerified(ref, resolution.targetName, srcSize, checkCancelled)
                            createdRefs += dstRef
                            allTargetRefs += dstRef
                            dstRef
                        }
                    }
                    if (index == 0 && targetRef != null) {
                        primaryTargetStem = targetRef.name.substringBeforeLast('.', asset.stem)
                    }
                }

                if (includeXmp) {
                    checkCancelled()
                    val xmpContent = buildUpdatedXmpContent(asset, latestMetadata)
                    val xmpName = "$primaryTargetStem.xmp"
                    adapter.writeXmp(xmpName, xmpContent)?.let { (xmpTargetRef, isNew) ->
                        if (isNew) {
                            createdRefs += xmpTargetRef
                        }
                        allTargetRefs += xmpTargetRef
                    }
                }
            } catch (t: Throwable) {
                for (created in createdRefs) {
                    runCatching {
                        if (storage.isContentUri(created.uriOrPath)) {
                            saf.deleteDocument(created.uriOrPath.toUri())
                        } else {
                            File(created.uriOrPath).delete()
                        }
                    }
                }
                throw t
            }

            allTargetRefs.distinctBy { it.uriOrPath }
        }
    }

    suspend fun syncXmpInTarget(
        asset: PhotoAsset,
        updatedMeta: CullingMetadata,
        currentTargetRefs: List<FileRef>,
        selectedTargetUri: String?,
        treeUri: Uri?,
        posixDir: File?,
    ): FileRef? = withContext(Dispatchers.IO) {
        if (selectedTargetUri.isNullOrBlank()) return@withContext null
        val dest = resolveSelectedDestinationReadOnly(selectedTargetUri, treeUri, posixDir)
            ?: return@withContext null

        val existingXmpRef = currentTargetRefs.firstOrNull { it.name.endsWith(".xmp", ignoreCase = true) }
        val newXml = buildUpdatedXmpContent(asset, updatedMeta, existingOverride = existingXmpRef)
        val primaryTargetStem = currentTargetRefs
            .firstOrNull { !it.name.endsWith(".xmp", ignoreCase = true) }
            ?.name
            ?.substringBeforeLast('.', asset.stem)
            ?: asset.stem
        val targetXmpName = existingXmpRef?.name ?: "$primaryTargetStem.xmp"

        when (dest) {
            is DestTarget.PosixTarget -> {
                val written = posix.writeTextAtomic(dest.dir, targetXmpName, newXml) ?: return@withContext null
                FileRef(
                    name = written.name,
                    uriOrPath = written.absolutePath,
                    sizeBytes = written.length(),
                    modifiedTsSeconds = written.lastModified() / 1000L,
                )
            }
            is DestTarget.SafTarget -> {
                val existingUri = existingXmpRef?.takeIf { storage.isContentUri(it.uriOrPath) }?.let { it.uriOrPath.toUri() }
                val writtenUri = saf.writeOrCreateDocumentInParent(
                    treeUri = dest.treeUri,
                    parentDocId = dest.parentDocId,
                    existingUri = existingUri,
                    fileName = targetXmpName,
                    mimeType = "application/rdf+xml",
                    content = newXml,
                ) ?: return@withContext null
                FileRef(
                    name = targetXmpName,
                    uriOrPath = writtenUri.toString(),
                    sizeBytes = newXml.toByteArray(Charsets.UTF_8).size.toLong(),
                    modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                )
            }
        }
    }

    suspend fun removeTargetRefsVerified(targetRefs: List<FileRef>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var removed = 0
            for (ref in targetRefs) {
                val isXmp = ref.name.endsWith(".xmp", ignoreCase = true)
                if (storage.isContentUri(ref.uriOrPath)) {
                    val uri = ref.uriOrPath.toUri()
                    if (isXmp || ref.sizeBytes <= 0L) {
                        if (saf.deleteDocument(uri)) removed++
                    } else {
                        val currentEntry = saf.querySingleEntry(uri)
                        if (currentEntry != null && (currentEntry.sizeBytes == ref.sizeBytes || currentEntry.sizeBytes == 0L)) {
                            if (saf.deleteDocument(uri)) removed++
                        }
                    }
                } else {
                    val file = File(ref.uriOrPath)
                    if (!file.exists()) continue
                    if (isXmp || ref.sizeBytes <= 0L || file.length() == ref.sizeBytes) {
                        if (file.delete()) removed++
                    }
                }
            }
            removed
        }
    }

    suspend fun undoFileOperation(
        action: UndoAction,
        treeUri: Uri?,
        posixDir: File?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            when (action) {
                is UndoAction.MetadataChange -> Unit
                is UndoAction.CopiedToSelected -> {
                    for (copied in action.copiedRefs) {
                        if (storage.isContentUri(copied.uriOrPath)) {
                            saf.deleteDocument(copied.uriOrPath.toUri())
                        } else {
                            File(copied.uriOrPath).delete()
                        }
                    }
                }
                is UndoAction.DirectPickAndCopy -> {
                    removeTargetRefsVerified(action.copiedRefs).getOrThrow()
                    Unit
                }
                is UndoAction.RemovedFromTarget -> Unit
                is UndoAction.Trashed -> restoreMovedPairs(action.movedRefs, action.relativeParent, treeUri, posixDir)
                is UndoAction.MovedToSelected -> restoreMovedPairs(action.movedRefs, action.relativeParent, treeUri, posixDir)
            }
        }
    }

    fun buildShareRawIntent(asset: PhotoAsset): Intent? {
        val targetRef = asset.rawRef ?: asset.jpgRef ?: return null
        val shareUri = if (storage.isContentUri(targetRef.uriOrPath)) {
            targetRef.uriOrPath.toUri()
        } else {
            val file = File(targetRef.uriOrPath)
            if (!file.exists()) return null
            runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull() ?: return null
        }

        val mime = guessMimeType(targetRef.name)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Apri / Condividi ${targetRef.name}")
    }

    private fun restoreMovedPairs(
        movedRefs: List<Pair<FileRef, FileRef>>,
        relativeParent: String,
        treeUri: Uri?,
        posixDir: File?,
    ) {
        val safDestDocId = if (treeUri != null) {
            saf.resolveSubdirPath(treeUri, relativeParent, createIfMissing = true)?.first
                ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        } else {
            null
        }
        val safDestSizes = if (treeUri != null && safDestDocId != null) {
            saf.listDirectoryChildren(treeUri, safDestDocId)
                .filter { !it.isDirectory }
                .associate { it.name to it.sizeBytes }
                .toMutableMap()
        } else {
            null
        }

        for ((origRef, currentRef) in movedRefs) {
            val currentIsSaf = storage.isContentUri(currentRef.uriOrPath)
            val origIsSaf = storage.isContentUri(origRef.uriOrPath)

            if (!currentIsSaf && !origIsSaf) {
                val src = File(currentRef.uriOrPath)
                val dst = File(origRef.uriOrPath)
                if (src.exists()) {
                    dst.parentFile?.mkdirs()
                    movePosixFile(src, dst)
                }
            } else if (treeUri != null && currentIsSaf && safDestDocId != null && safDestSizes != null) {
                val resolution = CollisionResolver.resolve(
                    sourceFileName = origRef.name,
                    sourceSizeBytes = currentRef.sizeBytes,
                    sourceDirId = "trash",
                    destDirId = "restore",
                    existingDestSizes = safDestSizes,
                )
                when (resolution) {
                    CollisionResolution.SkipIdentical -> {
                        saf.deleteDocument(currentRef.uriOrPath.toUri())
                    }
                    is CollisionResolution.UseTargetName -> {
                        val restoredUri = saf.copyToDocumentVerified(
                            sourceUri = currentRef.uriOrPath.toUri(),
                            destTreeUri = treeUri,
                            destParentDocId = safDestDocId,
                            destFileName = resolution.targetName,
                            mimeType = guessMimeType(resolution.targetName),
                            expectedSizeBytes = currentRef.sizeBytes,
                            checkCancelled = {},
                        )
                        if (restoredUri != null) {
                            safDestSizes[resolution.targetName] = currentRef.sizeBytes
                            saf.deleteDocument(currentRef.uriOrPath.toUri())
                        }
                    }
                    CollisionResolution.SameDirectoryBlocked,
                    CollisionResolution.Exhausted -> Unit
                }
            } else if (posixDir != null && currentIsSaf) {
                val targetDir = if (relativeParent.isEmpty()) posixDir else File(posixDir, relativeParent)
                val dst = File(targetDir, origRef.name)
                copySafUriToPosixFile(currentRef.uriOrPath.toUri(), dst)
                saf.deleteDocument(currentRef.uriOrPath.toUri())
            }
        }
    }

    private fun collectAllSynchronizedRefs(
        asset: PhotoAsset,
        treeUri: Uri?,
        posixDir: File?,
        preloadedSafChildrenByLowerName: Map<String, SafStorageBackend.SafDocEntry>? = null,
    ): List<FileRef> {
        val refs = asset.allAssociatedRefs().toMutableList()
        if (asset.xmpRef == null) {
            val mediaPosixDir = resolveMediaPosixDir(asset, posixDir)
            if (mediaPosixDir != null) {
                val stemXmp = File(mediaPosixDir, "${asset.stem}.xmp")
                val rawXmp = asset.rawRef?.let { File(mediaPosixDir, "${it.name}.xmp") }
                val runtimeXmp = listOfNotNull(stemXmp, rawXmp).firstOrNull { it.exists() && it.isFile }
                if (runtimeXmp != null) {
                    refs += FileRef(
                        name = runtimeXmp.name,
                        uriOrPath = runtimeXmp.absolutePath,
                        sizeBytes = runtimeXmp.length(),
                        modifiedTsSeconds = runtimeXmp.lastModified() / 1000L,
                    )
                }
            } else if (treeUri != null) {
                val candidates = listOfNotNull(
                    "${asset.stem}.xmp".lowercase(),
                    asset.rawRef?.let { "${it.name}.xmp".lowercase() },
                )
                val found = if (preloadedSafChildrenByLowerName != null) {
                    candidates.firstNotNullOfOrNull { preloadedSafChildrenByLowerName[it] }
                } else {
                    val parentDocId = saf.resolveSubdirPath(treeUri, asset.relativeParent)?.first
                        ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                    if (parentDocId != null) {
                        val candidateSet = candidates.toSet()
                        saf.listDirectoryChildren(treeUri, parentDocId)
                            .firstOrNull { !it.isDirectory && it.name.lowercase() in candidateSet }
                    } else null
                }
                if (found != null) {
                    refs += FileRef(
                        name = found.name,
                        uriOrPath = found.uri.toString(),
                        sizeBytes = found.sizeBytes,
                        modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                    )
                }
            }
        }
        return refs.distinctBy { it.uriOrPath }
    }

    private sealed interface DestTarget {
        data class PosixTarget(val dir: File) : DestTarget
        data class SafTarget(val treeUri: Uri, val parentDocId: String) : DestTarget
    }

    private fun resolveMediaPosixDir(asset: PhotoAsset, rootPosixDir: File?): File? {
        val mediaRef = asset.rawRef ?: asset.jpgRef
        if (mediaRef != null && !storage.isContentUri(mediaRef.uriOrPath)) {
            return File(mediaRef.uriOrPath).parentFile ?: rootPosixDir
        }
        if (rootPosixDir != null) {
            return if (asset.relativeParent.isEmpty()) {
                rootPosixDir
            } else {
                File(rootPosixDir, asset.relativeParent)
            }
        }
        return null
    }

    private fun safDirId(treeUri: Uri, docId: String): String =
        "${treeUri.authority.orEmpty()}|$docId"

    private interface TargetIoAdapter {
        val destDirId: String
        val existingSizes: MutableMap<String, Long>
        fun resolveSourceDirId(asset: PhotoAsset, refs: List<FileRef>): String
        fun sourceSizeBytes(ref: FileRef): Long
        fun findExistingRef(lowerName: String): FileRef?
        fun copyVerified(
            srcRef: FileRef,
            targetName: String,
            expectedSizeBytes: Long,
            checkCancelled: () -> Unit,
        ): FileRef
        fun copyOrMove(srcRef: FileRef, targetName: String, move: Boolean): FileRef
        fun writeXmp(xmpName: String, content: String): Pair<FileRef, Boolean>?
    }

    private fun createTargetIoAdapter(
        dest: DestTarget,
        treeUri: Uri?,
        posixDir: File?,
    ): TargetIoAdapter = when (dest) {
        is DestTarget.PosixTarget -> PosixTargetAdapter(dest.dir, posixDir)
        is DestTarget.SafTarget -> SafTargetAdapter(dest.treeUri, dest.parentDocId, treeUri)
    }

    private inner class PosixTargetAdapter(
        private val dir: File,
        private val rootPosixDir: File?,
    ) : TargetIoAdapter {
        init {
            dir.mkdirs()
        }

        private val initialFiles = dir.listFiles()?.filter { it.isFile }.orEmpty()
        override val destDirId: String = dir.absolutePath
        override val existingSizes: MutableMap<String, Long> =
            initialFiles.associate { it.name to it.length() }.toMutableMap()
        private val existingByLowerName =
            initialFiles.associateBy { it.name.lowercase() }.toMutableMap()

        override fun resolveSourceDirId(asset: PhotoAsset, refs: List<FileRef>): String =
            refs.firstOrNull { !storage.isContentUri(it.uriOrPath) }
                ?.let { File(it.uriOrPath).parentFile?.absolutePath }
                ?: resolveMediaPosixDir(asset, rootPosixDir)?.absolutePath
                ?: ""

        override fun sourceSizeBytes(ref: FileRef): Long =
            if (!storage.isContentUri(ref.uriOrPath)) File(ref.uriOrPath).length() else ref.sizeBytes

        override fun findExistingRef(lowerName: String): FileRef? =
            existingByLowerName[lowerName]?.let { existing ->
                FileRef(
                    name = existing.name,
                    uriOrPath = existing.absolutePath,
                    sizeBytes = existing.length(),
                    modifiedTsSeconds = existing.lastModified() / 1000L,
                )
            }

        override fun copyVerified(
            srcRef: FileRef,
            targetName: String,
            expectedSizeBytes: Long,
            checkCancelled: () -> Unit,
        ): FileRef {
            val srcFile = if (!storage.isContentUri(srcRef.uriOrPath)) File(srcRef.uriOrPath) else null
            val dstFile = File(dir, targetName)
            copyPosixOrSafToPosixAtomicVerified(
                srcRef = srcRef,
                srcFile = srcFile,
                dstFile = dstFile,
                expectedSizeBytes = expectedSizeBytes,
                checkCancelled = checkCancelled,
            )
            return recordFile(targetName, dstFile)
        }

        override fun copyOrMove(srcRef: FileRef, targetName: String, move: Boolean): FileRef {
            val srcFile = if (!storage.isContentUri(srcRef.uriOrPath)) File(srcRef.uriOrPath) else null
            val dstFile = File(dir, targetName)
            if (srcFile != null) {
                if (move) movePosixFile(srcFile, dstFile)
                else copyPosixFile(srcFile, dstFile)
            } else {
                copySafUriToPosixFile(srcRef.uriOrPath.toUri(), dstFile)
                if (move) saf.deleteDocument(srcRef.uriOrPath.toUri())
            }
            return recordFile(targetName, dstFile)
        }

        override fun writeXmp(xmpName: String, content: String): Pair<FileRef, Boolean>? {
            val alreadyExists = existingByLowerName.containsKey(xmpName.lowercase())
            val written = posix.writeTextAtomic(dir, xmpName, content) ?: return null
            val ref = recordFile(written.name, written)
            return ref to !alreadyExists
        }

        private fun recordFile(name: String, file: File): FileRef {
            existingSizes[name] = file.length()
            existingByLowerName[name.lowercase()] = file
            return FileRef(
                name = name,
                uriOrPath = file.absolutePath,
                sizeBytes = file.length(),
                modifiedTsSeconds = file.lastModified() / 1000L,
            )
        }
    }

    private inner class SafTargetAdapter(
        private val destTreeUri: Uri,
        private val destParentDocId: String,
        private val sourceTreeUri: Uri?,
    ) : TargetIoAdapter {
        private val initialChildren = saf.listDirectoryChildren(destTreeUri, destParentDocId)
            .filter { !it.isDirectory }
        override val destDirId: String = safDirId(destTreeUri, destParentDocId)
        override val existingSizes: MutableMap<String, Long> =
            initialChildren.associate { it.name to it.sizeBytes }.toMutableMap()
        private val existingByLowerName =
            initialChildren.associateBy { it.name.lowercase() }

        override fun resolveSourceDirId(asset: PhotoAsset, refs: List<FileRef>): String {
            val sourceParentDocId = if (sourceTreeUri != null) {
                saf.resolveSubdirPath(sourceTreeUri, asset.relativeParent)?.first
                    ?: runCatching { DocumentsContract.getTreeDocumentId(sourceTreeUri) }.getOrNull()
                    ?: ""
            } else ""
            return if (sourceTreeUri != null) safDirId(sourceTreeUri, sourceParentDocId) else "single"
        }

        override fun sourceSizeBytes(ref: FileRef): Long = ref.sizeBytes

        override fun findExistingRef(lowerName: String): FileRef? =
            existingByLowerName[lowerName]?.let { existing ->
                FileRef(
                    name = existing.name,
                    uriOrPath = existing.uri.toString(),
                    sizeBytes = existing.sizeBytes,
                    modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                )
            }

        override fun copyVerified(
            srcRef: FileRef,
            targetName: String,
            expectedSizeBytes: Long,
            checkCancelled: () -> Unit,
        ): FileRef = copyInternal(srcRef, targetName, move = false, expectedSizeBytes, checkCancelled)

        override fun copyOrMove(srcRef: FileRef, targetName: String, move: Boolean): FileRef =
            copyInternal(srcRef, targetName, move = move, expectedSizeBytes = srcRef.sizeBytes, checkCancelled = {})

        private fun copyInternal(
            srcRef: FileRef,
            targetName: String,
            move: Boolean,
            expectedSizeBytes: Long,
            checkCancelled: () -> Unit,
        ): FileRef {
            val mime = guessMimeType(srcRef.name)
            val dstUri = if (storage.isContentUri(srcRef.uriOrPath)) {
                saf.copyToDocumentVerified(
                    sourceUri = srcRef.uriOrPath.toUri(),
                    destTreeUri = destTreeUri,
                    destParentDocId = destParentDocId,
                    destFileName = targetName,
                    mimeType = mime,
                    expectedSizeBytes = expectedSizeBytes,
                    checkCancelled = checkCancelled,
                )
            } else {
                saf.copyPosixFileToDocumentVerified(
                    sourceFile = File(srcRef.uriOrPath),
                    destTreeUri = destTreeUri,
                    destParentDocId = destParentDocId,
                    destFileName = targetName,
                    mimeType = mime,
                    expectedSizeBytes = expectedSizeBytes,
                    checkCancelled = checkCancelled,
                )
            } ?: error("Errore scrittura SAF per ${srcRef.name}")

            if (move) {
                if (storage.isContentUri(srcRef.uriOrPath)) {
                    saf.deleteDocument(srcRef.uriOrPath.toUri())
                } else {
                    File(srcRef.uriOrPath).delete()
                }
            }
            existingSizes[targetName] = expectedSizeBytes
            return FileRef(
                name = targetName,
                uriOrPath = dstUri.toString(),
                sizeBytes = expectedSizeBytes,
                modifiedTsSeconds = System.currentTimeMillis() / 1000L,
            )
        }

        override fun writeXmp(xmpName: String, content: String): Pair<FileRef, Boolean>? {
            val existingUri = existingByLowerName[xmpName.lowercase()]?.uri
            val writtenUri = saf.writeOrCreateDocumentInParent(
                treeUri = destTreeUri,
                parentDocId = destParentDocId,
                existingUri = existingUri,
                fileName = xmpName,
                mimeType = "application/rdf+xml",
                content = content,
            ) ?: return null
            val ref = FileRef(
                name = xmpName,
                uriOrPath = writtenUri.toString(),
                sizeBytes = content.toByteArray(Charsets.UTF_8).size.toLong(),
                modifiedTsSeconds = System.currentTimeMillis() / 1000L,
            )
            return ref to (existingUri == null)
        }
    }

    private fun resolveSelectedDestinationReadOnly(
        selectedTargetUri: String?,
        currentTreeUri: Uri?,
        currentPosixDir: File?,
    ): DestTarget? {
        if (!selectedTargetUri.isNullOrBlank() && selectedTargetUri != IrisConfig.LOCAL_SELEZIONATE_SENTINEL) {
            val customUri = selectedTargetUri.toUri()
            val customPosix = posix.resolveTreeUri(customUri)
            if (customPosix != null) {
                return customPosix.takeIf { it.exists() && it.isDirectory }?.let { DestTarget.PosixTarget(it) }
            }
            val docId = runCatching { DocumentsContract.getTreeDocumentId(customUri) }.getOrNull() ?: return null
            return DestTarget.SafTarget(customUri, docId)
        }

        if (currentPosixDir != null) {
            val localDir = File(currentPosixDir, DEFAULT_SELECTED_DIR_NAME)
            return localDir.takeIf { it.exists() && it.isDirectory }?.let { DestTarget.PosixTarget(it) }
        }
        if (currentTreeUri != null) {
            val sub = saf.findSubdirectoryReadOnly(currentTreeUri, DEFAULT_SELECTED_DIR_NAME) ?: return null
            return DestTarget.SafTarget(currentTreeUri, sub.first)
        }
        return null
    }

    private fun resolveSelectedDestination(
        selectedTargetUri: String?,
        currentTreeUri: Uri?,
        currentPosixDir: File?,
    ): DestTarget {
        if (!selectedTargetUri.isNullOrBlank() && selectedTargetUri != IrisConfig.LOCAL_SELEZIONATE_SENTINEL) {
            val customUri = selectedTargetUri.toUri()
            val customPosix = posix.resolveTreeUri(customUri)
            if (customPosix != null) {
                return DestTarget.PosixTarget(customPosix)
            }
            val docId = DocumentsContract.getTreeDocumentId(customUri)
            return DestTarget.SafTarget(customUri, docId)
        }

        if (currentPosixDir != null) {
            return DestTarget.PosixTarget(File(currentPosixDir, DEFAULT_SELECTED_DIR_NAME))
        }
        if (currentTreeUri != null) {
            val (docId, _) = saf.findOrCreateSubdirectory(currentTreeUri, DEFAULT_SELECTED_DIR_NAME)
                ?: error("Impossibile creare cartella $DEFAULT_SELECTED_DIR_NAME su SAF")
            return DestTarget.SafTarget(currentTreeUri, docId)
        }
        error("Nessuna cartella di destinazione Selezionate disponibile")
    }

    private fun copyPosixOrSafToPosixAtomicVerified(
        srcRef: FileRef,
        srcFile: File?,
        dstFile: File,
        expectedSizeBytes: Long,
        checkCancelled: () -> Unit,
    ) {
        dstFile.parentFile?.mkdirs()
        val tmpFile = File(dstFile.parentFile, ".${dstFile.name}.iris_tmp")
        var completed = false
        try {
            val inputStream = if (srcFile != null) {
                srcFile.inputStream()
            } else {
                context.contentResolver.openInputStream(srcRef.uriOrPath.toUri())
                    ?: error("Impossibile leggere file SAF: ${srcRef.name}")
            }
            val writtenBytes = inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        checkCancelled()
                        val n = input.read(buffer)
                        if (n <= 0) break
                        output.write(buffer, 0, n)
                        total += n
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                    total
                }
            }
            if (expectedSizeBytes > 0L && writtenBytes != expectedSizeBytes) {
                error("Verifica dimensione fallita per ${srcRef.name} ($writtenBytes != $expectedSizeBytes)")
            }
            if (dstFile.exists()) {
                dstFile.delete()
            }
            if (!tmpFile.renameTo(dstFile)) {
                error("Impossibile finalizzare il file ${dstFile.name}")
            }
            if (expectedSizeBytes > 0L && dstFile.length() != expectedSizeBytes) {
                error("Verifica finale su disco fallita per ${dstFile.name}")
            }
            completed = true
        } finally {
            if (!completed) {
                runCatching { tmpFile.delete() }
            }
        }
    }

    private fun listPosixSizes(dir: File): Map<String, Long> =
        dir.listFiles()?.filter { it.isFile }?.associate { it.name to it.length() }.orEmpty()

    private fun copyPosixFile(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        src.inputStream().use { input ->
            FileOutputStream(dst).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
                output.flush()
                runCatching { output.fd.sync() }
            }
        }
    }

    private fun movePosixFile(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return
        copyPosixFile(src, dst)
        if (!src.delete()) {
            error("Impossibile eliminare il file sorgente dopo la copia: ${src.name}")
        }
    }

    private fun copySafUriToPosixFile(srcUri: Uri, dst: File) {
        dst.parentFile?.mkdirs()
        val ok = context.contentResolver.openInputStream(srcUri)?.use { input ->
            FileOutputStream(dst).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
                output.flush()
                runCatching { output.fd.sync() }
                true
            }
        } ?: false
        if (!ok) error("Impossibile leggere file SAF")
    }

    private fun guessMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "dng" -> "image/x-adobe-dng"
        "raf" -> "image/x-fuji-raf"
        "arw" -> "image/x-sony-arw"
        "nef" -> "image/x-nikon-nef"
        "cr2" -> "image/x-canon-cr2"
        "cr3" -> "image/x-canon-cr3"
        "orf" -> "image/x-olympus-orf"
        "rw2" -> "image/x-panasonic-rw2"
        "pef" -> "image/x-pentax-pef"
        "srw" -> "image/x-samsung-srw"
        "xmp" -> "application/rdf+xml"
        else -> "application/octet-stream"
    }

    companion object {
        const val TRASH_DIR_NAME = ".iris_trash"
        const val DEFAULT_SELECTED_DIR_NAME = "Selezionate"
    }
}
