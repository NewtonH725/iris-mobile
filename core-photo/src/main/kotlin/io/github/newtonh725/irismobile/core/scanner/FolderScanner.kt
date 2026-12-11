package io.github.newtonh725.irismobile.core.scanner

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.PhotoFileEntry
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.SortOrder
import java.util.concurrent.atomic.AtomicLong

/**
 * Scans directory entries (flat or recursive), groups `RAW + JPG + XMP` sidecars scoped per
 * directory by case-insensitive stem, and sorts results using Iris Desktop's natural name or
 * modified-time order.
 */
public object FolderScanner {
    private val nextAssetId = AtomicLong(1L)
    /**
     * 12 supported RAW extensions (ASCII lowercase).
     */
    public val RAW_EXTENSIONS: Set<String> = setOf(
        "raf", "dng", "arw", "nef", "cr2", "cr3",
        "orf", "rw2", "pef", "srw", "rwl", "3fr",
    )

    /**
     * 4 supported standard image extensions (ASCII lowercase).
     */
    public val STANDARD_EXTENSIONS: Set<String> = setOf(
        "jpg", "jpeg", "png", "webp",
    )

    private val ALL_IMAGE_EXTENSIONS: Set<String> = RAW_EXTENSIONS + STANDARD_EXTENSIONS

    /**
     * Groups [entries] into [PhotoAsset] pairs/singles scoped per [PhotoFileEntry.relativeParent]
     * and returns them sorted by [sortOrder].
     *
     * @param xmpReader optional callback to parse [CullingMetadata] when an XMP sidecar is present.
     */
    public fun scan(
        entries: Iterable<PhotoFileEntry>,
        sortOrder: SortOrder = SortOrder.NATURAL_NAME,
        xmpReader: (FileRef) -> CullingMetadata = { CullingMetadata() },
    ): List<PhotoAsset> {
        val buckets = LinkedHashMap<GroupKey, StemBucket>()

        for (entry in entries) {
            val name = entry.name
            if (name.isEmpty() || name.startsWith('.')) continue
            val dotIdx = name.lastIndexOf('.')
            if (dotIdx <= 0 || dotIdx == name.length - 1) continue

            val relParent = normalizeRelativeParent(entry.relativeParent)
            val relParentLower = asciiLowercase(relParent)
            val rawStem = name.substring(0, dotIdx)
            val extLower = asciiLowercase(name.substring(dotIdx + 1))

            when {
                extLower in RAW_EXTENSIONS -> {
                    val key = GroupKey(relParentLower, asciiLowercase(rawStem))
                    val bucket = buckets.getOrPut(key) {
                        StemBucket(displayStem = rawStem, relativeParent = relParent)
                    }
                    if (bucket.rawRef == null) {
                        bucket.rawRef = entry.toFileRef()
                        bucket.displayStem = rawStem
                    }
                }

                extLower in STANDARD_EXTENSIONS -> {
                    val key = GroupKey(relParentLower, asciiLowercase(rawStem))
                    val bucket = buckets.getOrPut(key) {
                        StemBucket(displayStem = rawStem, relativeParent = relParent)
                    }
                    val candidate = entry.toFileRef()
                    if (shouldReplaceStandardRef(bucket.jpgRef, bucket.jpgExt, extLower)) {
                        bucket.jpgRef = candidate
                        bucket.jpgExt = extLower
                    }
                }

                extLower == "xmp" -> {
                    classifyXmpSidecar(relParent, relParentLower, rawStem, entry.toFileRef(), buckets)
                }
            }
        }

        val assets = ArrayList<PhotoAsset>(buckets.size)
        for (bucket in buckets.values) {
            val rawRef = bucket.rawRef
            val jpgRef = bucket.jpgRef
            if (rawRef == null && jpgRef == null) continue

            val kind = when {
                rawRef != null && jpgRef != null -> AssetKind.RAW_PLUS_JPG
                rawRef != null -> AssetKind.RAW_ONLY
                else -> AssetKind.JPG_ONLY
            }

            val xmpRef = bucket.primaryXmpRef ?: bucket.secondaryXmpRef
            val totalSize = (rawRef?.sizeBytes ?: 0L) + (jpgRef?.sizeBytes ?: 0L)
            val maxModified = maxOf(rawRef?.modifiedTsSeconds ?: 0L, jpgRef?.modifiedTsSeconds ?: 0L)
            val culling = if (xmpRef != null) {
                runCatching { xmpReader(xmpRef) }.getOrDefault(CullingMetadata())
            } else {
                CullingMetadata()
            }

            assets += PhotoAsset(
                id = nextAssetId.getAndIncrement(),
                stem = bucket.displayStem,
                rawRef = rawRef,
                jpgRef = jpgRef,
                xmpRef = xmpRef,
                kind = kind,
                fileSizeBytes = totalSize,
                modifiedTsSeconds = maxModified,
                culling = culling,
                relativeParent = bucket.relativeParent,
            )
        }

        assets.sortWith { a, b -> compareAssets(a, b, sortOrder) }
        return assets
    }

    public fun compareAssets(a: PhotoAsset, b: PhotoAsset, sortOrder: SortOrder): Int = when (sortOrder) {
        SortOrder.NATURAL_NAME -> {
            val relCmp = naturalCompare(a.relativeParent, b.relativeParent)
            if (relCmp != 0) relCmp else naturalCompare(a.stem, b.stem)
        }
        SortOrder.MODIFIED_TIME -> {
            val tsCmp = a.modifiedTsSeconds.compareTo(b.modifiedTsSeconds)
            if (tsCmp != 0) {
                tsCmp
            } else {
                val relCmp = naturalCompare(a.relativeParent, b.relativeParent)
                if (relCmp != 0) relCmp else naturalCompare(a.stem, b.stem)
            }
        }
    }

    /**
     * Natural case-insensitive comparison matching Iris Desktop:
     * contiguous ASCII digit runs are compared numerically without overflow,
     * with shorter digit-run length winning ties (`"2"` before `"02"`).
     */
    public fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        val lenA = a.length
        val lenB = b.length

        while (i < lenA && j < lenB) {
            val ca = a[i]
            val cb = b[j]
            val da = ca in '0'..'9'
            val db = cb in '0'..'9'

            if (da && db) {
                val startA = i
                while (i < lenA && a[i] in '0'..'9') i++
                val startB = j
                while (j < lenB && b[j] in '0'..'9') j++

                val cmp = compareDigitRuns(a, startA, i, b, startB, j)
                if (cmp != 0) return cmp
            } else if (da != db) {
                return ca.lowercaseChar().compareTo(cb.lowercaseChar())
            } else {
                val la = ca.lowercaseChar()
                val lb = cb.lowercaseChar()
                if (la != lb) return la.compareTo(lb)
                i++
                j++
            }
        }

        val remainingCmp = (lenA - i).compareTo(lenB - j)
        if (remainingCmp != 0) return remainingCmp
        return a.compareTo(b)
    }

    private fun compareDigitRuns(
        a: String,
        startA: Int,
        endA: Int,
        b: String,
        startB: Int,
        endB: Int,
    ): Int {
        var nzA = startA
        while (nzA < endA && a[nzA] == '0') nzA++
        var nzB = startB
        while (nzB < endB && b[nzB] == '0') nzB++

        val sigLenA = endA - nzA
        val sigLenB = endB - nzB
        if (sigLenA != sigLenB) {
            return sigLenA.compareTo(sigLenB)
        }

        for (k in 0 until sigLenA) {
            val ca = a[nzA + k]
            val cb = b[nzB + k]
            if (ca != cb) return ca.compareTo(cb)
        }

        // Same numeric value: shorter raw digit sequence comes first ("2" before "02").
        return (endA - startA).compareTo(endB - startB)
    }

    private fun classifyXmpSidecar(
        relParent: String,
        relParentLower: String,
        stemBeforeXmp: String,
        ref: FileRef,
        buckets: LinkedHashMap<GroupKey, StemBucket>,
    ) {
        val innerDot = stemBeforeXmp.lastIndexOf('.')
        if (innerDot > 0 && innerDot < stemBeforeXmp.length - 1) {
            val innerExt = asciiLowercase(stemBeforeXmp.substring(innerDot + 1))
            if (innerExt in ALL_IMAGE_EXTENSIONS) {
                // Darktable style: <stem>.<ext>.xmp -> secondary priority
                val baseStem = stemBeforeXmp.substring(0, innerDot)
                val key = GroupKey(relParentLower, asciiLowercase(baseStem))
                val bucket = buckets.getOrPut(key) {
                    StemBucket(displayStem = baseStem, relativeParent = relParent)
                }
                if (bucket.secondaryXmpRef == null) {
                    bucket.secondaryXmpRef = ref
                }
                return
            }
        }

        // Lightroom / digiKam style: <stem>.xmp -> primary priority
        val key = GroupKey(relParentLower, asciiLowercase(stemBeforeXmp))
        val bucket = buckets.getOrPut(key) {
            StemBucket(displayStem = stemBeforeXmp, relativeParent = relParent)
        }
        if (bucket.primaryXmpRef == null) {
            bucket.primaryXmpRef = ref
        }
    }

    private fun normalizeRelativeParent(relParent: String): String =
        relParent.replace('\\', '/').trim('/')

    private fun shouldReplaceStandardRef(
        current: FileRef?,
        currentExt: String?,
        candidateExt: String,
    ): Boolean {
        if (current == null) return true
        return standardExtensionPriority(candidateExt) < standardExtensionPriority(currentExt)
    }

    private fun standardExtensionPriority(ext: String?): Int = when (ext) {
        "jpg" -> 0
        "jpeg" -> 1
        "png" -> 2
        "webp" -> 3
        else -> 4
    }

    private fun asciiLowercase(input: String): String {
        var changed = false
        for (idx in input.indices) {
            val c = input[idx]
            if (c in 'A'..'Z') {
                changed = true
                break
            }
        }
        if (!changed) return input
        val chars = CharArray(input.length)
        for (idx in input.indices) {
            val c = input[idx]
            chars[idx] = if (c in 'A'..'Z') (c.code + 32).toChar() else c
        }
        return chars.concatToString()
    }

    private data class GroupKey(
        val relativeParentLower: String,
        val stemLower: String,
    )

    private class StemBucket(
        var displayStem: String,
        val relativeParent: String,
        var rawRef: FileRef? = null,
        var jpgRef: FileRef? = null,
        var jpgExt: String? = null,
        var primaryXmpRef: FileRef? = null,
        var secondaryXmpRef: FileRef? = null,
    )
}
