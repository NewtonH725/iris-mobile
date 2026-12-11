package io.github.newtonh725.irismobile.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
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

    suspend fun writeXmpAtomic(
        asset: PhotoAsset,
        updated: CullingMetadata,
        treeUri: Uri?,
        posixDir: File?,
    ): FileRef? = withContext(Dispatchers.IO) {
        val existingRef = asset.xmpRef
        val existingXml = existingRef?.let {
            if (storage.isContentUri(it.uriOrPath)) saf.readText(Uri.parse(it.uriOrPath))
            else posix.readText(it.uriOrPath)
        }
        val newXml = XmpCodec.updateOrCreate(existingXml, updated)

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
            val existingUri = existingRef?.takeIf { storage.isContentUri(it.uriOrPath) }?.let { Uri.parse(it.uriOrPath) }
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
                    val srcUri = Uri.parse(ref.uriOrPath)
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
    ): Result<SelectedOpResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(assetsToProcess.isNotEmpty()) { "Nessuna foto da elaborare" }
            val dest = resolveSelectedDestination(selectedTargetUri, treeUri, posixDir)

            var processedCount = 0
            var skippedCount = 0
            val undoActions = ArrayList<UndoAction>(assetsToProcess.size)
            val movedIds = HashSet<Long>()

            val destSizes: MutableMap<String, Long>
            val existingPosixByLowerName: MutableMap<String, File>
            val existingSafByLowerName: MutableMap<String, SafStorageBackend.SafDocEntry>
            when (dest) {
                is DestTarget.PosixTarget -> {
                    dest.dir.mkdirs()
                    val files = dest.dir.listFiles()?.filter { it.isFile }.orEmpty()
                    destSizes = files.associate { it.name to it.length() }.toMutableMap()
                    existingPosixByLowerName = files.associateBy { it.name.lowercase() }.toMutableMap()
                    existingSafByLowerName = HashMap()
                }
                is DestTarget.SafTarget -> {
                    val children = saf.listDirectoryChildren(dest.treeUri, dest.parentDocId)
                        .filter { !it.isDirectory }
                    destSizes = children.associate { it.name to it.sizeBytes }.toMutableMap()
                    existingPosixByLowerName = HashMap()
                    existingSafByLowerName = children.associateBy { it.name.lowercase() }.toMutableMap()
                }
            }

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
                val refs = collectAllSynchronizedRefs(asset, treeUri, posixDir, getSafChildrenForAsset(asset))
                if (refs.isEmpty()) continue

                when (dest) {
                    is DestTarget.PosixTarget -> {
                        val sourceDirId = refs.firstOrNull { !storage.isContentUri(it.uriOrPath) }
                            ?.let { File(it.uriOrPath).parentFile?.absolutePath }
                            ?: resolveMediaPosixDir(asset, posixDir)?.absolutePath
                            ?: ""
                        val copiedRefs = ArrayList<FileRef>()
                        val existingIdenticalRefs = ArrayList<FileRef>()
                        val movedPairs = ArrayList<Pair<FileRef, FileRef>>()
                        var anySkipped = false

                        for (ref in refs) {
                            val srcFile = if (!storage.isContentUri(ref.uriOrPath)) File(ref.uriOrPath) else null
                            val srcSize = srcFile?.length() ?: ref.sizeBytes
                            val resolution = CollisionResolver.resolve(
                                sourceFileName = ref.name,
                                sourceSizeBytes = srcSize,
                                sourceDirId = sourceDirId,
                                destDirId = dest.dir.absolutePath,
                                existingDestSizes = destSizes,
                            )
                            when (resolution) {
                                CollisionResolution.SameDirectoryBlocked -> error("La cartella Selezionate coincide con la sorgente")
                                CollisionResolution.SkipIdentical -> {
                                    anySkipped = true
                                    existingPosixByLowerName[ref.name.lowercase()]?.let { existing ->
                                        existingIdenticalRefs += FileRef(
                                            name = existing.name,
                                            uriOrPath = existing.absolutePath,
                                            sizeBytes = existing.length(),
                                            modifiedTsSeconds = existing.lastModified() / 1000L,
                                        )
                                    }
                                    continue
                                }
                                CollisionResolution.Exhausted -> error("Troppe collisioni per ${ref.name}")
                                is CollisionResolution.UseTargetName -> {
                                    val dstFile = File(dest.dir, resolution.targetName)
                                    if (srcFile != null) {
                                        if (move) movePosixFile(srcFile, dstFile)
                                        else copyPosixFile(srcFile, dstFile)
                                    } else {
                                        copySafUriToPosixFile(Uri.parse(ref.uriOrPath), dstFile)
                                        if (move) saf.deleteDocument(Uri.parse(ref.uriOrPath))
                                    }
                                    destSizes[resolution.targetName] = dstFile.length()
                                    existingPosixByLowerName[resolution.targetName.lowercase()] = dstFile
                                    val dstRef = FileRef(
                                        name = resolution.targetName,
                                        uriOrPath = dstFile.absolutePath,
                                        sizeBytes = dstFile.length(),
                                        modifiedTsSeconds = dstFile.lastModified() / 1000L,
                                    )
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

                    is DestTarget.SafTarget -> {
                        val sourceParentDocId = if (treeUri != null) {
                            saf.resolveSubdirPath(treeUri, asset.relativeParent)?.first
                                ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                                ?: ""
                        } else ""
                        val sourceDirId = if (treeUri != null) safDirId(treeUri, sourceParentDocId) else "single"
                        val destDirId = safDirId(dest.treeUri, dest.parentDocId)
                        val copiedRefs = ArrayList<FileRef>()
                        val existingIdenticalRefs = ArrayList<FileRef>()
                        val movedPairs = ArrayList<Pair<FileRef, FileRef>>()
                        var anySkipped = false

                        for (ref in refs) {
                            val resolution = CollisionResolver.resolve(
                                sourceFileName = ref.name,
                                sourceSizeBytes = ref.sizeBytes,
                                sourceDirId = sourceDirId,
                                destDirId = destDirId,
                                existingDestSizes = destSizes,
                            )
                            when (resolution) {
                                CollisionResolution.SameDirectoryBlocked -> error("La cartella Selezionate coincide con la sorgente")
                                CollisionResolution.SkipIdentical -> {
                                    anySkipped = true
                                    existingSafByLowerName[ref.name.lowercase()]?.let { existing ->
                                        existingIdenticalRefs += FileRef(
                                            name = existing.name,
                                            uriOrPath = existing.uri.toString(),
                                            sizeBytes = existing.sizeBytes,
                                            modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                                        )
                                    }
                                    continue
                                }
                                CollisionResolution.Exhausted -> error("Troppe collisioni per ${ref.name}")
                                is CollisionResolution.UseTargetName -> {
                                    val mime = guessMimeType(ref.name)
                                    val dstUri = if (storage.isContentUri(ref.uriOrPath)) {
                                        saf.copyToDocumentVerified(
                                            sourceUri = Uri.parse(ref.uriOrPath),
                                            destTreeUri = dest.treeUri,
                                            destParentDocId = dest.parentDocId,
                                            destFileName = resolution.targetName,
                                            mimeType = mime,
                                            expectedSizeBytes = ref.sizeBytes,
                                            checkCancelled = {},
                                        )
                                    } else {
                                        saf.copyPosixFileToDocumentVerified(
                                            sourceFile = File(ref.uriOrPath),
                                            destTreeUri = dest.treeUri,
                                            destParentDocId = dest.parentDocId,
                                            destFileName = resolution.targetName,
                                            mimeType = mime,
                                            expectedSizeBytes = ref.sizeBytes,
                                            checkCancelled = {},
                                        )
                                    } ?: error("Errore scrittura SAF per ${ref.name}")

                                    if (move) {
                                        if (storage.isContentUri(ref.uriOrPath)) {
                                            saf.deleteDocument(Uri.parse(ref.uriOrPath))
                                        } else {
                                            File(ref.uriOrPath).delete()
                                        }
                                    }
                                    destSizes[resolution.targetName] = ref.sizeBytes
                                    val dstRef = FileRef(
                                        name = resolution.targetName,
                                        uriOrPath = dstUri.toString(),
                                        sizeBytes = ref.sizeBytes,
                                        modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                                    )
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

        val customUri = Uri.parse(selectedTargetUri)
        val customPosix = posix.resolveTreeUri(customUri)
        if (customPosix != null) {
            return@withContext posix.listDirectoryEntries(customPosix)
        }
        saf.listTreeEntries(customUri)
    }

    suspend fun copySingleAssetToTargetVerified(
        asset: PhotoAsset,
        includeJpg: Boolean,
        latestMetadata: CullingMetadata,
        selectedTargetUri: String,
        treeUri: Uri?,
        posixDir: File?,
        checkCancelled: () -> Unit,
    ): Result<List<FileRef>> = withContext(Dispatchers.IO) {
        runCatching {
            checkCancelled()
            val dest = resolveSelectedDestination(selectedTargetUri, treeUri, posixDir)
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
                when (dest) {
                    is DestTarget.PosixTarget -> {
                        dest.dir.mkdirs()
                        val sourceDirId = mediaRefs.firstOrNull { !storage.isContentUri(it.uriOrPath) }
                            ?.let { File(it.uriOrPath).parentFile?.absolutePath }
                            ?: resolveMediaPosixDir(asset, posixDir)?.absolutePath
                            ?: ""
                        val existingFiles = dest.dir.listFiles()?.filter { it.isFile }.orEmpty()
                        val destSizes = existingFiles.associate { it.name to it.length() }.toMutableMap()
                        val existingByLowerName = existingFiles.associateBy { it.name.lowercase() }

                        mediaRefs.forEachIndexed { index, ref ->
                            checkCancelled()
                            val srcFile = if (!storage.isContentUri(ref.uriOrPath)) File(ref.uriOrPath) else null
                            val srcSize = srcFile?.length() ?: ref.sizeBytes
                            val resolution = CollisionResolver.resolve(
                                sourceFileName = ref.name,
                                sourceSizeBytes = srcSize,
                                sourceDirId = sourceDirId,
                                destDirId = dest.dir.absolutePath,
                                existingDestSizes = destSizes,
                            )
                            val targetFile = when (resolution) {
                                CollisionResolution.SameDirectoryBlocked -> error("La cartella Target coincide con la sorgente")
                                CollisionResolution.Exhausted -> error("Troppe collisioni per ${ref.name}")
                                CollisionResolution.SkipIdentical -> {
                                    val existing = existingByLowerName[ref.name.lowercase()]
                                    if (existing != null) {
                                        allTargetRefs += FileRef(
                                            name = existing.name,
                                            uriOrPath = existing.absolutePath,
                                            sizeBytes = existing.length(),
                                            modifiedTsSeconds = existing.lastModified() / 1000L,
                                        )
                                    }
                                    null
                                }
                                is CollisionResolution.UseTargetName -> {
                                    val dstFile = File(dest.dir, resolution.targetName)
                                    copyPosixOrSafToPosixAtomicVerified(
                                        srcRef = ref,
                                        srcFile = srcFile,
                                        dstFile = dstFile,
                                        expectedSizeBytes = srcSize,
                                        checkCancelled = checkCancelled,
                                    )
                                    destSizes[resolution.targetName] = dstFile.length()
                                    val dstRef = FileRef(
                                        name = resolution.targetName,
                                        uriOrPath = dstFile.absolutePath,
                                        sizeBytes = dstFile.length(),
                                        modifiedTsSeconds = dstFile.lastModified() / 1000L,
                                    )
                                    createdRefs += dstRef
                                    allTargetRefs += dstRef
                                    dstRef
                                }
                            }
                            if (index == 0 && targetFile != null) {
                                primaryTargetStem = targetFile.name.substringBeforeLast('.', asset.stem)
                            }
                        }

                        if (asset.xmpRef != null || latestMetadata != CullingMetadata()) {
                            checkCancelled()
                            val existingXml = asset.xmpRef?.let {
                                if (storage.isContentUri(it.uriOrPath)) saf.readText(Uri.parse(it.uriOrPath))
                                else posix.readText(it.uriOrPath)
                            }
                            val xmpContent = XmpCodec.updateOrCreate(existingXml, latestMetadata)
                            val xmpName = "$primaryTargetStem.xmp"
                            val xmpAlreadyExists = existingByLowerName.containsKey(xmpName.lowercase())
                            val writtenXmp = posix.writeTextAtomic(dest.dir, xmpName, xmpContent)
                            if (writtenXmp != null) {
                                val xmpTargetRef = FileRef(
                                    name = writtenXmp.name,
                                    uriOrPath = writtenXmp.absolutePath,
                                    sizeBytes = writtenXmp.length(),
                                    modifiedTsSeconds = writtenXmp.lastModified() / 1000L,
                                )
                                if (!xmpAlreadyExists) {
                                    createdRefs += xmpTargetRef
                                }
                                allTargetRefs += xmpTargetRef
                            }
                        }
                    }

                    is DestTarget.SafTarget -> {
                        val sourceParentDocId = if (treeUri != null) {
                            saf.resolveSubdirPath(treeUri, asset.relativeParent)?.first
                                ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                                ?: ""
                        } else ""
                        val sourceDirId = if (treeUri != null) safDirId(treeUri, sourceParentDocId) else "single"
                        val destDirId = safDirId(dest.treeUri, dest.parentDocId)
                        val existingChildren = saf.listDirectoryChildren(dest.treeUri, dest.parentDocId)
                            .filter { !it.isDirectory }
                        val destSizes = existingChildren.associate { it.name to it.sizeBytes }.toMutableMap()
                        val existingByLowerName = existingChildren.associateBy { it.name.lowercase() }

                        mediaRefs.forEachIndexed { index, ref ->
                            checkCancelled()
                            val resolution = CollisionResolver.resolve(
                                sourceFileName = ref.name,
                                sourceSizeBytes = ref.sizeBytes,
                                sourceDirId = sourceDirId,
                                destDirId = destDirId,
                                existingDestSizes = destSizes,
                            )
                            val targetRef = when (resolution) {
                                CollisionResolution.SameDirectoryBlocked -> error("La cartella Target coincide con la sorgente")
                                CollisionResolution.Exhausted -> error("Troppe collisioni per ${ref.name}")
                                CollisionResolution.SkipIdentical -> {
                                    val existing = existingByLowerName[ref.name.lowercase()]
                                    if (existing != null) {
                                        allTargetRefs += FileRef(
                                            name = existing.name,
                                            uriOrPath = existing.uri.toString(),
                                            sizeBytes = existing.sizeBytes,
                                            modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                                        )
                                    }
                                    null
                                }
                                is CollisionResolution.UseTargetName -> {
                                    val mime = guessMimeType(ref.name)
                                    val dstUri = if (storage.isContentUri(ref.uriOrPath)) {
                                        saf.copyToDocumentVerified(
                                            sourceUri = Uri.parse(ref.uriOrPath),
                                            destTreeUri = dest.treeUri,
                                            destParentDocId = dest.parentDocId,
                                            destFileName = resolution.targetName,
                                            mimeType = mime,
                                            expectedSizeBytes = ref.sizeBytes,
                                            checkCancelled = checkCancelled,
                                        )
                                    } else {
                                        saf.copyPosixFileToDocumentVerified(
                                            sourceFile = File(ref.uriOrPath),
                                            destTreeUri = dest.treeUri,
                                            destParentDocId = dest.parentDocId,
                                            destFileName = resolution.targetName,
                                            mimeType = mime,
                                            expectedSizeBytes = ref.sizeBytes,
                                            checkCancelled = checkCancelled,
                                        )
                                    } ?: error("Errore scrittura SAF per ${ref.name}")

                                    destSizes[resolution.targetName] = ref.sizeBytes
                                    val dstRef = FileRef(
                                        name = resolution.targetName,
                                        uriOrPath = dstUri.toString(),
                                        sizeBytes = ref.sizeBytes,
                                        modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                                    )
                                    createdRefs += dstRef
                                    allTargetRefs += dstRef
                                    dstRef
                                }
                            }
                            if (index == 0 && targetRef != null) {
                                primaryTargetStem = targetRef.name.substringBeforeLast('.', asset.stem)
                            }
                        }

                        if (asset.xmpRef != null || latestMetadata != CullingMetadata()) {
                            checkCancelled()
                            val existingXml = asset.xmpRef?.let {
                                if (storage.isContentUri(it.uriOrPath)) saf.readText(Uri.parse(it.uriOrPath))
                                else posix.readText(it.uriOrPath)
                            }
                            val xmpContent = XmpCodec.updateOrCreate(existingXml, latestMetadata)
                            val xmpName = "$primaryTargetStem.xmp"
                            val existingTargetXmpUri = existingByLowerName[xmpName.lowercase()]?.uri
                            val writtenUri = saf.writeOrCreateDocumentInParent(
                                treeUri = dest.treeUri,
                                parentDocId = dest.parentDocId,
                                existingUri = existingTargetXmpUri,
                                fileName = xmpName,
                                mimeType = "application/rdf+xml",
                                content = xmpContent,
                            )
                            if (writtenUri != null) {
                                val xmpTargetRef = FileRef(
                                    name = xmpName,
                                    uriOrPath = writtenUri.toString(),
                                    sizeBytes = xmpContent.toByteArray(Charsets.UTF_8).size.toLong(),
                                    modifiedTsSeconds = System.currentTimeMillis() / 1000L,
                                )
                                if (existingTargetXmpUri == null) {
                                    createdRefs += xmpTargetRef
                                }
                                allTargetRefs += xmpTargetRef
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                for (created in createdRefs) {
                    runCatching {
                        if (storage.isContentUri(created.uriOrPath)) {
                            saf.deleteDocument(Uri.parse(created.uriOrPath))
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
        val existingTargetXml = existingXmpRef?.let {
            if (storage.isContentUri(it.uriOrPath)) saf.readText(Uri.parse(it.uriOrPath))
            else posix.readText(it.uriOrPath)
        } ?: asset.xmpRef?.let {
            if (storage.isContentUri(it.uriOrPath)) saf.readText(Uri.parse(it.uriOrPath))
            else posix.readText(it.uriOrPath)
        }
        val newXml = XmpCodec.updateOrCreate(existingTargetXml, updatedMeta)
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
                val existingUri = existingXmpRef?.takeIf { storage.isContentUri(it.uriOrPath) }?.let { Uri.parse(it.uriOrPath) }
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
                    val uri = Uri.parse(ref.uriOrPath)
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
                            saf.deleteDocument(Uri.parse(copied.uriOrPath))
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
            Uri.parse(targetRef.uriOrPath)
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
                        saf.deleteDocument(Uri.parse(currentRef.uriOrPath))
                    }
                    is CollisionResolution.UseTargetName -> {
                        val restoredUri = saf.copyToDocumentVerified(
                            sourceUri = Uri.parse(currentRef.uriOrPath),
                            destTreeUri = treeUri,
                            destParentDocId = safDestDocId,
                            destFileName = resolution.targetName,
                            mimeType = guessMimeType(resolution.targetName),
                            expectedSizeBytes = currentRef.sizeBytes,
                            checkCancelled = {},
                        )
                        if (restoredUri != null) {
                            safDestSizes[resolution.targetName] = currentRef.sizeBytes
                            saf.deleteDocument(Uri.parse(currentRef.uriOrPath))
                        }
                    }
                    CollisionResolution.SameDirectoryBlocked,
                    CollisionResolution.Exhausted -> Unit
                }
            } else if (posixDir != null && currentIsSaf) {
                val targetDir = if (relativeParent.isEmpty()) posixDir else File(posixDir, relativeParent)
                val dst = File(targetDir, origRef.name)
                copySafUriToPosixFile(Uri.parse(currentRef.uriOrPath), dst)
                saf.deleteDocument(Uri.parse(currentRef.uriOrPath))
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

    private fun resolveSelectedDestinationReadOnly(
        selectedTargetUri: String?,
        currentTreeUri: Uri?,
        currentPosixDir: File?,
    ): DestTarget? {
        if (!selectedTargetUri.isNullOrBlank() && selectedTargetUri != IrisConfig.LOCAL_SELEZIONATE_SENTINEL) {
            val customUri = Uri.parse(selectedTargetUri)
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
            val customUri = Uri.parse(selectedTargetUri)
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
                context.contentResolver.openInputStream(Uri.parse(srcRef.uriOrPath))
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
