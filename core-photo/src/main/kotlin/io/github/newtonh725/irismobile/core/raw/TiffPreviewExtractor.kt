package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.BinaryReadHelpers
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.PreviewTier
import io.github.newtonh725.irismobile.core.model.RawPreviewIndex

/**
 * Pure Kotlin TIFF/IFD embedded JPEG preview extractor covering DNG, ARW, NEF, CR2,
 * ORF (Olympus magic `0x4F52`/`0x5352`), RW2 (Panasonic magic `0x0055`), PEF, SRW, RWL, and 3FR.
 *
 * Uses a single initial 64 KB header prefetch in RAM to walk IFD0/IFD1/`SubIFDs` without micro-seeks
 * on SAF/SD, builds a Dual-Tier [RawPreviewIndex] (`>= 320 px` thumbnail + `>= 800 px` full),
 * and performs a single targeted `readAt(offset, len)` for the requested [PreviewTier].
 */
public object TiffPreviewExtractor {
    private const val SOURCE_LABEL = "TIFF-Preview"
    private const val HEADER_PREFETCH_BYTES = 65_536
    private const val JPEG_HEADER_PROBE_BYTES = 65_536
    private const val MAX_PREVIEW_BYTES = 64 * 1024 * 1024L
    private const val MAX_IFDS_VISITED = 64
    private const val MAX_ENTRIES_PER_IFD = 512

    private const val TAG_ORIENTATION = 0x0112
    private const val TAG_COMPRESSION = 0x0103
    private const val TAG_STRIP_OFFSETS = 0x0111
    private const val TAG_STRIP_BYTE_COUNTS = 0x0117
    private const val TAG_SUB_IFDS = 0x014A
    private const val TAG_JPEG_INTERCHANGE_FORMAT = 0x0201
    private const val TAG_JPEG_INTERCHANGE_FORMAT_LENGTH = 0x0202
    private const val TAG_EXIF_IFD = 0x8769

    public fun extract(
        source: RandomAccessSource,
        tier: PreviewTier = PreviewTier.FULL,
        cachedIndex: RawPreviewIndex? = null,
    ): Result<ExtractedPreview> {
        if (cachedIndex != null) {
            return extractFromCachedIndex(source, tier, cachedIndex)
        }
        if (source.size < 8L) {
            return Result.failure(IllegalArgumentException("TIFF stream smaller than 8 bytes"))
        }

        val prefetchLen = minOf(source.size, HEADER_PREFETCH_BYTES.toLong()).toInt()
        val headBuf = BinaryReadHelpers.readExact(source, 0L, prefetchLen)
            ?: return Result.failure(IllegalStateException("Failed to read TIFF header"))

        val littleEndian = when {
            headBuf[0] == 0x49.toByte() && headBuf[1] == 0x49.toByte() -> true
            headBuf[0] == 0x4D.toByte() && headBuf[1] == 0x4D.toByte() -> false
            else -> return Result.failure(IllegalArgumentException("Unsupported TIFF byte order"))
        }

        val magic = readUInt16(headBuf, 2, littleEndian)
        // 42 = standard TIFF, 0x4F52/0x5352 = Olympus ORF, 0x0055 = Panasonic RW2
        val validMagic = magic == 42 || magic == 0x4F52 || magic == 0x5352 || magic == 0x0055
        if (!validMagic) {
            return Result.failure(IllegalArgumentException("Invalid TIFF magic: 0x${magic.toString(16)}"))
        }

        val ifd0Offset = readUInt32(headBuf, 4, littleEndian)
        if (ifd0Offset < 8L || ifd0Offset >= source.size) {
            return Result.failure(IllegalArgumentException("Invalid IFD0 offset: $ifd0Offset"))
        }

        val queue = ArrayDeque<Long>()
        val visited = HashSet<Long>()
        queue.addLast(ifd0Offset)

        var detectedOrientation: Int? = null
        var smallCandidate: SliceCandidate? = null
        var fullCandidate: SliceCandidate? = null
        var multiStripSmall: StrippedCandidate? = null
        var multiStripFull: StrippedCandidate? = null

        while (queue.isNotEmpty() && visited.size < MAX_IFDS_VISITED) {
            val ifdOffset = queue.removeFirst()
            if (ifdOffset <= 0L || ifdOffset + 2L > source.size || !visited.add(ifdOffset)) {
                continue
            }

            val countBytes = readBuffered(source, headBuf, ifdOffset, 2) ?: continue
            val entryCount = readUInt16(countBytes, 0, littleEndian)
            if (entryCount <= 0 || entryCount > MAX_ENTRIES_PER_IFD) continue

            val tableSize = entryCount * 12
            if (ifdOffset + 2L + tableSize > source.size) continue
            val entriesBuf = readBuffered(source, headBuf, ifdOffset + 2L, tableSize) ?: continue

            var compression: Long? = null
            var jpegOffset: Long? = null
            var jpegLength: Long? = null
            var stripOffsetsEntry: IfdEntry? = null
            var stripCountsEntry: IfdEntry? = null

            for (i in 0 until entryCount) {
                val base = i * 12
                val tag = readUInt16(entriesBuf, base, littleEndian)
                val type = readUInt16(entriesBuf, base + 2, littleEndian)
                val count = readUInt32(entriesBuf, base + 4, littleEndian)
                val valueOrOffset = readUInt32(entriesBuf, base + 8, littleEndian)
                val entry = IfdEntry(tag, type, count, valueOrOffset, entriesBuf, base + 8)

                when (tag) {
                    TAG_ORIENTATION -> {
                        if (detectedOrientation == null) {
                            val ori = readSingleNumeric(entry, littleEndian)?.toInt()
                            if (ori != null && ori in 1..8) {
                                detectedOrientation = ori
                            }
                        }
                    }
                    TAG_COMPRESSION -> compression = readSingleNumeric(entry, littleEndian)
                    TAG_JPEG_INTERCHANGE_FORMAT -> jpegOffset = readSingleNumeric(entry, littleEndian)
                    TAG_JPEG_INTERCHANGE_FORMAT_LENGTH -> jpegLength = readSingleNumeric(entry, littleEndian)
                    TAG_STRIP_OFFSETS -> stripOffsetsEntry = entry
                    TAG_STRIP_BYTE_COUNTS -> stripCountsEntry = entry
                    TAG_EXIF_IFD -> {
                        val subOffset = readSingleNumeric(entry, littleEndian)
                        if (subOffset != null && subOffset in 8L until source.size) {
                            queue.addLast(subOffset)
                        }
                    }
                    TAG_SUB_IFDS -> {
                        val subOffsets = readNumericArray(source, headBuf, entry, littleEndian)
                        for (sub in subOffsets) {
                            if (sub in 8L until source.size) {
                                queue.addLast(sub)
                            }
                        }
                    }
                }
            }

            // Next IFD pointer
            if (ifdOffset + 2L + tableSize + 4L <= source.size) {
                val nextBytes = readBuffered(source, headBuf, ifdOffset + 2L + tableSize, 4)
                if (nextBytes != null) {
                    val nextOffset = readUInt32(nextBytes, 0, littleEndian)
                    if (nextOffset in 8L until source.size) {
                        queue.addLast(nextOffset)
                    }
                }
            }

            // Candidate 1: JPEGInterchangeFormat
            if (jpegOffset != null && jpegLength != null) {
                probeContiguousJpeg(source, headBuf, jpegOffset, jpegLength)?.let { candidate ->
                    if (candidate.dims.longEdge >= MIN_THUMB_PREVIEW_LONG_EDGE) {
                        smallCandidate = pickBetterSmall(smallCandidate, candidate)
                    }
                    if (candidate.dims.longEdge >= MIN_PREVIEW_LONG_EDGE) {
                        fullCandidate = pickBetterFull(fullCandidate, candidate)
                    }
                }
            }

            // Candidate 2: StripOffsets + StripByteCounts with JPEG compression (6 or 7)
            if ((compression == 6L || compression == 7L) &&
                stripOffsetsEntry != null &&
                stripCountsEntry != null
            ) {
                val offsets = readNumericArray(source, headBuf, stripOffsetsEntry, littleEndian)
                val counts = readNumericArray(source, headBuf, stripCountsEntry, littleEndian)
                if (offsets.size == 1 && counts.size == 1) {
                    probeContiguousJpeg(source, headBuf, offsets[0], counts[0])?.let { candidate ->
                        if (candidate.dims.longEdge >= MIN_THUMB_PREVIEW_LONG_EDGE) {
                            smallCandidate = pickBetterSmall(smallCandidate, candidate)
                        }
                        if (candidate.dims.longEdge >= MIN_PREVIEW_LONG_EDGE) {
                            fullCandidate = pickBetterFull(fullCandidate, candidate)
                        }
                    }
                } else {
                    val candidateBytes = readStrippedJpeg(source, headBuf, offsets, counts)
                    if (candidateBytes != null) {
                        val dims = JpegHeaderInspector.inspectDimensions(candidateBytes)
                        if (dims != null) {
                            val sc = StrippedCandidate(candidateBytes, dims)
                            if (dims.longEdge >= MIN_THUMB_PREVIEW_LONG_EDGE) {
                                val prev = multiStripSmall
                                if (prev == null || dims.longEdge < prev.dims.longEdge) {
                                    multiStripSmall = sc
                                }
                            }
                            if (dims.longEdge >= MIN_PREVIEW_LONG_EDGE) {
                                val prev = multiStripFull
                                if (prev == null || dims.longEdge > prev.dims.longEdge) {
                                    multiStripFull = sc
                                }
                            }
                        }
                    }
                }
            }
        }

        val index = RawPreviewIndex(
            smallOffset = smallCandidate?.offset,
            smallLen = smallCandidate?.length,
            fullOffset = fullCandidate?.offset,
            fullLen = fullCandidate?.length,
            orientation = detectedOrientation ?: 1,
            sourceLabel = SOURCE_LABEL,
        )

        val chosenSlice = when (tier) {
            PreviewTier.THUMBNAIL -> smallCandidate ?: fullCandidate
            PreviewTier.FULL -> fullCandidate
        }

        if (chosenSlice != null) {
            val bytes = chosenSlice.cachedBytes ?: readJpegSlice(
                source = source,
                headBuf = headBuf,
                offset = chosenSlice.offset,
                length = chosenSlice.length.toLong(),
            )
            if (bytes != null) {
                return Result.success(
                    ExtractedPreview(
                        jpegBytes = bytes,
                        sourceLabel = SOURCE_LABEL,
                        width = chosenSlice.dims.width,
                        height = chosenSlice.dims.height,
                        previewIndex = index,
                    ),
                )
            }
        }

        val chosenStripped = when (tier) {
            PreviewTier.THUMBNAIL -> multiStripSmall ?: multiStripFull
            PreviewTier.FULL -> multiStripFull
        }
        if (chosenStripped != null) {
            return Result.success(
                ExtractedPreview(
                    jpegBytes = chosenStripped.bytes,
                    sourceLabel = SOURCE_LABEL,
                    width = chosenStripped.dims.width,
                    height = chosenStripped.dims.height,
                    previewIndex = index,
                ),
            )
        }

        val requiredPx = if (tier == PreviewTier.THUMBNAIL) MIN_THUMB_PREVIEW_LONG_EDGE else MIN_PREVIEW_LONG_EDGE
        return Result.failure(
            NoSuchElementException("No embedded JPEG >= ${requiredPx}px found in TIFF IFDs"),
        )
    }

    private fun extractFromCachedIndex(
        source: RandomAccessSource,
        tier: PreviewTier,
        cachedIndex: RawPreviewIndex,
    ): Result<ExtractedPreview> {
        val (offset, len) = when (tier) {
            PreviewTier.THUMBNAIL -> {
                if (cachedIndex.smallOffset != null && (cachedIndex.smallLen ?: 0) >= 4) {
                    cachedIndex.smallOffset to cachedIndex.smallLen!!
                } else {
                    cachedIndex.fullOffset to (cachedIndex.fullLen ?: 0)
                }
            }
            PreviewTier.FULL -> cachedIndex.fullOffset to (cachedIndex.fullLen ?: 0)
        }

        if (offset == null || len < 4 || len.toLong() > MAX_PREVIEW_BYTES ||
            offset < 0L || offset > source.size || len.toLong() > source.size - offset
        ) {
            val requiredPx = if (tier == PreviewTier.THUMBNAIL) MIN_THUMB_PREVIEW_LONG_EDGE else MIN_PREVIEW_LONG_EDGE
            return Result.failure(
                NoSuchElementException("Cached TIFF preview index has no slice >= ${requiredPx}px"),
            )
        }

        val bytes = BinaryReadHelpers.readExact(source, offset, len)
            ?: return Result.failure(IllegalStateException("Failed to read cached TIFF preview slice"))
        if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) {
            return Result.failure(IllegalArgumentException("Cached TIFF slice missing JPEG SOI marker"))
        }

        val dims = JpegHeaderInspector.inspectDimensions(bytes)
        return Result.success(
            ExtractedPreview(
                jpegBytes = bytes,
                sourceLabel = cachedIndex.sourceLabel.ifBlank { SOURCE_LABEL },
                width = dims?.width,
                height = dims?.height,
                previewIndex = cachedIndex,
            ),
        )
    }

    private fun probeContiguousJpeg(
        source: RandomAccessSource,
        headBuf: ByteArray,
        offset: Long,
        length: Long,
    ): SliceCandidate? {
        if (offset < 0L || length < 4L || length > MAX_PREVIEW_BYTES) return null
        if (offset > source.size || length > source.size - offset) return null

        val probeLen = minOf(length, JPEG_HEADER_PROBE_BYTES.toLong()).toInt()
        val probe = readBuffered(source, headBuf, offset, probeLen) ?: return null
        if ((probe[0].toInt() and 0xFF) != 0xFF || (probe[1].toInt() and 0xFF) != 0xD8) return null

        val probeDims = JpegHeaderInspector.inspectDimensions(probe)
        if (probeDims != null) {
            val cachedFull = if (length == probeLen.toLong()) probe else null
            return SliceCandidate(offset, length.toInt(), probeDims, cachedFull)
        }

        if (length > probeLen.toLong()) {
            val fullBytes = readJpegSlice(source, headBuf, offset, length) ?: return null
            val fullDims = JpegHeaderInspector.inspectDimensions(fullBytes) ?: return null
            return SliceCandidate(offset, length.toInt(), fullDims, fullBytes)
        }
        return null
    }

    private fun pickBetterSmall(current: SliceCandidate?, candidate: SliceCandidate): SliceCandidate {
        if (current == null) return candidate
        return if (candidate.dims.longEdge < current.dims.longEdge ||
            (candidate.dims.longEdge == current.dims.longEdge && candidate.length < current.length)
        ) {
            candidate
        } else {
            current
        }
    }

    private fun pickBetterFull(current: SliceCandidate?, candidate: SliceCandidate): SliceCandidate {
        if (current == null) return candidate
        return if (candidate.dims.longEdge > current.dims.longEdge ||
            (candidate.dims.longEdge == current.dims.longEdge && candidate.length > current.length)
        ) {
            candidate
        } else {
            current
        }
    }

    private fun readBuffered(
        source: RandomAccessSource,
        headBuf: ByteArray,
        offset: Long,
        length: Int,
    ): ByteArray? {
        if (offset < 0L || length < 0) return null
        if (length == 0) return ByteArray(0)
        if (offset <= headBuf.size.toLong() && length.toLong() <= headBuf.size.toLong() - offset) {
            val start = offset.toInt()
            return headBuf.copyOfRange(start, start + length)
        }
        return BinaryReadHelpers.readExact(source, offset, length)
    }

    private fun readJpegSlice(
        source: RandomAccessSource,
        headBuf: ByteArray,
        offset: Long,
        length: Long,
    ): ByteArray? {
        if (offset < 0L || length < 4L || length > MAX_PREVIEW_BYTES) return null
        if (offset > source.size || length > source.size - offset) return null
        val bytes = readBuffered(source, headBuf, offset, length.toInt()) ?: return null
        if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) return null
        return bytes
    }

    private fun readStrippedJpeg(
        source: RandomAccessSource,
        headBuf: ByteArray,
        offsets: List<Long>,
        counts: List<Long>,
    ): ByteArray? {
        if (offsets.isEmpty() || offsets.size != counts.size) return null
        var total = 0L
        for (i in offsets.indices) {
            val off = offsets[i]
            val cnt = counts[i]
            if (off < 0L || cnt <= 0L || off > source.size || cnt > source.size - off) return null
            total += cnt
            if (total > MAX_PREVIEW_BYTES) return null
        }
        if (total < 4L) return null

        val out = ByteArray(total.toInt())
        var cursor = 0
        for (i in offsets.indices) {
            val part = readBuffered(source, headBuf, offsets[i], counts[i].toInt()) ?: return null
            part.copyInto(out, destinationOffset = cursor)
            cursor += part.size
        }
        if ((out[0].toInt() and 0xFF) != 0xFF || (out[1].toInt() and 0xFF) != 0xD8) return null
        return out
    }

    private fun readSingleNumeric(entry: IfdEntry, littleEndian: Boolean): Long? {
        if (entry.count != 1L) return null
        return when (entry.type) {
            1, 2, 6 -> (entry.rawBytes[entry.rawOffset].toLong() and 0xFFL)
            3, 8 -> readUInt16(entry.rawBytes, entry.rawOffset, littleEndian).toLong()
            4, 9, 13 -> entry.valueOrOffset
            else -> null
        }
    }

    private fun readNumericArray(
        source: RandomAccessSource,
        headBuf: ByteArray,
        entry: IfdEntry,
        littleEndian: Boolean,
    ): List<Long> {
        if (entry.count <= 0L || entry.count > 4096L) return emptyList()
        if (entry.count == 1L) {
            return listOfNotNull(readSingleNumeric(entry, littleEndian))
        }
        val elemSize = when (entry.type) {
            3, 8 -> 2
            4, 9, 13 -> 4
            else -> return emptyList()
        }
        val totalBytes = entry.count * elemSize
        if (totalBytes <= 4L) {
            val out = ArrayList<Long>(entry.count.toInt())
            for (i in 0 until entry.count.toInt()) {
                val off = entry.rawOffset + i * elemSize
                val v = if (elemSize == 2) {
                    readUInt16(entry.rawBytes, off, littleEndian).toLong()
                } else {
                    readUInt32(entry.rawBytes, off, littleEndian)
                }
                out += v
            }
            return out
        }

        val dataOffset = entry.valueOrOffset
        if (dataOffset < 8L || dataOffset > source.size || totalBytes > source.size - dataOffset) {
            return emptyList()
        }
        val buf = readBuffered(source, headBuf, dataOffset, totalBytes.toInt()) ?: return emptyList()
        val out = ArrayList<Long>(entry.count.toInt())
        for (i in 0 until entry.count.toInt()) {
            val off = i * elemSize
            val v = if (elemSize == 2) {
                readUInt16(buf, off, littleEndian).toLong()
            } else {
                readUInt32(buf, off, littleEndian)
            }
            out += v
        }
        return out
    }

    private fun readUInt16(bytes: ByteArray, offset: Int, littleEndian: Boolean): Int =
        if (littleEndian) {
            BinaryReadHelpers.readUInt16LE(bytes, offset)
        } else {
            BinaryReadHelpers.readUInt16BE(bytes, offset)
        }

    private fun readUInt32(bytes: ByteArray, offset: Int, littleEndian: Boolean): Long =
        if (littleEndian) {
            BinaryReadHelpers.readUInt32LE(bytes, offset)
        } else {
            BinaryReadHelpers.readUInt32BE(bytes, offset)
        }

    private class SliceCandidate(
        val offset: Long,
        val length: Int,
        val dims: JpegDimensions,
        val cachedBytes: ByteArray? = null,
    )

    private class StrippedCandidate(
        val bytes: ByteArray,
        val dims: JpegDimensions,
    )

    private class IfdEntry(
        val tag: Int,
        val type: Int,
        val count: Long,
        val valueOrOffset: Long,
        val rawBytes: ByteArray,
        val rawOffset: Int,
    )
}
