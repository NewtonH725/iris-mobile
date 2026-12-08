package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.BinaryReadHelpers
import io.github.newtonh725.irismobile.core.io.RandomAccessSource

/**
 * Zero-demosaic fast-path extractor for Fujifilm `.RAF` files.
 * Reads the 92-byte RAF header, validates `FUJIFILMCCD-RAW ` magic, and extracts the embedded JPEG slice.
 */
public object RafFastPath {
    private const val HEADER_SIZE = 92
    private const val MAX_JPEG_BYTES = 64 * 1024 * 1024L
    private val MAGIC = "FUJIFILMCCD-RAW ".encodeToByteArray()

    public fun extract(source: RandomAccessSource): Result<ExtractedPreview> {
        if (source.size < HEADER_SIZE.toLong()) {
            return Result.failure(IllegalArgumentException("RAF file smaller than 92-byte header"))
        }

        val header = BinaryReadHelpers.readExact(source, 0L, HEADER_SIZE)
            ?: return Result.failure(IllegalStateException("Failed to read RAF header"))

        for (i in MAGIC.indices) {
            if (header[i] != MAGIC[i]) {
                return Result.failure(IllegalArgumentException("Invalid RAF magic header"))
            }
        }

        val jpegOffset = BinaryReadHelpers.readUInt32BE(header, 84)
        val jpegLen = BinaryReadHelpers.readUInt32BE(header, 88)

        if (jpegLen < 4L || jpegLen > MAX_JPEG_BYTES) {
            return Result.failure(IllegalArgumentException("Invalid RAF JPEG length: $jpegLen"))
        }
        if (jpegOffset < HEADER_SIZE.toLong() || jpegOffset > source.size || jpegLen > source.size - jpegOffset) {
            return Result.failure(IllegalArgumentException("RAF JPEG offset/length out of bounds"))
        }

        val jpegBytes = BinaryReadHelpers.readExact(source, jpegOffset, jpegLen.toInt())
            ?: return Result.failure(IllegalStateException("Truncated RAF JPEG payload"))

        if ((jpegBytes[0].toInt() and 0xFF) != 0xFF || (jpegBytes[1].toInt() and 0xFF) != 0xD8) {
            return Result.failure(IllegalArgumentException("RAF embedded payload missing JPEG SOI marker"))
        }

        val dims = JpegHeaderInspector.inspectDimensions(jpegBytes)
        return Result.success(
            ExtractedPreview(
                jpegBytes = jpegBytes,
                sourceLabel = "RAF-FastPath",
                width = dims?.width,
                height = dims?.height,
            ),
        )
    }
}
