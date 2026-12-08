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

    fun listTreeEntries(treeUri: Uri): List<PhotoFileEntry> {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

        val entries = ArrayList<PhotoFileEntry>()
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (cursor.moveToNext()) {
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue

                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue

                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val modifiedMs = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

                    entries += SimplePhotoFileEntry(
                        name = name,
                        uriOrPath = docUri.toString(),
                        sizeBytes = size,
                        modifiedTsSeconds = modifiedMs / 1000L,
                    )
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
    ): Uri? = runCatching {
        val targetUri = existingUri ?: run {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, fileName)
        } ?: return null

        context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: return null
        targetUri
    }.getOrNull()

    fun resolveTreeDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            val tail = docId.substringAfterLast('/').substringAfterLast(':')
            if (tail.isNotBlank()) return tail
        }
        return treeUri.lastPathSegment?.substringAfterLast('/') ?: "Cartella SAF"
    }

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
