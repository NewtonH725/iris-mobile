package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.BinaryReadHelpers
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.PreviewTier
import io.github.newtonh725.irismobile.core.model.RawPreviewIndex

/**
 * Pure Kotlin ISOBMFF box parser for Canon `.CR3` (`ftyp == "crx "`).
 * Walks `moov` -> Canon `uuid` / `PRVW` / `THMB` boxes using header-only probing
 * to build a Dual-Tier [RawPreviewIndex] (`THMB >= 320 px` for thumbnail, `PRVW >= 800 px` for full),
 * performing a single `readAt(offset, len)` for the requested [PreviewTier].
 */
public object Cr3PreviewExtractor {
    private const val SOURCE_LABEL = "CR3-Preview"
    private const val MAX_PREVIEW_BYTES = 64 * 1024 * 1024L
    private const val JPEG_HEADER_PROBE_BYTES = 65_536L
    private const val MAX_BOX_DEPTH = 8
    private const val MAX_BOXES_VISITED = 256

    public fun extract(
        source: RandomAccessSource,
        tier: PreviewTier = PreviewTier.FULL,
        cachedIndex: RawPreviewIndex? = null,
    ): Result<ExtractedPreview> {
        if (cachedIndex != null) {
            return extractFromCachedIndex(source, tier, cachedIndex)
        }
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

        val smallCandidates = ArrayList<Candidate>()
        val fullCandidates = ArrayList<Candidate>()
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
                        probeJpegInPreviewBox(source, payloadStart, boxEnd, isPrvw = (type == "PRVW"))?.let { cand ->
                            if (cand.dims.longEdge >= MIN_THUMB_PREVIEW_LONG_EDGE) {
                                smallCandidates += cand
                            }
                            if (cand.dims.longEdge >= MIN_PREVIEW_LONG_EDGE) {
                                fullCandidates += cand
                            }
                        }
                    }
                }

                pos = boxEnd
            }
        }

        walk(0L, source.size, 0)

        val bestSmall = smallCandidates.minWithOrNull(
            compareBy<Candidate> { it.isPrvw }.thenBy { it.dims.longEdge }.thenBy { it.length },
        )
        val bestFull = fullCandidates.maxWithOrNull(
            compareBy<Candidate> { it.isPrvw }.thenBy { it.dims.longEdge },
        )

        val index = RawPreviewIndex(
            smallOffset = bestSmall?.offset,
            smallLen = bestSmall?.length,
            fullOffset = bestFull?.offset,
            fullLen = bestFull?.length,
            orientation = 1,
            sourceLabel = SOURCE_LABEL,
        )

        val chosen = when (tier) {
            PreviewTier.THUMBNAIL -> bestSmall ?: bestFull
            PreviewTier.FULL -> bestFull
        } ?: run {
            val requiredPx = if (tier == PreviewTier.THUMBNAIL) MIN_THUMB_PREVIEW_LONG_EDGE else MIN_PREVIEW_LONG_EDGE
            return Result.failure(
                NoSuchElementException("No embedded JPEG >= ${requiredPx}px found in CR3 boxes"),
            )
        }

        val bytes = chosen.cachedBytes ?: BinaryReadHelpers.readExact(source, chosen.offset, chosen.length)
            ?: return Result.failure(IllegalStateException("Failed to read CR3 preview box"))

        return Result.success(
            ExtractedPreview(
                jpegBytes = bytes,
                sourceLabel = SOURCE_LABEL,
                width = chosen.dims.width,
                height = chosen.dims.height,
                previewIndex = index,
            ),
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
                NoSuchElementException("Cached CR3 preview index has no slice >= ${requiredPx}px"),
            )
        }
        val bytes = BinaryReadHelpers.readExact(source, offset, len)
            ?: return Result.failure(IllegalStateException("Failed to read cached CR3 preview slice"))
        if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) {
            return Result.failure(IllegalArgumentException("Cached CR3 slice missing JPEG SOI marker"))
        }
        val dims = JpegHeaderInspector.inspectDimensions(bytes)
        return Result.success(
            ExtractedPreview(
                jpegBytes = bytes,
                sourceLabel = SOURCE_LABEL,
                width = dims?.width,
                height = dims?.height,
                previewIndex = cachedIndex,
            ),
        )
    }

    private fun probeJpegInPreviewBox(
        source: RandomAccessSource,
        payloadStart: Long,
        boxEnd: Long,
        isPrvw: Boolean,
    ): Candidate? {
        val payloadLen = boxEnd - payloadStart
        if (payloadLen < 8L || payloadLen > MAX_PREVIEW_BYTES) return null

        // Scan up to first 64 bytes of box payload for JPEG SOI 0xFF 0xD8 (handles PRVW/THMB headers).
        val headerProbeLen = minOf(payloadLen, 64L).toInt()
        val headerProbe = BinaryReadHelpers.readExact(source, payloadStart, headerProbeLen) ?: return null
        var soiOffsetInProbe = -1
        for (i in 0 until headerProbeLen - 1) {
            if ((headerProbe[i].toInt() and 0xFF) == 0xFF && (headerProbe[i + 1].toInt() and 0xFF) == 0xD8) {
                soiOffsetInProbe = i
                break
            }
        }
        if (soiOffsetInProbe < 0) return null

        val jpegStart = payloadStart + soiOffsetInProbe
        val jpegLenLong = boxEnd - jpegStart
        if (jpegLenLong < 4L || jpegLenLong > MAX_PREVIEW_BYTES) return null
        val jpegLen = jpegLenLong.toInt()

        val dimProbeLen = minOf(jpegLenLong, JPEG_HEADER_PROBE_BYTES).toInt()
        val dimProbe = BinaryReadHelpers.readExact(source, jpegStart, dimProbeLen) ?: return null
        val dims = JpegHeaderInspector.inspectDimensions(dimProbe)
        if (dims != null) {
            val cachedFull = if (dimProbeLen == jpegLen) dimProbe else null
            return Candidate(jpegStart, jpegLen, dims, isPrvw, cachedFull)
        }

        if (jpegLen > dimProbeLen) {
            val fullBytes = BinaryReadHelpers.readExact(source, jpegStart, jpegLen) ?: return null
            val fullDims = JpegHeaderInspector.inspectDimensions(fullBytes) ?: return null
            return Candidate(jpegStart, jpegLen, fullDims, isPrvw, fullBytes)
        }
        return null
    }

    private fun ascii4(bytes: ByteArray, offset: Int): String {
        val chars = CharArray(4)
        for (i in 0 until 4) {
            chars[i] = (bytes[offset + i].toInt() and 0xFF).toChar()
        }
        return chars.concatToString()
    }

    private class Candidate(
        val offset: Long,
        val length: Int,
        val dims: JpegDimensions,
        val isPrvw: Boolean,
        val cachedBytes: ByteArray? = null,
    )
}
