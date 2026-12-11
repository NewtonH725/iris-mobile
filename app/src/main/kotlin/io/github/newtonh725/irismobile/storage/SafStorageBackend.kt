package io.github.newtonh725.irismobile.storage

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import io.github.newtonh725.irismobile.core.io.PhotoFileEntry
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.io.SimplePhotoFileEntry
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Storage Access Framework (SAF) fallback backend via `ContentResolver` + `DocumentsContract`
 * + `ParcelFileDescriptor` (`FileChannel`), supporting USB-C card readers, SD cards, and scoped access.
 */
class SafStorageBackend(private val context: Context) {
    private val subDirCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Uri>>()

    fun invalidateSubDirCache(treeUri: Uri? = null) {
        if (treeUri == null) {
            subDirCache.clear()
        } else {
            val prefix = "${treeUri}/"
            subDirCache.keys.removeIf { it.startsWith(prefix) }
        }
    }

    fun listTreeEntries(
        treeUri: Uri,
        recursive: Boolean = false,
        excludedDocId: String? = null,
        excludedSubDirName: String? = null,
    ): List<PhotoFileEntry> {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

        val entries = ArrayList<PhotoFileEntry>()
        val stack = ArrayDeque<Pair<String, String>>()
        val visitedDocIds = HashSet<String>()
        stack.addLast(treeDocId to "")

        while (stack.isNotEmpty()) {
            val (currentDocId, relParent) = stack.removeLast()
            if (!visitedDocIds.add(currentDocId)) continue
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)

            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                    while (cursor.moveToNext()) {
                        runCatching {
                            val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                            val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                            val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                            if (docId.isNullOrBlank() || name.isNullOrBlank() || name.startsWith('.')) {
                                return@runCatching
                            }

                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                if (!recursive) return@runCatching
                                if (excludedDocId != null && docId == excludedDocId && docId != treeDocId) {
                                    return@runCatching
                                }
                                if (relParent.isEmpty() && excludedSubDirName != null && name == excludedSubDirName) {
                                    return@runCatching
                                }
                                val nextRel = if (relParent.isEmpty()) name else "$relParent/$name"
                                subDirCache["$treeUri//$nextRel"] = docId to DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                stack.addLast(docId to nextRel)
                                return@runCatching
                            }

                            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                            val modifiedMs = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

                            entries += SimplePhotoFileEntry(
                                name = name,
                                uriOrPath = docUri.toString(),
                                sizeBytes = size,
                                modifiedTsSeconds = modifiedMs / 1000L,
                                relativeParent = relParent,
                            )
                        }
                    }
                }
            }
        }
        return entries
    }

    fun querySingleEntry(uri: Uri): PhotoFileEntry? {
        var name: String? = null
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) name = cursor.getString(nIdx)
                    if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
                }
            }
        }
        val finalName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "photo.jpg"
        return SimplePhotoFileEntry(
            name = finalName,
            uriOrPath = uri.toString(),
            sizeBytes = size,
            modifiedTsSeconds = System.currentTimeMillis() / 1000L,
        )
    }

    fun openRandomAccess(uri: Uri): RandomAccessSource? = runCatching {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        val fis = FileInputStream(pfd.fileDescriptor)
        SafChannelSource(pfd, fis, fis.channel)
    }.getOrNull()

    fun readBytes(uri: Uri, maxBytes: Int = Int.MAX_VALUE): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(16 * 1024)
            val out = ByteArrayOutputStream()
            var remaining = maxBytes
            while (remaining > 0) {
                val n = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (n <= 0) break
                out.write(buffer, 0, n)
                remaining -= n
            }
            out.toByteArray()
        }
    }.getOrNull()

    fun readText(uri: Uri): String? =
        readBytes(uri, maxBytes = 2 * 1024 * 1024)?.toString(Charsets.UTF_8)

    fun writeOrCreateDocument(
        treeUri: Uri,
        existingUri: Uri?,
        fileName: String,
        mimeType: String,
        content: String,
    ): Uri? {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        return writeOrCreateDocumentInParent(
            treeUri = treeUri,
            parentDocId = treeDocId,
            existingUri = existingUri,
            fileName = fileName,
            mimeType = mimeType,
            content = content,
        )
    }

    fun resolveTreeDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            val tail = docId.substringAfterLast('/').substringAfterLast(':')
            if (tail.isNotBlank()) return tail
        }
        return treeUri.lastPathSegment?.substringAfterLast('/') ?: "Cartella SAF"
    }

    data class SafDocEntry(
        val documentId: String,
        val uri: Uri,
        val name: String,
        val sizeBytes: Long,
        val isDirectory: Boolean,
    )

    fun listDirectoryChildren(treeUri: Uri, parentDocId: String): List<SafDocEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val out = ArrayList<SafDocEntry>()
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    out += SafDocEntry(
                        documentId = docId,
                        uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId),
                        name = name,
                        sizeBytes = size,
                        isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    )
                }
            }
        }
        return out
    }

    fun findSubdirectoryReadOnly(treeUri: Uri, subDirName: String): Pair<String, Uri>? {
        val cacheKey = "$treeUri/$subDirName"
        subDirCache[cacheKey]?.let { return it }
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val existing = listDirectoryChildren(treeUri, rootDocId)
            .firstOrNull { it.isDirectory && it.name == subDirName }
            ?: return null
        return (existing.documentId to existing.uri).also { subDirCache[cacheKey] = it }
    }

    fun findOrCreateSubdirectory(treeUri: Uri, subDirName: String): Pair<String, Uri>? {
        val cacheKey = "$treeUri/$subDirName"
        subDirCache[cacheKey]?.let { return it }
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val existing = listDirectoryChildren(treeUri, rootDocId)
            .firstOrNull { it.isDirectory && it.name == subDirName }
        if (existing != null) {
            return (existing.documentId to existing.uri).also { subDirCache[cacheKey] = it }
        }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val created = runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                subDirName,
            )
        }.getOrNull() ?: return null
        val createdDocId = runCatching { DocumentsContract.getDocumentId(created) }.getOrNull() ?: return null
        return (createdDocId to created).also { subDirCache[cacheKey] = it }
    }

    fun resolveSubdirPath(
        treeUri: Uri,
        relativeParent: String,
        createIfMissing: Boolean = false,
    ): Pair<String, Uri>? {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val normalized = relativeParent.replace('\\', '/').trim('/')
        if (normalized.isEmpty()) {
            return rootDocId to DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        }
        val fullKey = "$treeUri//$normalized"
        subDirCache[fullKey]?.let { return it }

        var currentDocId = rootDocId
        var currentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val builtPath = StringBuilder()
        for (segment in normalized.split('/')) {
            if (segment.isBlank()) continue
            if (builtPath.isNotEmpty()) builtPath.append('/')
            builtPath.append(segment)
            val stepKey = "$treeUri//$builtPath"
            val cached = subDirCache[stepKey]
            if (cached != null) {
                currentDocId = cached.first
                currentUri = cached.second
                continue
            }
            val existing = listDirectoryChildren(treeUri, currentDocId)
                .firstOrNull { it.isDirectory && it.name == segment }
            if (existing != null) {
                currentDocId = existing.documentId
                currentUri = existing.uri
                subDirCache[stepKey] = currentDocId to currentUri
            } else if (createIfMissing) {
                val created = runCatching {
                    DocumentsContract.createDocument(
                        context.contentResolver,
                        currentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        segment,
                    )
                }.getOrNull() ?: return null
                val createdDocId = runCatching { DocumentsContract.getDocumentId(created) }.getOrNull() ?: return null
                currentDocId = createdDocId
                currentUri = created
                subDirCache[stepKey] = currentDocId to currentUri
            } else {
                return null
            }
        }
        return currentDocId to currentUri
    }

    fun writeOrCreateDocumentInParent(
        treeUri: Uri,
        parentDocId: String,
        existingUri: Uri?,
        fileName: String,
        mimeType: String,
        content: String,
    ): Uri? = runCatching {
        val targetUri = existingUri ?: run {
            val existingChild = listDirectoryChildren(treeUri, parentDocId)
                .firstOrNull { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }
            if (existingChild != null) {
                existingChild.uri
            } else {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, fileName)
            }
        } ?: return null

        context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: return null
        targetUri
    }.getOrNull()

    fun copyToDocumentVerified(
        sourceUri: Uri,
        destTreeUri: Uri,
        destParentDocId: String,
        destFileName: String,
        mimeType: String,
        expectedSizeBytes: Long,
        checkCancelled: () -> Unit,
    ): Uri? {
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, destParentDocId)
        val destDocUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            mimeType,
            destFileName,
        ) ?: return null

        var completed = false
        try {
            val totalWritten = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                context.contentResolver.openOutputStream(destDocUri, "w")?.use { output ->
                    copyStreamWithCancel(input, output, checkCancelled)
                }
            } ?: -1L

            if (totalWritten < 0L) return null
            if (expectedSizeBytes > 0L && totalWritten != expectedSizeBytes) {
                error("Dimensione scritta non corrispondente su SAF ($totalWritten != $expectedSizeBytes)")
            }
            completed = true
            return destDocUri
        } finally {
            if (!completed) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, destDocUri) }
            }
        }
    }

    fun copyPosixFileToDocumentVerified(
        sourceFile: java.io.File,
        destTreeUri: Uri,
        destParentDocId: String,
        destFileName: String,
        mimeType: String,
        expectedSizeBytes: Long,
        checkCancelled: () -> Unit,
    ): Uri? {
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, destParentDocId)
        val destDocUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            mimeType,
            destFileName,
        ) ?: return null

        var completed = false
        try {
            val totalWritten = sourceFile.inputStream().use { input ->
                context.contentResolver.openOutputStream(destDocUri, "w")?.use { output ->
                    copyStreamWithCancel(input, output, checkCancelled)
                }
            } ?: -1L

            if (totalWritten < 0L) return null
            if (expectedSizeBytes > 0L && totalWritten != expectedSizeBytes) {
                error("Dimensione scritta non corrispondente su SAF ($totalWritten != $expectedSizeBytes)")
            }
            completed = true
            return destDocUri
        } finally {
            if (!completed) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, destDocUri) }
            }
        }
    }

    private fun copyStreamWithCancel(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        checkCancelled: () -> Unit,
    ): Long {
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
        return total
    }

    fun copyToDocument(
        sourceUri: Uri,
        destTreeUri: Uri,
        destParentDocId: String,
        destFileName: String,
        mimeType: String,
    ): Uri? = runCatching {
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, destParentDocId)
        val destDocUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            mimeType,
            destFileName,
        ) ?: return null
        val ok = context.contentResolver.openInputStream(sourceUri)?.use { input ->
            context.contentResolver.openOutputStream(destDocUri, "w")?.use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
                output.flush()
                true
            } ?: false
        } ?: false
        if (!ok) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, destDocUri) }
            return null
        }
        destDocUri
    }.getOrNull()

    fun copyPosixFileToDocument(
        sourceFile: java.io.File,
        destTreeUri: Uri,
        destParentDocId: String,
        destFileName: String,
        mimeType: String,
    ): Uri? = runCatching {
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, destParentDocId)
        val destDocUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            mimeType,
            destFileName,
        ) ?: return null
        val ok = sourceFile.inputStream().use { input ->
            context.contentResolver.openOutputStream(destDocUri, "w")?.use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
                output.flush()
                true
            } ?: false
        }
        if (!ok) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, destDocUri) }
            return null
        }
        destDocUri
    }.getOrNull()

    fun deleteDocument(docUri: Uri): Boolean = runCatching {
        DocumentsContract.deleteDocument(context.contentResolver, docUri)
    }.getOrDefault(false)

    private class SafChannelSource(
        private val pfd: ParcelFileDescriptor,
        private val fis: FileInputStream,
        private val channel: FileChannel,
    ) : RandomAccessSource {
        override val size: Long = runCatching {
            val s = channel.size()
            if (s > 0L) s else pfd.statSize.coerceAtLeast(0L)
        }.getOrDefault(0L)

        override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
            if (offset < 0L || length < 0 || length > buffer.size) return -1
            if (length == 0) return 0
            if (offset >= size) return -1
            return runCatching {
                val bb = ByteBuffer.wrap(buffer, 0, length)
                var pos = offset
                var total = 0
                while (bb.hasRemaining()) {
                    val n = channel.read(bb, pos)
                    if (n <= 0) break
                    pos += n
                    total += n
                }
                if (total == 0 && offset >= size) -1 else total
            }.getOrDefault(-1)
        }

        override fun close() {
            runCatching { channel.close() }
            runCatching { fis.close() }
            runCatching { pfd.close() }
        }
    }
}
