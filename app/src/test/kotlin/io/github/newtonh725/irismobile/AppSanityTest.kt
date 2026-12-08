package io.github.newtonh725.irismobile

import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PickFlag
import org.junit.Assert.assertEquals
import org.junit.Test

class AppSanityTest {
    @Test
    fun corePhotoModelsAccessibleFromApp() {
        val meta = CullingMetadata(rating = 9, pick = PickFlag.PICKED)
        assertEquals(5, meta.rating)
        assertEquals(3, meta.pick.xmpValue)
        assertEquals("RAW_PLUS_JPG", AssetKind.RAW_PLUS_JPG.name)
    }
}
