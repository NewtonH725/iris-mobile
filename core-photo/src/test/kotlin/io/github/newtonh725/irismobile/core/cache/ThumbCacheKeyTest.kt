package io.github.newtonh725.irismobile.core.cache

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThumbCacheKeyTest {
    @Test
    fun thumbCacheKeyIsDeterministicAndNormalizesPaths() {
        val k1 = ThumbCacheKey.build("/storage/emulated/0/DCIM/L1000001.DNG", 85_123_456L, 1_733_000_000L)
        val k2 = ThumbCacheKey.build("  /storage//emulated/0\\DCIM/L1000001.DNG ", 85_123_456L, 1_733_000_000L)
        assertEquals(64, k1.length)
        assertTrue(k1.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(k1, k2)

        // Changing size, timestamp, or path invalidates the key
        assertNotEquals(k1, ThumbCacheKey.build("/storage/emulated/0/DCIM/L1000001.DNG", 85_123_457L, 1_733_000_000L))
        assertNotEquals(k1, ThumbCacheKey.build("/storage/emulated/0/DCIM/L1000001.DNG", 85_123_456L, 1_733_000_001L))
        assertNotEquals(k1, ThumbCacheKey.build("/storage/emulated/0/DCIM/L1000002.DNG", 85_123_456L, 1_733_000_000L))
    }

    @Test
    fun forAssetHandlesSafAndEmptyRefs() {
        val asset = PhotoAsset(
            id = 1L,
            stem = "IMG_0001",
            rawRef = FileRef("IMG_0001.DNG", "content://com.android.externalstorage.documents/tree/primary/document/1", 80_000_000L, 500L),
            kind = AssetKind.RAW_ONLY,
            fileSizeBytes = 80_000_000L,
            modifiedTsSeconds = 500L,
        )
        val key = ThumbCacheKey.forAsset(asset)
        assertEquals(64, key?.length)

        val emptyAsset = asset.copy(rawRef = null, jpgRef = null)
        assertNull(ThumbCacheKey.forAsset(emptyAsset))
    }
}
