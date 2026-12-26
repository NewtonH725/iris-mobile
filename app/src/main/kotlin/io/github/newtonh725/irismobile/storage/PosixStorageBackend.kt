package io.github.newtonh725.irismobile.storage

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import io.github.newtonh725.irismobile.core.io.PhotoFileEntry
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.io.SimplePhotoFileEntry
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * High-speed direct POSIX file backend used when `MANAGE_EXTERNAL_STORAGE` is granted
 * and the selected folder maps to a local `/storage/...` path.
 */
class PosixStorageBackend(private val context: Context) {

    fun isAllFilesAccessGranted(): Boolean = Environment.isExternalStorageManager()

    fun resolveTreeUri(treeUri: Uri): File? {
        if (!isAllFilesAccessGranted()) return null
        if (treeUri.scheme == "file") {
            val f = treeUri.path?.let(::File)
            return f?.takeIf { isAllowedExternalPosixPath(it) && isReadablePosixDirectory(it) }
        }
        if (treeUri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        return resolveExternalStorageDocId(docId)?.takeIf {
            isAllowedExternalPosixPath(it) && isReadablePosixDirectory(it)
        }
    }

    private fun isReadablePosixDirectory(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return false
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return false
        val sampleFile = children.firstOrNull { it.isFile && !it.isHidden } ?: return true
        return runCatching {
            RandomAccessFile(sampleFile, "r").use { true }
        }.getOrDefault(false)
    }

    fun resolveSingleFileUri(fileUri: Uri): File? {
        if (!isAllFilesAccessGranted()) return null
        if (fileUri.scheme == "file") {
            return fileUri.path?.let(::File)?.takeIf {
                isAllowedExternalPosixPath(it) && it.exists() && it.isFile && it.canRead()
            }
        }
        if (fileUri.authority == EXTERNAL_STORAGE_AUTHORITY) {
            val docId = runCatching { DocumentsContract.getDocumentId(fileUri) }.getOrNull() ?: return null
            return resolveExternalStorageDocId(docId)?.takeIf {
                isAllowedExternalPosixPath(it) && it.exists() && it.isFile && it.canRead()
            }
        }
        // Best-effort MediaStore _data lookup if available
        if (fileUri.scheme == "content") {
            runCatching {
                context.contentResolver.query(fileUri, arrayOf("_data"), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val path = cursor.getString(0)
                        if (!path.isNullOrBlank()) {
                            val candidate = File(path)
                            if (isAllowedExternalPosixPath(candidate) &&
                                candidate.exists() && candidate.isFile && candidate.canRead()
                            ) {
                                return candidate
                            }
                        }
                    }
                }
            }
        }
        return null
    }

    fun listDirectoryEntries(
        dir: File,
        recursive: Boolean = false,
        excludedDir: File? = null,
    ): List<PhotoFileEntry> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val rootCanonical = runCatching { dir.canonicalFile }.getOrNull()
        val excludedCanonical = excludedDir
            ?.let { runCatching { it.canonicalFile }.getOrNull() }
            ?.takeIf { it != rootCanonical }
        val excludedRaw = excludedDir?.takeIf { it != dir }

        val entries = ArrayList<PhotoFileEntry>()
        val stack = ArrayDeque<Pair<File, String>>()
        stack.addLast(dir to "")
        val visitedDirs = HashSet<File>()

        while (stack.isNotEmpty()) {
            val (currentDir, relParent) = stack.removeLast()
            val canonical = runCatching { currentDir.canonicalFile }.getOrNull() ?: currentDir
            if (!visitedDirs.add(canonical)) continue

            val children = currentDir.listFiles() ?: continue
            for (file in children) {
                val name = file.name
                if (name.isEmpty() || name.startsWith('.')) continue
                if (file.isDirectory) {
                    if (!recursive) continue
                    val isSymlink = runCatching {
                        java.nio.file.Files.isSymbolicLink(file.toPath())
                    }.getOrDefault(false)
                    if (isSymlink) continue

                    val childCanonical = runCatching { file.canonicalFile }.getOrNull()
                    val isExcluded = (excludedRaw != null && file == excludedRaw) ||
                        (excludedCanonical != null && childCanonical == excludedCanonical)
                    if (!isExcluded) {
                        val nextRel = if (relParent.isEmpty()) name else "$relParent/$name"
                        stack.addLast(file to nextRel)
                    }
                    continue
                }
                if (!file.isFile || file.isHidden) continue
                val isFileSymlink = runCatching {
                    java.nio.file.Files.isSymbolicLink(file.toPath())
                }.getOrDefault(false)
                if (isFileSymlink) continue
                entries += SimplePhotoFileEntry(
                    name = name,
                    uriOrPath = file.absolutePath,
                    sizeBytes = file.length(),
                    modifiedTsSeconds = file.lastModified() / 1000L,
                    relativeParent = relParent,
                )
            }
        }
        return entries
    }

    fun openRandomAccess(path: String): RandomAccessSource? = runCatching {
        val raf = RandomAccessFile(path, "r")
        PosixChannelSource(raf, raf.channel)
    }.getOrNull()

    fun readBytes(path: String, maxBytes: Int = Int.MAX_VALUE): ByteArray? = runCatching {
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val len = file.length().coerceAtMost(maxBytes.toLong()).toInt()
        RandomAccessFile(file, "r").use { raf ->
            val buf = ByteArray(len)
            raf.readFully(buf)
            buf
        }
    }.getOrNull()

    fun readText(path: String, maxBytes: Int = MAX_TEXT_READ_BYTES): String? =
        readBytes(path, maxBytes = maxBytes)?.toString(Charsets.UTF_8)

    fun writeText(path: String, content: String): Boolean = runCatching {
        val file = File(path)
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        true
    }.getOrDefault(false)

    fun writeTextAtomic(dir: File, fileName: String, content: String): File? = runCatching {
        dir.mkdirs()
        val targetFile = File(dir, fileName)
        val tmpFile = File(dir, ".$fileName.tmp")
        java.io.FileOutputStream(tmpFile).use { fos ->
            fos.write(content.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        if (!tmpFile.renameTo(targetFile)) {
            targetFile.writeText(content, Charsets.UTF_8)
            tmpFile.delete()
        }
        targetFile
    }.getOrNull()

    internal fun resolveExternalStorageDocId(docId: String): File? {
        val colonIdx = docId.indexOf(':')
        if (colonIdx < 0) return null
        val volume = docId.substring(0, colonIdx)
        if (volume == "." || volume == ".." || !VOLUME_ID_REGEX.matches(volume)) return null
        val relPath = docId.substring(colonIdx + 1).trimStart('/')

        val root = if (volume.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory()
        } else {
            File("/storage/$volume")
        }
        val candidate = if (relPath.isEmpty()) root else File(root, relPath)
        val rootCanonical = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val candidateCanonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val withinRoot = candidateCanonical == rootCanonical ||
            candidateCanonical.path.startsWith(rootCanonical.path + File.separator)
        return if (withinRoot) candidateCanonical else null
    }

    private fun isAllowedExternalPosixPath(file: File): Boolean {
        val isSymlink = runCatching {
            java.nio.file.Files.isSymbolicLink(file.toPath())
        }.getOrDefault(true)
        if (isSymlink) return false
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return false
        val appDataCanonical = runCatching { context.dataDir.canonicalPath }.getOrNull()
        if (appDataCanonical != null &&
            (canonical.path == appDataCanonical || canonical.path.startsWith(appDataCanonical + File.separator))
        ) {
            return false
        }
        val extCanonical = runCatching { Environment.getExternalStorageDirectory().canonicalPath }.getOrNull()
        val inPrimaryExternal = extCanonical != null &&
            (canonical.path == extCanonical || canonical.path.startsWith(extCanonical + File.separator))
        val inStorageMount = canonical.path.startsWith("/storage/")
        return inPrimaryExternal || inStorageMount
    }

    private class PosixChannelSource(
        private val raf: RandomAccessFile,
        private val channel: FileChannel,
    ) : RandomAccessSource {
        override val size: Long = runCatching { channel.size() }.getOrDefault(0L)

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
            runCatching { raf.close() }
        }
    }

    private companion object {
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        private const val MAX_TEXT_READ_BYTES = 2 * 1024 * 1024
        private val VOLUME_ID_REGEX = Regex("^[A-Za-z0-9._-]+$")
    }
}
