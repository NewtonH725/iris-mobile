package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.ByteArrayRandomAccessSource
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RawExtractorsTest {
    @Test
    fun jpegHeaderInspectorParsesSofAndMultiChunkDisplayP3Icc() {
        val icc = SyntheticFixtures.buildIccProfileWithDesc("Display P3")
        val mid = icc.size / 2
        val jpeg = SyntheticFixtures.buildJpeg(
            width = 1600,
            height = 1066,
            sofMarker = 0xC2,
            iccChunks = listOf(icc.copyOfRange(0, mid), icc.copyOfRange(mid, icc.size)),
        )

        val dims = JpegHeaderInspector.inspectDimensions(jpeg)
        assertEquals(JpegDimensions(1600, 1066), dims)
        assertEquals("Display P3", JpegHeaderInspector.inspectColorProfile(jpeg))

        val srgbJpeg = SyntheticFixtures.buildJpeg(width = 1200, height = 800, sofMarker = 0xC0)
        assertEquals("sRGB", JpegHeaderInspector.inspectColorProfile(srgbJpeg))
        assertNull(JpegHeaderInspector.inspectEmbeddedColorProfile(srgbJpeg))
        assertNull(JpegHeaderInspector.inspectDimensions(byteArrayOf(0x00, 0x01)))
    }

    @Test
    fun rafFastPathExtractsEmbeddedJpegAndRejectsCorruptHeaders() {
        val jpeg = SyntheticFixtures.buildJpeg(width = 2048, height = 1365)
        val rafBytes = SyntheticFixtures.buildSyntheticRaf(jpeg)

        val res = RafFastPath.extract(ByteArrayRandomAccessSource(rafBytes))
        assertTrue(res.isSuccess)
        val preview = res.getOrThrow()
        assertEquals("RAF-FastPath", preview.sourceLabel)
        assertEquals(2048, preview.width)
        assertEquals(1365, preview.height)
        assertTrue(preview.jpegBytes.contentEquals(jpeg))

        // Corrupt offset past EOF must return Result.failure cleanly
        val corrupt = rafBytes.copyOf()
        SyntheticFixtures.writeU32BE(corrupt, 88, 999_999L)
        assertTrue(RafFastPath.extract(ByteArrayRandomAccessSource(corrupt)).isFailure)
    }

    @Test
    fun tiffPreviewExtractorFindsLargestSubIfdPreviewInLittleAndBigEndian() {
        val smallThumb = SyntheticFixtures.buildJpeg(width = 160, height = 120)
        val largePreview = SyntheticFixtures.buildJpeg(width = 1620, height = 1080)

        // Layout:
        // 0..7: TIFF LE header -> IFD0 at 8
        // 8..47: IFD0 (3 entries: 0x0201 thumb off, 0x0202 thumb len, 0x014A SubIFDs -> 52) + next IFD = 0
        // 52..79: SubIFD (2 entries: 0x0201 large off, 0x0202 large len) + next IFD = 0
        // 84..: smallThumb, then largePreview
        val ifd0Offset = 8
        val subIfdOffset = ifd0Offset + 2 + 3 * 12 + 4 // 48
        val dataStart = subIfdOffset + 2 + 2 * 12 + 4 // 78
        val smallOffset = dataStart
        val largeOffset = smallOffset + smallThumb.size
        val buf = ByteArray(largeOffset + largePreview.size)

        // Header "II" + 42 + IFD0 offset
        buf[0] = 'I'.code.toByte()
        buf[1] = 'I'.code.toByte()
        SyntheticFixtures.writeU16LE(buf, 2, 42)
        SyntheticFixtures.writeU32LE(buf, 4, ifd0Offset.toLong())

        // IFD0: 3 entries (SubIFDs using TIFF type 13 = IFD)
        SyntheticFixtures.writeU16LE(buf, ifd0Offset, 3)
        writeIfdEntryLE(buf, ifd0Offset + 2, 0x0201, 4, 1, smallOffset.toLong())
        writeIfdEntryLE(buf, ifd0Offset + 14, 0x0202, 4, 1, smallThumb.size.toLong())
        writeIfdEntryLE(buf, ifd0Offset + 26, 0x014A, 13, 1, subIfdOffset.toLong())
        SyntheticFixtures.writeU32LE(buf, ifd0Offset + 38, 0L)

        // SubIFD: 2 entries
        SyntheticFixtures.writeU16LE(buf, subIfdOffset, 2)
        writeIfdEntryLE(buf, subIfdOffset + 2, 0x0201, 4, 1, largeOffset.toLong())
        writeIfdEntryLE(buf, subIfdOffset + 14, 0x0202, 4, 1, largePreview.size.toLong())
        SyntheticFixtures.writeU32LE(buf, subIfdOffset + 26, 0L)

        smallThumb.copyInto(buf, destinationOffset = smallOffset)
        largePreview.copyInto(buf, destinationOffset = largeOffset)

        val result = TiffPreviewExtractor.extract(ByteArrayRandomAccessSource(buf))
        assertTrue(result.isSuccess)
        val preview = result.getOrThrow()
        assertEquals("TIFF-Preview", preview.sourceLabel)
        assertEquals(1620, preview.width)
        assertEquals(1080, preview.height)
    }

    @Test
    fun tiffPreviewExtractorSupportsBigEndianStripOffsetsJpeg() {
        val jpeg = SyntheticFixtures.buildJpeg(width = 1000, height = 750)
        val ifd0Offset = 8
        val dataStart = ifd0Offset + 2 + 3 * 12 + 4 // 48
        val buf = ByteArray(dataStart + jpeg.size)

        buf[0] = 'M'.code.toByte()
        buf[1] = 'M'.code.toByte()
        SyntheticFixtures.writeU16BE(buf, 2, 42)
        SyntheticFixtures.writeU32BE(buf, 4, ifd0Offset.toLong())

        SyntheticFixtures.writeU16BE(buf, ifd0Offset, 3)
        // Compression = 7 (SHORT inline in BE high 16 bits or valueOrOffset? wait: our reader reads rawBytes at rawOffset)
        writeIfdEntryBE(buf, ifd0Offset + 2, 0x0103, 3, 1, (7L shl 16))
        writeIfdEntryBE(buf, ifd0Offset + 14, 0x0111, 4, 1, dataStart.toLong())
        writeIfdEntryBE(buf, ifd0Offset + 26, 0x0117, 4, 1, jpeg.size.toLong())
        SyntheticFixtures.writeU32BE(buf, ifd0Offset + 38, 0L)
        jpeg.copyInto(buf, destinationOffset = dataStart)

        val result = TiffPreviewExtractor.extract(ByteArrayRandomAccessSource(buf))
        assertTrue(result.isSuccess)
        assertEquals(1000, result.getOrThrow().width)
    }

    @Test
    fun cr3PreviewExtractorParsesIsobmffMoovUuidPrvwBox() {
        val thumb = SyntheticFixtures.buildJpeg(width = 320, height = 240)
        val prvwJpeg = SyntheticFixtures.buildJpeg(width = 1920, height = 1280)

        val thmbBox = buildIsoBox("THMB", ByteArray(12) + thumb)
        val prvwHeader = ByteArray(12).apply {
            SyntheticFixtures.writeU16BE(this, 4, 1920)
            SyntheticFixtures.writeU16BE(this, 6, 1280)
            SyntheticFixtures.writeU32BE(this, 8, prvwJpeg.size.toLong())
        }
        val prvwBox = buildIsoBox("PRVW", prvwHeader + prvwJpeg)
        val uuidBytes = ByteArray(16) { 0x42 }
        val uuidBox = buildIsoBox("uuid", uuidBytes + thmbBox + prvwBox)
        val moovBox = buildIsoBox("moov", uuidBox)
        val ftypBox = buildIsoBox("ftyp", "crx \u0000\u0000\u0000\u0001crx ".encodeToByteArray())

        val cr3 = ftypBox + moovBox
        val res = Cr3PreviewExtractor.extract(ByteArrayRandomAccessSource(cr3))
        assertTrue(res.isSuccess)
        val preview = res.getOrThrow()
        assertEquals("CR3-Preview", preview.sourceLabel)
        assertEquals(1920, preview.width)
        assertEquals(1280, preview.height)
    }

    @Test
    fun previewExtractorEnforcesPriorityAnd800PxThreshold() {
        val jpgRef = FileRef("A.JPG", "/A.JPG")
        val rawRef = FileRef("A.RAF", "/A.RAF")
        val pairAsset = PhotoAsset(
            id = 1L,
            stem = "A",
            rawRef = rawRef,
            jpgRef = jpgRef,
            kind = AssetKind.RAW_PLUS_JPG,
            fileSizeBytes = 100L,
            modifiedTsSeconds = 1L,
        )
        val direct = PreviewExtractor.extract(pairAsset) { null }
        assertIs<PreviewResult.DirectStandardImage>(direct)
        assertEquals(jpgRef, direct.ref)

        // Small preview (< 800px) triggers RequiresPlatformFallback
        val tinyJpeg = SyntheticFixtures.buildJpeg(width = 640, height = 480)
        val tinyRaf = SyntheticFixtures.buildSyntheticRaf(tinyJpeg)
        val rawOnly = PhotoAsset(
            id = 2L,
            stem = "B",
            rawRef = FileRef("B.RAF", "/B.RAF"),
            kind = AssetKind.RAW_ONLY,
            fileSizeBytes = 100L,
            modifiedTsSeconds = 1L,
        )
        val fallback = PreviewExtractor.extract(rawOnly) { ByteArrayRandomAccessSource(tinyRaf) }
        assertIs<PreviewResult.RequiresPlatformFallback>(fallback)
    }

    private fun writeIfdEntryLE(buf: ByteArray, off: Int, tag: Int, type: Int, count: Long, valOrOff: Long) {
        SyntheticFixtures.writeU16LE(buf, off, tag)
        SyntheticFixtures.writeU16LE(buf, off + 2, type)
        SyntheticFixtures.writeU32LE(buf, off + 4, count)
        SyntheticFixtures.writeU32LE(buf, off + 8, valOrOff)
    }

    private fun writeIfdEntryBE(buf: ByteArray, off: Int, tag: Int, type: Int, count: Long, valOrOff: Long) {
        SyntheticFixtures.writeU16BE(buf, off, tag)
        SyntheticFixtures.writeU16BE(buf, off + 2, type)
        SyntheticFixtures.writeU32BE(buf, off + 4, count)
        SyntheticFixtures.writeU32BE(buf, off + 8, valOrOff)
    }

    private fun buildIsoBox(type: String, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        val out = ByteArrayOutputStream(total)
        val lenBytes = ByteArray(4)
        SyntheticFixtures.writeU32BE(lenBytes, 0, total.toLong())
        out.write(lenBytes)
        out.write(type.encodeToByteArray(), 0, 4)
        out.write(payload)
        return out.toByteArray()
    }
}
