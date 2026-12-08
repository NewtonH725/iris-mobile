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
            val parent = targetFile.parentFile ?: posixDir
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

        if (posixDir != null) {
            val targetName = existingRef?.name ?: "${asset.stem}.xmp"
            val written = posix.writeTextAtomic(posixDir, targetName, newXml)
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
                    val resolution = CollisionResolver.resolve(
                        sourceFileName = ref.name,
                        sourceSizeBytes = srcFile.length(),
                        sourceDirId = posixDir.absolutePath,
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
                UndoAction.Trashed(asset.id, asset.stem, movedPairs)
            } else if (treeUri != null) {
                val (trashDocId, _) = saf.findOrCreateSubdirectory(treeUri, TRASH_DIR_NAME)
                    ?: error("Impossibile creare .iris_trash su SAF")
                val destSizes = saf.listDirectoryChildren(treeUri, trashDocId)
                    .associate { it.name to it.sizeBytes }
                    .toMutableMap()
                val movedPairs = ArrayList<Pair<FileRef, FileRef>>(refs.size)

                for (ref in refs) {
                    val srcUri = Uri.parse(ref.uriOrPath)
                    val resolution = CollisionResolver.resolve(
                        sourceFileName = ref.name,
                        sourceSizeBytes = ref.sizeBytes,
                        sourceDirId = treeUri.toString(),
                        destDirId = "$treeUri/$TRASH_DIR_NAME",
                        existingDestSizes = destSizes,
                    )
                    val targetName = when (resolution) {
                        is CollisionResolution.UseTargetName -> resolution.targetName
                        CollisionResolution.SkipIdentical -> "${System.currentTimeMillis()}_${ref.name}"
                        CollisionResolution.SameDirectoryBlocked,
                        CollisionResolution.Exhausted -> error("Impossibile spostare ${ref.name} nel cestino")
                    }
                    val dstUri = saf.copyToDocument(
                        sourceUri = srcUri,
                        destTreeUri = treeUri,
                        destParentDocId = trashDocId,
                        destFileName = targetName,
                        mimeType = guessMimeType(ref.name),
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
                UndoAction.Trashed(asset.id, asset.stem, movedPairs)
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

            for (asset in assetsToProcess) {
                val refs = collectAllSynchronizedRefs(asset, treeUri, posixDir)
                if (refs.isEmpty()) continue

                when (dest) {
                    is DestTarget.PosixTarget -> {
                        dest.dir.mkdirs()
                        val sourceDirId = posixDir?.absolutePath
                            ?: File(refs.first().uriOrPath).parentFile?.absolutePath
                            ?: ""
                        val destSizes = listPosixSizes(dest.dir).toMutableMap()
                        val copiedRefs = ArrayList<FileRef>()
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
                            undoActions += UndoAction.MovedToSelected(asset.id, asset.stem, movedPairs)
                        } else if (!move && copiedRefs.isNotEmpty()) {
                            processedCount++
                            undoActions += UndoAction.CopiedToSelected(asset.id, asset.stem, copiedRefs)
                        } else if (anySkipped) {
                            skippedCount++
                        }
                    }

                    is DestTarget.SafTarget -> {
                        val sourceDirId = treeUri?.toString() ?: "single"
                        val destSizes = saf.listDirectoryChildren(dest.treeUri, dest.parentDocId)
                            .associate { it.name to it.sizeBytes }
                            .toMutableMap()
                        val copiedRefs = ArrayList<FileRef>()
                        val movedPairs = ArrayList<Pair<FileRef, FileRef>>()
                        var anySkipped = false

                        for (ref in refs) {
                            val resolution = CollisionResolver.resolve(
                                sourceFileName = ref.name,
                                sourceSizeBytes = ref.sizeBytes,
                                sourceDirId = sourceDirId,
                                destDirId = "${dest.treeUri}/${dest.parentDocId}",
                                existingDestSizes = destSizes,
                            )
                            when (resolution) {
                                CollisionResolution.SameDirectoryBlocked -> error("La cartella Selezionate coincide con la sorgente")
                                CollisionResolution.SkipIdentical -> {
                                    anySkipped = true
                                    continue
                                }
                                CollisionResolution.Exhausted -> error("Troppe collisioni per ${ref.name}")
                                is CollisionResolution.UseTargetName -> {
                                    val mime = guessMimeType(ref.name)
                                    val dstUri = if (storage.isContentUri(ref.uriOrPath)) {
                                        saf.copyToDocument(
                                            sourceUri = Uri.parse(ref.uriOrPath),
                                            destTreeUri = dest.treeUri,
                                            destParentDocId = dest.parentDocId,
                                            destFileName = resolution.targetName,
                                            mimeType = mime,
                                        )
                                    } else {
                                        saf.copyPosixFileToDocument(
                                            sourceFile = File(ref.uriOrPath),
                                            destTreeUri = dest.treeUri,
                                            destParentDocId = dest.parentDocId,
                                            destFileName = resolution.targetName,
                                            mimeType = mime,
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
                            undoActions += UndoAction.MovedToSelected(asset.id, asset.stem, movedPairs)
                        } else if (!move && copiedRefs.isNotEmpty()) {
                            processedCount++
                            undoActions += UndoAction.CopiedToSelected(asset.id, asset.stem, copiedRefs)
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
                is UndoAction.Trashed -> restoreMovedPairs(action.movedRefs, treeUri, posixDir)
                is UndoAction.MovedToSelected -> restoreMovedPairs(action.movedRefs, treeUri, posixDir)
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
        treeUri: Uri?,
        posixDir: File?,
    ) {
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
            } else if (treeUri != null && currentIsSaf) {
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val restoredUri = saf.copyToDocument(
                    sourceUri = Uri.parse(currentRef.uriOrPath),
                    destTreeUri = treeUri,
                    destParentDocId = rootDocId,
                    destFileName = origRef.name,
                    mimeType = guessMimeType(origRef.name),
                )
                if (restoredUri != null) {
                    saf.deleteDocument(Uri.parse(currentRef.uriOrPath))
                }
            } else if (posixDir != null && currentIsSaf) {
                val dst = File(posixDir, origRef.name)
                copySafUriToPosixFile(Uri.parse(currentRef.uriOrPath), dst)
                saf.deleteDocument(Uri.parse(currentRef.uriOrPath))
            }
        }
    }

    private fun collectAllSynchronizedRefs(
        asset: PhotoAsset,
        treeUri: Uri?,
        posixDir: File?,
    ): List<FileRef> {
        val refs = asset.allAssociatedRefs().toMutableList()
        if (asset.xmpRef == null) {
            if (posixDir != null) {
                val stemXmp = File(posixDir, "${asset.stem}.xmp")
                val rawXmp = asset.rawRef?.let { File(posixDir, "${it.name}.xmp") }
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
                val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                if (rootDocId != null) {
                    val candidates = setOfNotNull(
                        "${asset.stem}.xmp".lowercase(),
                        asset.rawRef?.let { "${it.name}.xmp".lowercase() },
                    )
                    val found = saf.listDirectoryChildren(treeUri, rootDocId)
                        .firstOrNull { !it.isDirectory && it.name.lowercase() in candidates }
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
        }
        return refs.distinctBy { it.uriOrPath }
    }

    private sealed interface DestTarget {
        data class PosixTarget(val dir: File) : DestTarget
        data class SafTarget(val treeUri: Uri, val parentDocId: String) : DestTarget
    }

    private fun resolveSelectedDestination(
        selectedTargetUri: String?,
        currentTreeUri: Uri?,
        currentPosixDir: File?,
    ): DestTarget {
        if (!selectedTargetUri.isNullOrBlank()) {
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
