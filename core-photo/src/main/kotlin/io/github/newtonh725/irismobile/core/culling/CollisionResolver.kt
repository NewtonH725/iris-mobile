package io.github.newtonh725.irismobile.core.culling

/**
 * Resolves destination filenames when copying/moving assets into `Selezionate/` (or Trash),
 * matching Iris Desktop's byte-size dedup & anti-overwrite rules.
 */
public object CollisionResolver {
    private const val MAX_SUFFIX = 9_999

    /**
     * Resolves a collision against [existingDestSizes] (filename -> byte size).
     */
    public fun resolve(
        sourceFileName: String,
        sourceSizeBytes: Long,
        sourceDirId: String,
        destDirId: String,
        existingDestSizes: Map<String, Long>,
    ): CollisionResolution {
        val lowerMap = if (existingDestSizes.isEmpty()) {
            emptyMap()
        } else {
            HashMap<String, Long>(existingDestSizes.size).apply {
                for ((k, v) in existingDestSizes) {
                    putIfAbsent(k.lowercase(), v)
                }
            }
        }
        return resolve(
            sourceFileName = sourceFileName,
            sourceSizeBytes = sourceSizeBytes,
            sourceDirId = sourceDirId,
            destDirId = destDirId,
            lookupDestSize = { candidate ->
                existingDestSizes[candidate] ?: lowerMap[candidate.lowercase()]
            },
        )
    }

    /**
     * Resolves a collision using a dynamic [lookupDestSize] callback (returning `null` if absent).
     */
    public fun resolve(
        sourceFileName: String,
        sourceSizeBytes: Long,
        sourceDirId: String,
        destDirId: String,
        lookupDestSize: (candidateName: String) -> Long?,
    ): CollisionResolution {
        if (normalizeDirId(sourceDirId) == normalizeDirId(destDirId)) {
            return CollisionResolution.SameDirectoryBlocked
        }

        val initialSize = lookupDestSize(sourceFileName)
        if (initialSize == null) {
            return CollisionResolution.UseTargetName(sourceFileName)
        }
        if (initialSize == sourceSizeBytes) {
            return CollisionResolution.SkipIdentical
        }

        val dotIdx = sourceFileName.lastIndexOf('.')
        val (stem, dotExt) = if (dotIdx > 0) {
            sourceFileName.substring(0, dotIdx) to sourceFileName.substring(dotIdx)
        } else {
            sourceFileName to ""
        }

        for (n in 1..MAX_SUFFIX) {
            val candidate = "${stem}_$n$dotExt"
            val candidateSize = lookupDestSize(candidate)
            if (candidateSize == null) {
                return CollisionResolution.UseTargetName(candidate)
            }
            if (candidateSize == sourceSizeBytes) {
                return CollisionResolution.SkipIdentical
            }
        }

        return CollisionResolution.Exhausted
    }

    private fun normalizeDirId(dirId: String): String =
        dirId.trim().trimEnd('/', '\\')
}
