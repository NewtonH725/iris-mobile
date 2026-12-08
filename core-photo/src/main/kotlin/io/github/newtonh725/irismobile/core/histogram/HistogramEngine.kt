package io.github.newtonh725.irismobile.core.histogram

public class RgbHistogram(
    public val r: IntArray,
    public val g: IntArray,
    public val b: IntArray,
    public val luma: IntArray,
) {
    init {
        require(r.size == 256 && g.size == 256 && b.size == 256 && luma.size == 256) {
            "All histogram channels must have 256 bins"
        }
    }

    /**
     * Normalizes all 4 channels into `[0f, 1f]` using interior bins `1..254` to avoid
     * clipping spikes at 0 or 255. Falls back to `0..255` only if all interior bins are 0.
     */
    public fun normalized(): NormalizedHistogram {
        var peak = 0
        for (i in 1..254) {
            if (r[i] > peak) peak = r[i]
            if (g[i] > peak) peak = g[i]
            if (b[i] > peak) peak = b[i]
            if (luma[i] > peak) peak = luma[i]
        }

        if (peak == 0) {
            for (i in 0..255) {
                if (r[i] > peak) peak = r[i]
                if (g[i] > peak) peak = g[i]
                if (b[i] > peak) peak = b[i]
                if (luma[i] > peak) peak = luma[i]
            }
        }

        val rNorm = FloatArray(256)
        val gNorm = FloatArray(256)
        val bNorm = FloatArray(256)
        val lNorm = FloatArray(256)

        if (peak <= 0) {
            return NormalizedHistogram(rNorm, gNorm, bNorm, lNorm)
        }

        val invPeak = 1f / peak.toFloat()
        for (i in 0..255) {
            rNorm[i] = (r[i] * invPeak).coerceIn(0f, 1f)
            gNorm[i] = (g[i] * invPeak).coerceIn(0f, 1f)
            bNorm[i] = (b[i] * invPeak).coerceIn(0f, 1f)
            lNorm[i] = (luma[i] * invPeak).coerceIn(0f, 1f)
        }
        return NormalizedHistogram(rNorm, gNorm, bNorm, lNorm)
    }
}

public class NormalizedHistogram(
    public val r: FloatArray,
    public val g: FloatArray,
    public val b: FloatArray,
    public val luma: FloatArray,
)

/**
 * Pure Kotlin RGB + Rec.709 Luma histogram engine matching Iris Desktop v1.4.0.
 */
public object HistogramEngine {
    private const val TARGET_SAMPLE_PIXELS = 150_000

    /**
     * Computes 256-bin R, G, B, and Rec.709 luminance histograms from packed ARGB `IntArray` pixels.
     * Uses adaptive stride `step = (totalPixels / 150_000).coerceAtLeast(1)` and integer Rec.709:
     * `((54 * r + 183 * g + 19 * b + 128) ushr 8).coerceIn(0, 255)`.
     */
    public fun computeFromArgb(pixels: IntArray): RgbHistogram {
        val rHist = IntArray(256)
        val gHist = IntArray(256)
        val bHist = IntArray(256)
        val lumaHist = IntArray(256)

        val totalPixels = pixels.size
        if (totalPixels == 0) {
            return RgbHistogram(rHist, gHist, bHist, lumaHist)
        }

        val step = (totalPixels / TARGET_SAMPLE_PIXELS).coerceAtLeast(1)
        var i = 0
        while (i < totalPixels) {
            val argb = pixels[i]
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val y = ((54 * r + 183 * g + 19 * b + 128) ushr 8).coerceIn(0, 255)

            rHist[r]++
            gHist[g]++
            bHist[b]++
            lumaHist[y]++
            i += step
        }

        return RgbHistogram(rHist, gHist, bHist, lumaHist)
    }

    /**
     * Computes 256-bin R, G, B, and Rec.709 luminance histograms from tightly packed RGBA8888 bytes.
     */
    public fun computeFromRgbaBytes(rgbaBytes: ByteArray): RgbHistogram {
        val rHist = IntArray(256)
        val gHist = IntArray(256)
        val bHist = IntArray(256)
        val lumaHist = IntArray(256)

        val totalPixels = rgbaBytes.size / 4
        if (totalPixels == 0) {
            return RgbHistogram(rHist, gHist, bHist, lumaHist)
        }

        val step = (totalPixels / TARGET_SAMPLE_PIXELS).coerceAtLeast(1)
        var px = 0
        while (px < totalPixels) {
            val base = px * 4
            val r = rgbaBytes[base].toInt() and 0xFF
            val g = rgbaBytes[base + 1].toInt() and 0xFF
            val b = rgbaBytes[base + 2].toInt() and 0xFF
            val y = ((54 * r + 183 * g + 19 * b + 128) ushr 8).coerceIn(0, 255)

            rHist[r]++
            gHist[g]++
            bHist[b]++
            lumaHist[y]++
            px += step
        }

        return RgbHistogram(rHist, gHist, bHist, lumaHist)
    }
}
