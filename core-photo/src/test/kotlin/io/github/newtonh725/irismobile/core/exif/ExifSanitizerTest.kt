package io.github.newtonh725.irismobile.core.exif

import io.github.newtonh725.irismobile.core.model.ExifInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExifSanitizerTest {
    @Test
    fun truncatesAtNulAndStripsControlCharacters() {
        val dirty = "Viltrox\u0007 AF  33mm\u0000GARBAGE_TAIL\u0003"
        assertEquals("Viltrox AF 33mm", ExifSanitizer.sanitizeString(dirty))
        assertNull(ExifSanitizer.sanitizeString("\u0000anything"))
        assertNull(ExifSanitizer.sanitizeString(" \u0001\u007F "))

        val bytes = byteArrayOf('X'.code.toByte(), '-'.code.toByte(), 'T'.code.toByte(), '5'.code.toByte(), 0, 'Z'.code.toByte())
        assertEquals("X-T5", ExifSanitizer.sanitizeBytes(bytes))
    }

    @Test
    fun formatsExposureApertureFocalAndSizesCorrectly() {
        assertEquals("1/500s", ExifSanitizer.formatShutterSpeed(0.002))
        assertEquals("1.5s", ExifSanitizer.formatShutterSpeed(1.5))
        assertEquals("2s", ExifSanitizer.formatShutterSpeed(2.0))
        assertEquals("f/1.4", ExifSanitizer.formatAperture(1.4))
        assertEquals("33 mm (50 mm eq.)", ExifSanitizer.formatFocalLength(33.0, 50))
        assertEquals("50 mm", ExifSanitizer.formatFocalLength(50.0, 50))

        assertEquals("512 B", ExifSanitizer.formatFileSize(512))
        assertEquals("15 KB", ExifSanitizer.formatFileSize(15 * 1024L))
        assertEquals("24.5 MB", ExifSanitizer.formatFileSize((24.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun formatsExifPillWithMiddleDotSeparator() {
        val info = ExifInfo(
            focalLengthMm = 33.0,
            aperture = 1.4,
            shutterSpeed = "1/500s",
            iso = 160,
            colorProfile = "sRGB",
        )
        assertEquals("33mm  ·  f/1.4  ·  1/500s  ·  ISO 160  ·  sRGB", info.formatExifPill())
    }
}
