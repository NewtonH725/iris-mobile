package io.github.newtonh725.irismobile.core.scanner

import io.github.newtonh725.irismobile.core.io.SimplePhotoFileEntry
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.model.SortOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FolderScannerTest {
    @Test
    fun groupsRawJpgAndBothXmpConventionsWithProperPriority() {
        val entries = listOf(
            SimplePhotoFileEntry("DSCF0001.RAF", "/dir/DSCF0001.RAF", sizeBytes = 40_000_000, modifiedTsSeconds = 100),
            SimplePhotoFileEntry("DSCF0001.png", "/dir/DSCF0001.png", sizeBytes = 2_000_000, modifiedTsSeconds = 105),
            SimplePhotoFileEntry("DSCF0001.JPG", "/dir/DSCF0001.JPG", sizeBytes = 8_000_000, modifiedTsSeconds = 110),
            SimplePhotoFileEntry("DSCF0001.RAF.xmp", "/dir/DSCF0001.RAF.xmp", sizeBytes = 500, modifiedTsSeconds = 115),
            SimplePhotoFileEntry("DSCF0001.xmp", "/dir/DSCF0001.xmp", sizeBytes = 600, modifiedTsSeconds = 120),
            // Darktable-only XMP case
            SimplePhotoFileEntry("DSCF0002.raf", "/dir/DSCF0002.raf", sizeBytes = 35_000_000, modifiedTsSeconds = 200),
            SimplePhotoFileEntry("DSCF0002.RAF.xmp", "/dir/DSCF0002.RAF.xmp", sizeBytes = 400, modifiedTsSeconds = 205),
            // Standard JPG only
            SimplePhotoFileEntry("DSCF0003.webp", "/dir/DSCF0003.webp", sizeBytes = 1_500_000, modifiedTsSeconds = 50),
            // Orphan XMP should not create an asset
            SimplePhotoFileEntry("ORPHAN.xmp", "/dir/ORPHAN.xmp", sizeBytes = 300, modifiedTsSeconds = 300),
            // Ignored non-photo file
            SimplePhotoFileEntry("notes.txt", "/dir/notes.txt", sizeBytes = 10, modifiedTsSeconds = 400),
        )

        val assets = FolderScanner.scan(
            entries = entries,
            sortOrder = SortOrder.NATURAL_NAME,
            xmpReader = { ref ->
                if (ref.name == "DSCF0001.xmp") {
                    CullingMetadata(rating = 5, pick = PickFlag.PICKED)
                } else {
                    CullingMetadata(rating = 2, pick = PickFlag.REJECTED)
                }
            },
        )

        assertEquals(3, assets.size)

        val first = assets[0]
        assertEquals("DSCF0001", first.stem)
        assertEquals(AssetKind.RAW_PLUS_JPG, first.kind)
        assertEquals("DSCF0001.JPG", first.jpgRef?.name) // JPG beats PNG
        assertEquals("DSCF0001.xmp", first.xmpRef?.name) // <stem>.xmp beats <stem>.<ext>.xmp
        assertEquals(48_000_000L, first.fileSizeBytes)
        assertEquals(110L, first.modifiedTsSeconds)
        assertEquals(5, first.culling.rating)
        assertEquals(PickFlag.PICKED, first.culling.pick)
        assertEquals(3, first.allAssociatedRefs().size)

        val second = assets[1]
        assertEquals("DSCF0002", second.stem)
        assertEquals(AssetKind.RAW_ONLY, second.kind)
        assertNotNull(second.xmpRef)
        assertEquals("DSCF0002.RAF.xmp", second.xmpRef?.name)
        assertEquals(PickFlag.REJECTED, second.culling.pick)

        val third = assets[2]
        assertEquals("DSCF0003", third.stem)
        assertEquals(AssetKind.JPG_ONLY, third.kind)
    }

    @Test
    fun supportsAll12RawExtensions() {
        val rawExts = listOf("raf", "dng", "arw", "nef", "cr2", "cr3", "orf", "rw2", "pef", "srw", "rwl", "3fr")
        val entries = rawExts.mapIndexed { idx, ext ->
            SimplePhotoFileEntry("P_$idx.${ext.uppercase()}", "/p/P_$idx.$ext", sizeBytes = 100L)
        }
        val assets = FolderScanner.scan(entries)
        assertEquals(12, assets.size)
        assertTrue(assets.all { it.kind == AssetKind.RAW_ONLY })
    }

    @Test
    fun naturalSortHandlesNumericBlocksLeadingZerosAndHugeIntegers() {
        val entries = listOf(
            SimplePhotoFileEntry("IMG_10.jpg", "/10"),
            SimplePhotoFileEntry("IMG_2.jpg", "/2"),
            SimplePhotoFileEntry("img_02.jpg", "/02"),
            SimplePhotoFileEntry("IMG_999999999999999999999999999999.jpg", "/huge"),
            SimplePhotoFileEntry("IMG_100000000000000000000000000000.jpg", "/huge2"),
        )
        val sorted = FolderScanner.scan(entries, SortOrder.NATURAL_NAME)
        assertEquals(
            listOf(
                "IMG_2",
                "img_02",
                "IMG_10",
                "IMG_100000000000000000000000000000",
                "IMG_999999999999999999999999999999",
            ),
            sorted.map { it.stem },
        )
    }

    @Test
    fun modifiedTimeSortAndFilterModesWork() {
        val entries = listOf(
            SimplePhotoFileEntry("B.jpg", "/B.jpg", modifiedTsSeconds = 200),
            SimplePhotoFileEntry("A.jpg", "/A.jpg", modifiedTsSeconds = 100),
            SimplePhotoFileEntry("C.jpg", "/C.jpg", modifiedTsSeconds = 200),
        )
        val sorted = FolderScanner.scan(entries, SortOrder.MODIFIED_TIME)
        assertEquals(listOf("A", "B", "C"), sorted.map { it.stem })

        val rated = sorted[0].copy(culling = CullingMetadata(rating = 5, pick = PickFlag.PICKED))
        val rejected = sorted[1].copy(culling = CullingMetadata(rating = 1, pick = PickFlag.REJECTED))
        val mid = sorted[2].copy(culling = CullingMetadata(rating = 3, pick = PickFlag.NONE))
        val list = listOf(rated, rejected, mid)

        assertEquals(3, list.count { it.matches(FilterMode.ALL) })
        assertEquals(listOf("A"), list.filter { it.matches(FilterMode.PICKED_ONLY) }.map { it.stem })
        assertEquals(listOf("A", "C"), list.filter { it.matches(FilterMode.HIDE_REJECTED) }.map { it.stem })
        assertEquals(3, list.count { it.matches(FilterMode.MIN_RATING_1) })
        assertEquals(listOf("A", "C"), list.filter { it.matches(FilterMode.MIN_RATING_3) }.map { it.stem })
        assertEquals(listOf("A"), list.filter { it.matches(FilterMode.RATING_5) }.map { it.stem })
    }

    @Test
    fun ignoresHiddenAndAppleDoubleFilesOnSdCards() {
        val entries = listOf(
            SimplePhotoFileEntry("._DSCF0001.JPG", "/sd/._DSCF0001.JPG", sizeBytes = 4096),
            SimplePhotoFileEntry("._DSCF0001.RAF", "/sd/._DSCF0001.RAF", sizeBytes = 4096),
            SimplePhotoFileEntry(".trashed-170000-IMG_01.jpg", "/sd/.trashed-170000-IMG_01.jpg", sizeBytes = 100_000),
            SimplePhotoFileEntry(".DS_Store", "/sd/.DS_Store", sizeBytes = 6148),
            SimplePhotoFileEntry("DSCF0001.JPG", "/sd/DSCF0001.JPG", sizeBytes = 8_000_000),
            SimplePhotoFileEntry("DSCF0001.RAF", "/sd/DSCF0001.RAF", sizeBytes = 40_000_000),
        )
        val assets = FolderScanner.scan(entries, SortOrder.NATURAL_NAME)
        assertEquals(1, assets.size)
        assertEquals("DSCF0001", assets[0].stem)
        assertEquals(AssetKind.RAW_PLUS_JPG, assets[0].kind)
    }

    @Test
    fun isolatesSubdirectoriesWithUniqueIdsAndSortsByRelativeParent() {
        val entries = listOf(
            SimplePhotoFileEntry("IMG_0001.RAF", "/root/sub2/IMG_0001.RAF", sizeBytes = 40_000_000, relativeParent = "sub2"),
            SimplePhotoFileEntry("IMG_0001.RAF", "/root/sub10/IMG_0001.RAF", sizeBytes = 42_000_000, relativeParent = "sub10"),
            SimplePhotoFileEntry("IMG_0001.JPG", "/root/IMG_0001.JPG", sizeBytes = 8_000_000, relativeParent = ""),
            SimplePhotoFileEntry("IMG_0001.xmp", "/root/sub2/IMG_0001.xmp", sizeBytes = 200, relativeParent = "sub2"),
        )

        val assets = FolderScanner.scan(
            entries = entries,
            sortOrder = SortOrder.NATURAL_NAME,
            xmpReader = { CullingMetadata(rating = 4, pick = PickFlag.PICKED) },
        )

        assertEquals(3, assets.size)
        assertEquals(listOf("", "sub2", "sub10"), assets.map { it.relativeParent })
        assertEquals(3, assets.map { it.id }.toSet().size)
        assertEquals(AssetKind.JPG_ONLY, assets[0].kind)
        assertEquals(0, assets[0].culling.rating)
        assertEquals(AssetKind.RAW_ONLY, assets[1].kind)
        assertEquals(4, assets[1].culling.rating)
        assertEquals(PickFlag.PICKED, assets[1].culling.pick)
        assertEquals(AssetKind.RAW_ONLY, assets[2].kind)
        assertEquals(0, assets[2].culling.rating)
    }
}
