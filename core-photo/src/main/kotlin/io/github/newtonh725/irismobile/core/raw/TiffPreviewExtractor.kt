package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.BinaryReadHelpers
import io.github.newtonh725.irismobile.core.io.RandomAccessSource

/**
 * Pure Kotlin TIFF/IFD embedded JPEG preview extractor covering DNG, ARW, NEF, CR2,
 * ORF (Olympus magic `0x4F52`/`0x5352`), RW2 (Panasonic magic `0x0055`), PEF, SRW, RWL, and 3FR.
 */
public object TiffPreviewExtractor {
    private const val MAX_PREVIEW_BYTES = 64 * 1024 * 1024L
    private const val MAX_IFDS_VISITED = 64
    private const val MAX_ENTRIES_PER_IFD = 512

    private const val TAG_COMPRESSION = 0x0103
    private const val TAG_STRIP_OFFSETS = 0x0111
    private const val TAG_STRIP_BYTE_COUNTS = 0x0117
    private const val TAG_SUB_IFDS = 0x014A
    private const val TAG_JPEG_INTERCHANGE_FORMAT = 0x0201
    private const val TAG_JPEG_INTERCHANGE_FORMAT_LENGTH = 0x0202
    private const val TAG_EXIF_IFD = 0x8769

    public fun extract(source: RandomAccessSource): Result<ExtractedPreview> {
        if (source.size < 8L) {
            return Result.failure(IllegalArgumentException("TIFF stream smaller than 8 bytes"))
        }

        val header = BinaryReadHelpers.readExact(source, 0L, 8)
            ?: return Result.failure(IllegalStateException("Failed to read TIFF header"))

        val littleEndian = when {
            header[0] == 0x49.toByte() && header[1] == 0x49.toByte() -> true
            header[0] == 0x4D.toByte() && header[1] == 0x4D.toByte() -> false
            else -> return Result.failure(IllegalArgumentException("Unsupported TIFF byte order"))
        }

        val magic = readUInt16(header, 2, littleEndian)
        // 42 = standard TIFF, 0x4F52/0x5352 = Olympus ORF, 0x0055 = Panasonic RW2
        val validMagic = magic == 42 || magic == 0x4F52 || magic == 0x5352 || magic == 0x0055
        if (!validMagic) {
            return Result.failure(IllegalArgumentException("Invalid TIFF magic: 0x${magic.toString(16)}"))
        }

        val ifd0Offset = readUInt32(header, 4, littleEndian)
        if (ifd0Offset < 8L || ifd0Offset >= source.size) {
            return Result.failure(IllegalArgumentException("Invalid IFD0 offset: $ifd0Offset"))
        }

        val queue = ArrayDeque<Long>()
        val visited = HashSet<Long>()
        queue.addLast(ifd0Offset)

        var bestBytes: ByteArray? = null
        var bestDims: JpegDimensions? = null

        while (queue.isNotEmpty() && visited.size < MAX_IFDS_VISITED) {
            val ifdOffset = queue.removeFirst()
            if (ifdOffset <= 0L || ifdOffset + 2L > source.size || !visited.add(ifdOffset)) {
                continue
            }

            val countBytes = BinaryReadHelpers.readExact(source, ifdOffset, 2) ?: continue
            val entryCount = readUInt16(countBytes, 0, littleEndian)
            if (entryCount <= 0 || entryCount > MAX_ENTRIES_PER_IFD) continue

            val tableSize = entryCount * 12
            if (ifdOffset + 2L + tableSize > source.size) continue
            val entriesBuf = BinaryReadHelpers.readExact(source, ifdOffset + 2L, tableSize) ?: continue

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
                        val subOffsets = readNumericArray(source, entry, littleEndian)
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
                val nextBytes = BinaryReadHelpers.readExact(source, ifdOffset + 2L + tableSize, 4)
                if (nextBytes != null) {
                    val nextOffset = readUInt32(nextBytes, 0, littleEndian)
                    if (nextOffset in 8L until source.size) {
                        queue.addLast(nextOffset)
                    }
                }
            }

            // Candidate 1: JPEGInterchangeFormat
            if (jpegOffset != null && jpegLength != null) {
                val candidate = readJpegSlice(source, jpegOffset, jpegLength)
                if (candidate != null) {
                    val dims = JpegHeaderInspector.inspectDimensions(candidate)
                    if (dims != null && dims.longEdge >= MIN_PREVIEW_LONG_EDGE) {
                        if (bestDims == null || dims.longEdge > bestDims.longEdge) {
                            bestBytes = candidate
                            bestDims = dims
                        }
                    }
                }
            }

            // Candidate 2: StripOffsets + StripByteCounts with JPEG compression (6 or 7)
            if ((compression == 6L || compression == 7L) &&
                stripOffsetsEntry != null &&
                stripCountsEntry != null
            ) {
                val offsets = readNumericArray(source, stripOffsetsEntry, littleEndian)
                val counts = readNumericArray(source, stripCountsEntry, littleEndian)
                val candidate = readStrippedJpeg(source, offsets, counts)
                if (candidate != null) {
                    val dims = JpegHeaderInspector.inspectDimensions(candidate)
                    if (dims != null && dims.longEdge >= MIN_PREVIEW_LONG_EDGE) {
                        if (bestDims == null || dims.longEdge > bestDims.longEdge) {
                            bestBytes = candidate
                            bestDims = dims
                        }
                    }
                }
            }
        }

        val finalBytes = bestBytes
        val finalDims = bestDims
        return if (finalBytes != null && finalDims != null) {
            Result.success(
                ExtractedPreview(
                    jpegBytes = finalBytes,
                    sourceLabel = "TIFF-Preview",
                    width = finalDims.width,
                    height = finalDims.height,
                ),
            )
        } else {
            Result.failure(NoSuchElementException("No embedded JPEG >= ${MIN_PREVIEW_LONG_EDGE}px found in TIFF IFDs"))
        }
    }

    private fun readJpegSlice(
        source: RandomAccessSource,
        offset: Long,
        length: Long,
    ): ByteArray? {
        if (offset < 0L || length < 4L || length > MAX_PREVIEW_BYTES) return null
        if (offset > source.size || length > source.size - offset) return null
        val bytes = BinaryReadHelpers.readExact(source, offset, length.toInt()) ?: return null
        if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) return null
        return bytes
    }

    private fun readStrippedJpeg(
        source: RandomAccessSource,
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
            val part = BinaryReadHelpers.readExact(source, offsets[i], counts[i].toInt()) ?: return null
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
        val buf = BinaryReadHelpers.readExact(source, dataOffset, totalBytes.toInt()) ?: return emptyList()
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

    private class IfdEntry(
        val tag: Int,
        val type: Int,
        val count: Long,
        val valueOrOffset: Long,
        val rawBytes: ByteArray,
        val rawOffset: Int,
    )
}
