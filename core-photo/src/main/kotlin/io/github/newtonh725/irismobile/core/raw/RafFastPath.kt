package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.BinaryReadHelpers
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.PreviewTier
import io.github.newtonh725.irismobile.core.model.RawPreviewIndex

/**
 * Zero-demosaic fast-path extractor for Fujifilm `.RAF` files.
 * Reads the 92-byte RAF header, validates `FUJIFILMCCD-RAW ` magic, and extracts the embedded JPEG slice
 * (with optional [RawPreviewIndex] bypass).
 */
public object RafFastPath {
    private const val SOURCE_LABEL = "RAF-FastPath"
    private const val HEADER_SIZE = 92
    private const val MAX_JPEG_BYTES = 64 * 1024 * 1024L
    private val MAGIC = "FUJIFILMCCD-RAW ".encodeToByteArray()

    public fun extract(
        source: RandomAccessSource,
        tier: PreviewTier = PreviewTier.FULL,
        cachedIndex: RawPreviewIndex? = null,
    ): Result<ExtractedPreview> {
        if (cachedIndex != null) {
            val offset = when (tier) {
                PreviewTier.THUMBNAIL -> cachedIndex.smallOffset ?: cachedIndex.fullOffset
                PreviewTier.FULL -> cachedIndex.fullOffset
            }
            val len = when (tier) {
                PreviewTier.THUMBNAIL -> cachedIndex.smallLen ?: cachedIndex.fullLen ?: 0
                PreviewTier.FULL -> cachedIndex.fullLen ?: 0
            }
            if (offset == null || len < 4 || len.toLong() > MAX_JPEG_BYTES ||
                offset < HEADER_SIZE.toLong() || offset > source.size || len.toLong() > source.size - offset
            ) {
                return Result.failure(NoSuchElementException("Cached RAF preview index unavailable for $tier"))
            }
            val jpegBytes = BinaryReadHelpers.readExact(source, offset, len)
                ?: return Result.failure(IllegalStateException("Truncated RAF JPEG payload"))
            if ((jpegBytes[0].toInt() and 0xFF) != 0xFF || (jpegBytes[1].toInt() and 0xFF) != 0xD8) {
                return Result.failure(IllegalArgumentException("RAF embedded payload missing JPEG SOI marker"))
            }
            val dims = JpegHeaderInspector.inspectDimensions(jpegBytes)
            return Result.success(
                ExtractedPreview(
                    jpegBytes = jpegBytes,
                    sourceLabel = SOURCE_LABEL,
                    width = dims?.width,
                    height = dims?.height,
                    previewIndex = cachedIndex,
                ),
            )
        }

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
        val fitsSmall = dims == null || dims.longEdge >= MIN_THUMB_PREVIEW_LONG_EDGE
        val fitsFull = dims == null || dims.longEdge >= MIN_PREVIEW_LONG_EDGE
        val index = RawPreviewIndex(
            smallOffset = if (fitsSmall) jpegOffset else null,
            smallLen = if (fitsSmall) jpegLen.toInt() else null,
            fullOffset = if (fitsFull) jpegOffset else null,
            fullLen = if (fitsFull) jpegLen.toInt() else null,
            orientation = 1,
            sourceLabel = SOURCE_LABEL,
        )

        return Result.success(
            ExtractedPreview(
                jpegBytes = jpegBytes,
                sourceLabel = SOURCE_LABEL,
                width = dims?.width,
                height = dims?.height,
                previewIndex = index,
            ),
        )
    }
}
