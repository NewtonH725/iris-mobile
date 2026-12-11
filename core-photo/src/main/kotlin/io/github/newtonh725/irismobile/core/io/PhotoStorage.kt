package io.github.newtonh725.irismobile.core.io

/**
 * Pure Kotlin abstraction over a random-access binary stream (POSIX file, SAF ParcelFileDescriptor,
 * or in-memory byte array). Zero `android.*` or `java.io.File` dependencies for KMP readiness.
 */
public interface RandomAccessSource : AutoCloseable {
    public val size: Long

    /**
     * Reads up to [length] bytes starting at [offset] into [buffer] starting at index 0.
     *
     * @return number of bytes read (`0..length`), or `-1` if [offset] is at/past EOF.
     */
    public fun readAt(offset: Long, buffer: ByteArray, length: Int): Int
}

/**
 * In-memory [RandomAccessSource] backed by a [ByteArray], suitable for small buffers and unit tests.
 */
public class ByteArrayRandomAccessSource(
    private val data: ByteArray,
) : RandomAccessSource {
    override val size: Long
        get() = data.size.toLong()

    override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
        if (offset < 0L || length < 0 || length > buffer.size) {
            return -1
        }
        if (length == 0) {
            return 0
        }
        if (offset >= size) {
            return -1
        }
        val available = (size - offset).coerceAtMost(length.toLong()).toInt()
        data.copyInto(
            destination = buffer,
            destinationOffset = 0,
            startIndex = offset.toInt(),
            endIndex = offset.toInt() + available,
        )
        return available
    }

    override fun close() {
        // No underlying resource to release.
    }
}

/**
 * Lightweight immutable reference to a photo or sidecar file (path or SAF URI).
 */
public data class FileRef(
    public val name: String,
    public val uriOrPath: String,
    public val sizeBytes: Long = 0L,
    public val modifiedTsSeconds: Long = 0L,
)

/**
 * Abstract directory entry yielded by a storage backend (POSIX, Android SAF, or test fixture).
 */
public interface PhotoFileEntry {
    public val name: String
    public val uriOrPath: String
    public val sizeBytes: Long
    public val modifiedTsSeconds: Long
    public val relativeParent: String
        get() = ""

    public fun toFileRef(): FileRef = FileRef(
        name = name,
        uriOrPath = uriOrPath,
        sizeBytes = sizeBytes,
        modifiedTsSeconds = modifiedTsSeconds,
    )
}

/**
 * Simple value-based [PhotoFileEntry] implementation for scanners and tests.
 */
public data class SimplePhotoFileEntry(
    override val name: String,
    override val uriOrPath: String,
    override val sizeBytes: Long = 0L,
    override val modifiedTsSeconds: Long = 0L,
    override val relativeParent: String = "",
) : PhotoFileEntry

/**
 * Defensive binary reading helpers over [RandomAccessSource] with strict bounds checking.
 */
public object BinaryReadHelpers {
    /**
     * Reads exactly [length] bytes at [offset], or returns `null` if out of bounds or truncated.
     */
    public fun readExact(
        source: RandomAccessSource,
        offset: Long,
        length: Int,
    ): ByteArray? {
        if (offset < 0L || length < 0) return null
        if (length == 0) return ByteArray(0)
        if (offset > source.size || length.toLong() > source.size - offset) return null

        val out = ByteArray(length)
        var totalRead = 0
        val chunk = ByteArray(minOf(length, 65_536))
        while (totalRead < length) {
            val toRead = minOf(chunk.size, length - totalRead)
            val n = source.readAt(offset + totalRead, chunk, toRead)
            if (n <= 0) return null
            chunk.copyInto(out, destinationOffset = totalRead, startIndex = 0, endIndex = n)
            totalRead += n
        }
        return out
    }

    public fun readUInt16BE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)

    public fun readUInt32BE(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)

    public fun readUInt16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    public fun readUInt32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
}
