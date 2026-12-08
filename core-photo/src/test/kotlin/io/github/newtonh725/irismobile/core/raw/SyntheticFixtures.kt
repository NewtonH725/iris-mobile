package io.github.newtonh725.irismobile.core.raw

import java.io.ByteArrayOutputStream

internal object SyntheticFixtures {
    /**
     * Builds a minimal valid JPEG byte stream containing optional APP2 ICC chunk(s) and a SOF marker.
     */
    fun buildJpeg(
        width: Int,
        height: Int,
        sofMarker: Int = 0xC0,
        iccChunks: List<ByteArray> = emptyList(),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // SOI
        out.write(0xFF)
        out.write(0xD8)

        // APP2 ICC chunks
        val total = iccChunks.size
        for ((index, chunk) in iccChunks.withIndex()) {
            val payload = ByteArrayOutputStream()
            payload.write("ICC_PROFILE\u0000".encodeToByteArray())
            payload.write(index + 1)
            payload.write(total)
            payload.write(chunk)
            val payloadBytes = payload.toByteArray()
            val segLen = payloadBytes.size + 2
            out.write(0xFF)
            out.write(0xE2)
            out.write((segLen ushr 8) and 0xFF)
            out.write(segLen and 0xFF)
            out.write(payloadBytes)
        }

        // SOF segment: len = 8 (2 len + 1 precision + 2 height + 2 width + 1 components)
        out.write(0xFF)
        out.write(sofMarker)
        out.write(0x00)
        out.write(0x08)
        out.write(8) // 8-bit precision
        out.write((height ushr 8) and 0xFF)
        out.write(height and 0xFF)
        out.write((width ushr 8) and 0xFF)
        out.write(width and 0xFF)
        out.write(1) // 1 component

        // EOI
        out.write(0xFF)
        out.write(0xD9)
        return out.toByteArray()
    }

    /**
     * Builds a minimal ICC profile byte array with a valid `'desc'` tag containing [description].
     */
    fun buildIccProfileWithDesc(description: String): ByteArray {
        val descAscii = description.encodeToByteArray()
        // 128-byte header + 4-byte tag count + 12-byte tag entry = 144 bytes before tag data
        val tagDataOffset = 144
        val tagSize = 12 + descAscii.size + 1
        val totalSize = tagDataOffset + tagSize
        val out = ByteArray(totalSize)

        // Tag count = 1 (BE)
        writeU32BE(out, 128, 1L)
        // Tag signature 'desc'
        out[132] = 'd'.code.toByte()
        out[133] = 'e'.code.toByte()
        out[134] = 's'.code.toByte()
        out[135] = 'c'.code.toByte()
        writeU32BE(out, 136, tagDataOffset.toLong())
        writeU32BE(out, 140, tagSize.toLong())

        // 'desc' tag type header
        out[tagDataOffset] = 'd'.code.toByte()
        out[tagDataOffset + 1] = 'e'.code.toByte()
        out[tagDataOffset + 2] = 's'.code.toByte()
        out[tagDataOffset + 3] = 'c'.code.toByte()
        writeU32BE(out, tagDataOffset + 8, (descAscii.size + 1).toLong())
        descAscii.copyInto(out, destinationOffset = tagDataOffset + 12)
        return out
    }

    fun buildSyntheticRaf(jpegBytes: ByteArray): ByteArray {
        val headerSize = 92
        val out = ByteArray(headerSize + jpegBytes.size)
        val magic = "FUJIFILMCCD-RAW ".encodeToByteArray()
        magic.copyInto(out, destinationOffset = 0)
        writeU32BE(out, 84, headerSize.toLong())
        writeU32BE(out, 88, jpegBytes.size.toLong())
        jpegBytes.copyInto(out, destinationOffset = headerSize)
        return out
    }

    fun writeU32BE(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = ((value ushr 24) and 0xFFL).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFFL).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFFL).toByte()
        buf[offset + 3] = (value and 0xFFL).toByte()
    }

    fun writeU16LE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    fun writeU32LE(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = (value and 0xFFL).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
    }

    fun writeU16BE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }
}
