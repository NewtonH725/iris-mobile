package io.github.newtonh725.irismobile.core.culling

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.SimplePhotoFileEntry
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PhotoAsset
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

        // Case-insensitive match prevents silent overwrite on FAT32/exFAT SD cards
        val caseDiffSkip = CollisionResolver.resolve(
            "DSCF0001.JPG",
            500L,
            "/src",
            "/dest",
            mapOf("dscf0001.jpg" to 500L),
        )
        assertEquals(CollisionResolution.SkipIdentical, caseDiffSkip)

        val caseDiffRename = CollisionResolver.resolve(
            "DSCF0001.JPG",
            500L,
            "/src",
            "/dest",
            mapOf("dscf0001.jpg" to 999L),
        )
        assertEquals(CollisionResolution.UseTargetName("DSCF0001_1.JPG"), caseDiffRename)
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

        // All UndoAction variants + clear()
        val ref = FileRef("A.RAF", "/A.RAF")
        undo.push(UndoAction.Trashed(1L, "A", listOf(ref to FileRef("A.RAF", "/Trash/A.RAF"))))
        undo.push(UndoAction.CopiedToSelected(2L, "B", listOf(ref)))
        undo.push(UndoAction.MovedToSelected(3L, "C", listOf(ref to FileRef("C.RAF", "/Sel/C.RAF"))))
        undo.push(
            UndoAction.DirectPickAndCopy(
                assetId = 4L,
                stem = "D",
                previousMeta = CullingMetadata(0, PickFlag.NONE),
                updatedMeta = CullingMetadata(0, PickFlag.PICKED),
                copiedRefs = listOf(ref),
            ),
        )
        undo.push(UndoAction.RemovedFromTarget(5L, "E", listOf(ref)))
        assertEquals(5, undo.size)
        undo.clear()
        assertEquals(0, undo.size)
        assertFalse(undo.canUndo)
    }

    @Test
    fun targetBackupMatcherMatchesBySizeAndCollisionSuffixAndIgnoresHiddenOrMismatch() {
        val a1 = PhotoAsset(
            id = 1L,
            stem = "DSCF0001",
            rawRef = FileRef("DSCF0001.RAF", "/src/DSCF0001.RAF", sizeBytes = 50_000L),
            jpgRef = FileRef("DSCF0001.JPG", "/src/DSCF0001.JPG", sizeBytes = 12_000L),
            kind = AssetKind.RAW_PLUS_JPG,
            fileSizeBytes = 62_000L,
            modifiedTsSeconds = 100L,
        )
        val a2 = PhotoAsset(
            id = 2L,
            stem = "DSCF0002",
            rawRef = FileRef("DSCF0002.RAF", "/src/DSCF0002.RAF", sizeBytes = 40_000L),
            kind = AssetKind.RAW_ONLY,
            fileSizeBytes = 40_000L,
            modifiedTsSeconds = 101L,
        )
        val a3 = PhotoAsset(
            id = 3L,
            stem = "DSCF0003",
            jpgRef = FileRef("DSCF0003.JPG", "/src/DSCF0003.JPG", sizeBytes = 9_000L),
            kind = AssetKind.JPG_ONLY,
            fileSizeBytes = 9_000L,
            modifiedTsSeconds = 102L,
        )
        val a4 = PhotoAsset(
            id = 4L,
            stem = "DSCF0004",
            rawRef = FileRef("DSCF0004.RAF", "/src/DSCF0004.RAF", sizeBytes = 33_000L),
            kind = AssetKind.RAW_ONLY,
            fileSizeBytes = 33_000L,
            modifiedTsSeconds = 103L,
        )

        val targetEntries = listOf(
            // a1: only RAW + XMP copied (copyIncludeJpg = false)
            SimplePhotoFileEntry("DSCF0001.RAF", "/target/DSCF0001.RAF", sizeBytes = 50_000L),
            SimplePhotoFileEntry("DSCF0001.xmp", "/target/DSCF0001.xmp", sizeBytes = 512L),
            // a2: different size collision on DSCF0002.RAF, real match on DSCF0002_1.RAF + _1.xmp
            SimplePhotoFileEntry("DSCF0002.RAF", "/target/DSCF0002.RAF", sizeBytes = 99_999L),
            SimplePhotoFileEntry("DSCF0002_1.RAF", "/target/DSCF0002_1.RAF", sizeBytes = 40_000L),
            SimplePhotoFileEntry("DSCF0002_1.xmp", "/target/DSCF0002_1.xmp", sizeBytes = 400L),
            // a3: different byte size -> must NOT match
            SimplePhotoFileEntry("DSCF0003.JPG", "/target/DSCF0003.JPG", sizeBytes = 1_111L),
            // a4: temp file only -> must be ignored
            SimplePhotoFileEntry(".DSCF0004.RAF.iris_tmp", "/target/.DSCF0004.RAF.iris_tmp", sizeBytes = 33_000L),
        )

        val matched = TargetBackupMatcher.matchAssetsAgainstTarget(listOf(a1, a2, a3, a4), targetEntries)

        assertEquals(2, matched.size)
        val s1 = matched[1L]!!
        assertEquals(TargetSyncState.COPIED, s1.state)
        assertEquals(listOf("DSCF0001.RAF", "DSCF0001.xmp"), s1.targetRefs.map { it.name })

        val s2 = matched[2L]!!
        assertEquals(TargetSyncState.COPIED, s2.state)
        assertEquals(listOf("DSCF0002_1.RAF", "DSCF0002_1.xmp"), s2.targetRefs.map { it.name })

        assertNull(matched[3L])
        assertNull(matched[4L])
    }
}
