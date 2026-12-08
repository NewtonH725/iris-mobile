package io.github.newtonh725.irismobile.core.culling

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PickFlag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CullingEngineTest {
    @Test
    fun collisionResolverMatchesIrisDesktopDedupAndAntiOverwriteRules() {
        assertEquals(
            CollisionResolution.SameDirectoryBlocked,
            CollisionResolver.resolve("A.RAF", 100L, "/photos/roll1/", "/photos/roll1", emptyMap()),
        )

        assertEquals(
            CollisionResolution.UseTargetName("A.RAF"),
            CollisionResolver.resolve("A.RAF", 100L, "/src", "/dest", emptyMap()),
        )

        assertEquals(
            CollisionResolution.SkipIdentical,
            CollisionResolver.resolve("A.RAF", 100L, "/src", "/dest", mapOf("A.RAF" to 100L)),
        )

        val diffSize = CollisionResolver.resolve(
            "A.RAF",
            100L,
            "/src",
            "/dest",
            mapOf("A.RAF" to 999L, "A_1.RAF" to 888L),
        )
        assertIs<CollisionResolution.UseTargetName>(diffSize)
        assertEquals("A_2.RAF", diffSize.targetName)

        // If candidate _1 already has identical byte size, skip
        val candidateMatch = CollisionResolver.resolve(
            "A.RAF",
            100L,
            "/src",
            "/dest",
            mapOf("A.RAF" to 999L, "A_1.RAF" to 100L),
        )
        assertEquals(CollisionResolution.SkipIdentical, candidateMatch)
    }

    @Test
    fun undoManagerCapsAt30LevelsAndPreservesLifoOrder() {
        val undo = UndoManager(maxSize = 30)
        assertFalse(undo.canUndo)

        for (i in 1..35) {
            undo.push(
                UndoAction.MetadataChange(
                    assetId = i.toLong(),
                    stem = "IMG_$i",
                    previous = CullingMetadata(0, PickFlag.NONE),
                    updated = CullingMetadata(rating = i % 6, pick = PickFlag.PICKED),
                ),
            )
        }

        assertEquals(30, undo.size)
        assertTrue(undo.canUndo)

        val top = undo.pop()
        assertIs<UndoAction.MetadataChange>(top)
        assertEquals(35L, top.assetId)

        var poppedCount = 1
        var oldestRemaining: UndoAction? = null
        while (undo.canUndo) {
            oldestRemaining = undo.pop()
            poppedCount++
        }
        assertEquals(30, poppedCount)
        assertEquals(6L, oldestRemaining?.assetId) // 1..5 were evicted
        assertNull(undo.pop())

        // All 4 UndoAction variants + clear()
        val ref = FileRef("A.RAF", "/A.RAF")
        undo.push(UndoAction.Trashed(1L, "A", listOf(ref to FileRef("A.RAF", "/Trash/A.RAF"))))
        undo.push(UndoAction.CopiedToSelected(2L, "B", listOf(ref)))
        undo.push(UndoAction.MovedToSelected(3L, "C", listOf(ref to FileRef("C.RAF", "/Sel/C.RAF"))))
        assertEquals(3, undo.size)
        undo.clear()
        assertEquals(0, undo.size)
        assertFalse(undo.canUndo)
    }
}
