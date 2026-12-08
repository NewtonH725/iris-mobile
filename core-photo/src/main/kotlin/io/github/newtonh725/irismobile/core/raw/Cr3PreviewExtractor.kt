package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.BinaryReadHelpers
import io.github.newtonh725.irismobile.core.io.RandomAccessSource

/**
 * Pure Kotlin ISOBMFF box parser for Canon `.CR3` (`ftyp == "crx "`).
 * Walks `moov` -> Canon `uuid` / `PRVW` / `THMB` boxes to extract an embedded JPEG >= 800px.
 */
public object Cr3PreviewExtractor {
    private const val MAX_PREVIEW_BYTES = 64 * 1024 * 1024L
    private const val MAX_BOX_DEPTH = 8
    private const val MAX_BOXES_VISITED = 256

    public fun extract(source: RandomAccessSource): Result<ExtractedPreview> {
        if (source.size < 16L) {
            return Result.failure(IllegalArgumentException("CR3 file smaller than 16 bytes"))
        }

        val firstHeader = BinaryReadHelpers.readExact(source, 0L, 12)
            ?: return Result.failure(IllegalStateException("Failed to read CR3 ftyp box"))
        val ftypType = ascii4(firstHeader, 4)
        val majorBrand = ascii4(firstHeader, 8)
        if (ftypType != "ftyp" || majorBrand != "crx ") {
            return Result.failure(IllegalArgumentException("Not a Canon CR3 ISOBMFF stream ($ftypType/$majorBrand)"))
        }

        val candidates = ArrayList<Candidate>()
        var boxesVisited = 0

        fun walk(start: Long, end: Long, depth: Int) {
            if (depth > MAX_BOX_DEPTH || boxesVisited >= MAX_BOXES_VISITED) return
            var pos = start
            while (pos + 8L <= end && boxesVisited < MAX_BOXES_VISITED) {
                boxesVisited++
                val hdr = BinaryReadHelpers.readExact(source, pos, 8) ?: break
                val size32 = BinaryReadHelpers.readUInt32BE(hdr, 0)
                val type = ascii4(hdr, 4)

                val headerSize: Long
                val boxSize: Long
                when (size32) {
                    0L -> {
                        headerSize = 8L
                        boxSize = end - pos
                    }
                    1L -> {
                        if (pos + 16L > end) break
                        val ext = BinaryReadHelpers.readExact(source, pos + 8L, 8) ?: break
                        val hi = BinaryReadHelpers.readUInt32BE(ext, 0)
                        val lo = BinaryReadHelpers.readUInt32BE(ext, 4)
                        headerSize = 16L
                        boxSize = (hi shl 32) or lo
                    }
                    else -> {
                        headerSize = 8L
                        boxSize = size32
                    }
                }

                if (boxSize < headerSize || pos > end - boxSize) break
                val payloadStart = pos + headerSize
                val boxEnd = pos + boxSize

                when (type) {
                    "moov", "trak", "mdia" -> walk(payloadStart, boxEnd, depth + 1)
                    "uuid" -> {
                        // Canon CR3 uuid container has a 16-byte UUID followed by nested ISOBMFF boxes
                        if (payloadStart + 16L < boxEnd) {
                            walk(payloadStart + 16L, boxEnd, depth + 1)
                        }
                    }
                    "PRVW", "THMB" -> {
                        extractJpegFromPreviewBox(source, payloadStart, boxEnd)?.let { bytes ->
                            val dims = JpegHeaderInspector.inspectDimensions(bytes)
                            if (dims != null && dims.longEdge >= MIN_PREVIEW_LONG_EDGE) {
                                candidates += Candidate(
                                    bytes = bytes,
                                    dims = dims,
                                    isPrvw = (type == "PRVW"),
                                )
                            }
                        }
                    }
                }

                pos = boxEnd
            }
        }

        walk(0L, source.size, 0)

        val best = candidates.maxWithOrNull(
            compareBy<Candidate> { it.isPrvw }.thenBy { it.dims.longEdge },
        ) ?: return Result.failure(
            NoSuchElementException("No embedded JPEG >= ${MIN_PREVIEW_LONG_EDGE}px found in CR3 boxes"),
        )

        return Result.success(
            ExtractedPreview(
                jpegBytes = best.bytes,
                sourceLabel = "CR3-Preview",
                width = best.dims.width,
                height = best.dims.height,
            ),
        )
    }

    private fun extractJpegFromPreviewBox(
        source: RandomAccessSource,
        payloadStart: Long,
        boxEnd: Long,
    ): ByteArray? {
        val payloadLen = boxEnd - payloadStart
        if (payloadLen < 8L || payloadLen > MAX_PREVIEW_BYTES) return null

        // Scan up to first 64 bytes of box payload for JPEG SOI 0xFF 0xD8 (handles PRVW 12/16-byte headers).
        val probeLen = minOf(payloadLen, 64L).toInt()
        val probe = BinaryReadHelpers.readExact(source, payloadStart, probeLen) ?: return null
        var soiOffsetInProbe = -1
        for (i in 0 until probeLen - 1) {
            if ((probe[i].toInt() and 0xFF) == 0xFF && (probe[i + 1].toInt() and 0xFF) == 0xD8) {
                soiOffsetInProbe = i
                break
            }
        }
        if (soiOffsetInProbe < 0) return null

        val jpegStart = payloadStart + soiOffsetInProbe
        val jpegLen = (boxEnd - jpegStart).toInt()
        if (jpegLen < 4) return null
        return BinaryReadHelpers.readExact(source, jpegStart, jpegLen)
    }

    private fun ascii4(bytes: ByteArray, offset: Int): String {
        val chars = CharArray(4)
        for (i in 0 until 4) {
            chars[i] = (bytes[offset + i].toInt() and 0xFF).toChar()
        }
        return chars.concatToString()
    }

    private class Candidate(
        val bytes: ByteArray,
        val dims: JpegDimensions,
        val isPrvw: Boolean,
    )
}
