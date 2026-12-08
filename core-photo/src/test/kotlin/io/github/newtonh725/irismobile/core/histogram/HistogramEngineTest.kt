package io.github.newtonh725.irismobile.core.histogram

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistogramEngineTest {
    @Test
    fun usesExactRec709IntegerFormulaAndAntiSpikeNormalization() {
        // Construct 100 pixels clipped at black (0), 100 clipped at white (255),
        // 4 mid-gray/green pixels (R=100, G=150, B=50 -> y = (5400 + 27450 + 950 + 128) >> 8 = 132),
        // and 2 pixels at R=80, G=80, B=80 -> y = 80.
        val pixels = IntArray(206)
        for (i in 0 until 100) pixels[i] = 0xFF000000.toInt()
        for (i in 100 until 200) pixels[i] = 0xFFFFFFFF.toInt()
        val greenPx = (0xFF shl 24) or (100 shl 16) or (150 shl 8) or 50
        for (i in 200 until 204) pixels[i] = greenPx
        val grayPx = (0xFF shl 24) or (80 shl 16) or (80 shl 8) or 80
        pixels[204] = grayPx
        pixels[205] = grayPx

        val hist = HistogramEngine.computeFromArgb(pixels)
        assertEquals(100, hist.luma[0])
        assertEquals(100, hist.luma[255])
        assertEquals(4, hist.luma[132])
        assertEquals(2, hist.luma[80])

        val norm = hist.normalized()
        // Interior peak is 4 (bins 1..254), ignoring the 100-pixel spikes at 0 and 255
        assertEquals(1.0f, norm.luma[132], 0.0001f)
        assertEquals(0.5f, norm.luma[80], 0.0001f)
        assertEquals(1.0f, norm.luma[0], 0.0001f) // clamped to 1f
        assertEquals(1.0f, norm.luma[255], 0.0001f)
    }

    @Test
    fun fallsBackToEdgeBinsWhenInteriorBinsAreEmptyAndAppliesAdaptiveStride() {
        val pureWhite = IntArray(400_000) { 0xFFFFFFFF.toInt() }
        val hist = HistogramEngine.computeFromArgb(pureWhite)
        // step = 400_000 / 150_000 = 2 -> 200_000 sampled pixels
        assertEquals(200_000, hist.luma[255])
        val norm = hist.normalized()
        assertEquals(1.0f, norm.luma[255], 0.0001f)
        assertTrue(norm.luma[128] == 0.0f)
    }
}
