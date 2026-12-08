package io.github.newtonh725.irismobile.core.exif

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Sanitizes and formats camera/lens EXIF metadata strings and exposure values
 * matching Iris Desktop v1.4.0 (including Viltrox/Fujifilm NUL & control-char cleanup).
 */
public object ExifSanitizer {
    /**
     * Truncates at the first `NUL` (`0x00`), strips ASCII control characters (`< 0x20`, `0x7F`),
     * trims surrounding whitespace, and returns `null` if blank.
     */
    public fun sanitizeString(raw: String?): String? {
        if (raw == null) return null
        val nulIdx = raw.indexOf('\u0000')
        val truncated = if (nulIdx >= 0) raw.substring(0, nulIdx) else raw
        val sb = StringBuilder(truncated.length)
        var lastWasSpace = false
        for (i in truncated.indices) {
            val ch = truncated[i]
            val code = ch.code
            if (code < 0x20 || code == 0x7F) {
                continue
            }
            if (ch.isWhitespace()) {
                if (sb.isNotEmpty() && !lastWasSpace) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            } else {
                sb.append(ch)
                lastWasSpace = false
            }
        }
        val cleaned = sb.toString().trim()
        return cleaned.ifEmpty { null }
    }

    /**
     * Decodes UTF-8/ASCII bytes up to the first `0x00` byte and sanitizes control characters.
     */
    public fun sanitizeBytes(raw: ByteArray?): String? {
        if (raw == null || raw.isEmpty()) return null
        var len = 0
        while (len < raw.size && raw[len] != 0.toByte()) {
            len++
        }
        if (len == 0) return null
        return sanitizeString(raw.decodeToString(0, len))
    }

    /**
     * Formats shutter speed in seconds: `"1/500s"` for `< 1s`, `"1.5s"` or `"2s"` for `>= 1s`.
     */
    public fun formatShutterSpeed(exposureSeconds: Double?): String? {
        if (exposureSeconds == null || !exposureSeconds.isFinite() || exposureSeconds <= 0.0) {
            return null
        }
        return if (exposureSeconds < 1.0) {
            val denom = (1.0 / exposureSeconds).roundToInt().coerceAtLeast(1)
            if (denom == 1) "1s" else "1/${denom}s"
        } else {
            val roundedInt = exposureSeconds.roundToInt()
            if (abs(exposureSeconds - roundedInt) < 0.05) {
                "${roundedInt}s"
            } else {
                "${formatOneDecimal(exposureSeconds)}s"
            }
        }
    }

    /**
     * Formats f-number as `"f/1.4"`, `"f/4"`, etc.
     */
    public fun formatAperture(fNumber: Double?): String? {
        if (fNumber == null || !fNumber.isFinite() || fNumber <= 0.0) {
            return null
        }
        return "f/${formatCompactDecimal(fNumber)}"
    }

    /**
     * Formats focal length, e.g. `"33 mm (50 mm eq.)"` or `"33 mm"`.
     */
    public fun formatFocalLength(focalMm: Double?, focal35mm: Int? = null): String? {
        if (focalMm == null || !focalMm.isFinite() || focalMm <= 0.0) {
            return null
        }
        val base = "${formatCompactDecimal(focalMm)} mm"
        return if (focal35mm != null && focal35mm > 0 && focal35mm != focalMm.roundToInt()) {
            "$base ($focal35mm mm eq.)"
        } else {
            base
        }
    }

    /**
     * Formats file size: `MB` with 1 decimal (`>= 1 MB`), `KB` with 0 decimals (`>= 1 KB`), or `B`.
     */
    public fun formatFileSize(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val kb = 1024.0
        val mb = 1024.0 * 1024.0
        return if (bytes < 1024L * 1024L) {
            "${(bytes.toDouble() / kb).roundToInt()} KB"
        } else {
            "${formatOneDecimal(bytes.toDouble() / mb)} MB"
        }
    }

    private fun formatCompactDecimal(value: Double): String {
        val tenths = (value * 10.0).roundToInt()
        return if (tenths % 10 == 0) {
            (tenths / 10).toString()
        } else {
            "${tenths / 10}.${abs(tenths % 10)}"
        }
    }

    private fun formatOneDecimal(value: Double): String {
        val tenths = (value * 10.0).roundToInt()
        return "${tenths / 10}.${abs(tenths % 10)}"
    }
}
