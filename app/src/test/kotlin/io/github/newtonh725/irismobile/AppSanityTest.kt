package io.github.newtonh725.irismobile

import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSanityTest {
    @Test
    fun corePhotoModelsAccessibleFromApp() {
        val meta = CullingMetadata(rating = 9, pick = PickFlag.PICKED)
        assertEquals(5, meta.rating)
        assertEquals(3, meta.pick.xmpValue)
        assertEquals("RAW_PLUS_JPG", AssetKind.RAW_PLUS_JPG.name)
    }

    @Test
    fun calculateInSampleSizeCapsHighMegapixelAndPanoramicJpgsBelowCanvasLimit() {
        val highMpCases = listOf(
            6000 to 4000,   // 24 MP
            7728 to 5152,   // 40 MP
            9504 to 6336,   // 61 MP
            16320 to 12240, // 200 MP
        )
        for ((w, h) in highMpCases) {
            val sample = AndroidImageDecoder.calculateInSampleSize(
                srcW = w,
                srcH = h,
                maxEdge = AndroidImageDecoder.MAX_FULL_DECODE_EDGE,
            )
            val decodedW = (w / sample).coerceAtLeast(1)
            val decodedH = (h / sample).coerceAtLeast(1)
            val bytes = decodedW.toLong() * decodedH.toLong() * 4L
            assertTrue("Expected <= 80 MB for ${w}x$h (sample=$sample, bytes=$bytes)", bytes <= AndroidImageDecoder.MAX_CANVAS_BITMAP_BYTES)
            assertTrue("Expected long edge < 8192 for ${w}x$h", max(decodedW, decodedH) < AndroidImageDecoder.MAX_FULL_DECODE_EDGE * 2)
        }

        // Extreme panorama: 16384 x 2000 must still be subsampled
        val panoFullSample = AndroidImageDecoder.calculateInSampleSize(16384, 2000, AndroidImageDecoder.MAX_FULL_DECODE_EDGE)
        assertTrue("Expected sampleSize >= 4 for 16384x2000 full decode, got $panoFullSample", panoFullSample >= 4)

        val panoThumbSample = AndroidImageDecoder.calculateInSampleSize(16384, 2000, 360)
        assertTrue("Expected sampleSize >= 32 for 16384x2000 thumb decode, got $panoThumbSample", panoThumbSample >= 32)

        // Small image stays unscaled (sampleSize == 1)
        assertEquals(1, AndroidImageDecoder.calculateInSampleSize(1600, 1080, AndroidImageDecoder.MAX_FULL_DECODE_EDGE))
    }
}
