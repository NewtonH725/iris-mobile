package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.BinaryReadHelpers

public data class JpegDimensions(
    public val width: Int,
    public val height: Int,
) {
    public val longEdge: Int
        get() = maxOf(width, height)
}

/**
 * Inspects JPEG headers without decoding pixels to extract SOF dimensions and APP2 ICC profile info.
 */
public object JpegHeaderInspector {
    private const val MAX_ICC_SCAN_BYTES = 256 * 1024
    private const val MAX_ICC_PROFILE_BYTES = 2 * 1024 * 1024
    private val ICC_SIGNATURE = byteArrayOf(
        'I'.code.toByte(), 'C'.code.toByte(), 'C'.code.toByte(), '_'.code.toByte(),
        'P'.code.toByte(), 'R'.code.toByte(), 'O'.code.toByte(), 'F'.code.toByte(),
        'I'.code.toByte(), 'L'.code.toByte(), 'E'.code.toByte(), 0x00,
    )

    /**
     * Parses SOF0 (`0xC0`), SOF1 (`0xC1`), and SOF2 (`0xC2`) markers to extract `(width, height)`.
     */
    public fun inspectDimensions(bytes: ByteArray): JpegDimensions? {
        if (bytes.size < 4) return null
        if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) {
            return null
        }

        var pos = 2
        while (pos + 1 < bytes.size) {
            // Skip fill 0xFF bytes before marker code
            while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) != 0xFF) {
                pos++
            }
            while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) == 0xFF) {
                pos++
            }
            if (pos >= bytes.size) break

            val marker = bytes[pos].toInt() and 0xFF
            pos++ // now pos points right after the 2-byte marker (to segment length or next marker)

            when (marker) {
                0x00, 0x01, 0xD8, in 0xD0..0xD7 -> continue
                0xD9, 0xDA -> break // EOI or SOS: image data begins
                0xC0, 0xC1, 0xC2 -> {
                    if (pos + 7 > bytes.size) return null
                    val segLen = BinaryReadHelpers.readUInt16BE(bytes, pos)
                    if (segLen < 7) return null
                    val height = BinaryReadHelpers.readUInt16BE(bytes, pos + 3)
                    val width = BinaryReadHelpers.readUInt16BE(bytes, pos + 5)
                    return if (width > 0 && height > 0) {
                        JpegDimensions(width = width, height = height)
                    } else {
                        null
                    }
                }
                else -> {
                    if (pos + 2 > bytes.size) break
                    val segLen = BinaryReadHelpers.readUInt16BE(bytes, pos)
                    if (segLen < 2 || pos + segLen > bytes.size) break
                    pos += segLen
                }
            }
        }
        return null
    }

    /**
     * Scans the first 256 KB of a JPEG for `APP2` (`0xFFE2`) `ICC_PROFILE\0` chunks,
     * reassembles the profile, and classifies common color spaces (`Display P3`, `Adobe RGB`,
     * `ProPhoto RGB`, `sRGB`, or `Embedded ICC`). Returns `"sRGB"` when no ICC profile exists.
     */
    public fun inspectColorProfile(bytes: ByteArray): String =
        inspectEmbeddedColorProfile(bytes) ?: "sRGB"

    /**
     * Returns the classified embedded `APP2` ICC profile name, or `null` if no ICC profile
     * chunks are present in the JPEG header.
     */
    public fun inspectEmbeddedColorProfile(bytes: ByteArray): String? {
        if (bytes.size < 4) return null
        if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) {
            return null
        }

        val scanLimit = minOf(bytes.size, MAX_ICC_SCAN_BYTES)
        val chunks = LinkedHashMap<Int, ByteArray>()
        var expectedTotal = 0

        var pos = 2
        while (pos + 1 < scanLimit) {
            while (pos < scanLimit && (bytes[pos].toInt() and 0xFF) != 0xFF) {
                pos++
            }
            while (pos < scanLimit && (bytes[pos].toInt() and 0xFF) == 0xFF) {
                pos++
            }
            if (pos >= scanLimit) break

            val marker = bytes[pos].toInt() and 0xFF
            pos++

            when (marker) {
                0x00, 0x01, in 0xD0..0xD8 -> continue
                0xD9, 0xDA -> break
                0xE2 -> {
                    if (pos + 2 > scanLimit) break
                    val segLen = BinaryReadHelpers.readUInt16BE(bytes, pos)
                    if (segLen < 2 || pos + segLen > bytes.size) break
                    val payloadStart = pos + 2
                    val payloadLen = segLen - 2
                    if (payloadLen >= 14 && matchesIccSignature(bytes, payloadStart)) {
                        val seqNo = bytes[payloadStart + 12].toInt() and 0xFF
                        val totalChunks = bytes[payloadStart + 13].toInt() and 0xFF
                        if (seqNo >= 1 && totalChunks >= 1) {
                            expectedTotal = maxOf(expectedTotal, totalChunks)
                            val chunkData = bytes.copyOfRange(payloadStart + 14, payloadStart + payloadLen)
                            chunks[seqNo] = chunkData
                        }
                    }
                    pos += segLen
                }
                else -> {
                    if (pos + 2 > scanLimit) break
                    val segLen = BinaryReadHelpers.readUInt16BE(bytes, pos)
                    if (segLen < 2 || pos + segLen > bytes.size) break
                    pos += segLen
                }
            }
        }

        if (chunks.isEmpty()) return null

        var totalBytes = 0L
        val ordered = chunks.entries.sortedBy { it.key }
        for ((_, chunk) in ordered) {
            totalBytes += chunk.size.toLong()
            if (totalBytes > MAX_ICC_PROFILE_BYTES) return "Embedded ICC"
        }

        val icc = ByteArray(totalBytes.toInt())
        var offset = 0
        for ((_, chunk) in ordered) {
            chunk.copyInto(icc, destinationOffset = offset)
            offset += chunk.size
        }

        return classifyIccProfile(icc)
    }

    private fun matchesIccSignature(bytes: ByteArray, start: Int): Boolean {
        if (start + ICC_SIGNATURE.size > bytes.size) return false
        for (i in ICC_SIGNATURE.indices) {
            if (bytes[start + i] != ICC_SIGNATURE[i]) return false
        }
        return true
    }

    private fun classifyIccProfile(icc: ByteArray): String {
        val descText = extractDescriptionTagText(icc)
        val combined = descText ?: extractPrintableText(icc)

        return when {
            containsIgnoreCase(combined, "Display P3") ||
                containsIgnoreCase(combined, "DCI-P3") ||
                containsIgnoreCase(combined, "P3") && containsIgnoreCase(combined, "Display") -> "Display P3"
            containsIgnoreCase(combined, "Adobe RGB") -> "Adobe RGB"
            containsIgnoreCase(combined, "ProPhoto") -> "ProPhoto RGB"
            containsIgnoreCase(combined, "sRGB") -> "sRGB"
            else -> "Embedded ICC"
        }
    }

    private fun extractDescriptionTagText(icc: ByteArray): String? {
        if (icc.size < 132) return null
        val tagCount = BinaryReadHelpers.readUInt32BE(icc, 128)
        if (tagCount <= 0L || tagCount > 256L) return null
        val tableEnd = 132L + tagCount * 12L
        if (tableEnd > icc.size) return null

        for (i in 0 until tagCount.toInt()) {
            val entryOffset = 132 + i * 12
            // 'desc' = 0x64657363
            if (icc[entryOffset] == 'd'.code.toByte() &&
                icc[entryOffset + 1] == 'e'.code.toByte() &&
                icc[entryOffset + 2] == 's'.code.toByte() &&
                icc[entryOffset + 3] == 'c'.code.toByte()
            ) {
                val tagOffset = BinaryReadHelpers.readUInt32BE(icc, entryOffset + 4)
                val tagSize = BinaryReadHelpers.readUInt32BE(icc, entryOffset + 8)
                if (tagOffset < 132L || tagSize < 12L || tagOffset + tagSize > icc.size) {
                    return null
                }
                val start = tagOffset.toInt()
                val end = (tagOffset + tagSize).toInt()
                return extractPrintableText(icc.copyOfRange(start, end))
            }
        }
        return null
    }

    private fun extractPrintableText(bytes: ByteArray): String {
        val limit = minOf(bytes.size, 8192)
        val sb = StringBuilder(limit)
        for (i in 0 until limit) {
            val b = bytes[i].toInt() and 0xFF
            if (b in 0x20..0x7E) {
                sb.append(b.toChar())
            } else if (b != 0) {
                sb.append(' ')
            }
        }
        return sb.toString()
    }

    private fun containsIgnoreCase(haystack: String, needle: String): Boolean =
        haystack.indexOf(needle, ignoreCase = true) >= 0
}
