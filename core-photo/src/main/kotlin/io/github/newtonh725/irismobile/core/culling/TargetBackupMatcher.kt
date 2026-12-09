package io.github.newtonh725.irismobile.core.culling

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.PhotoFileEntry
import io.github.newtonh725.irismobile.core.model.PhotoAsset

/**
 * Pure Kotlin matcher that checks which [PhotoAsset]s from the source folder
 * already have verified backups in the Target folder, matching by filename
 * (including `_1.._9999` collision suffixes) and exact byte size.
 */
public object TargetBackupMatcher {
    private data class StemExtKey(
        val stemLower: String,
        val extLower: String,
    )

    public fun matchAssetsAgainstTarget(
        assets: List<PhotoAsset>,
        targetEntries: Iterable<PhotoFileEntry>,
    ): Map<Long, TargetAssetStatus> {
        val byExactName = HashMap<String, FileRef>()
        val byBaseStemExt = HashMap<StemExtKey, MutableList<FileRef>>()

        for (entry in targetEntries) {
            val name = entry.name
            if (name.isEmpty() || name.startsWith('.')) continue
            val ref = entry.toFileRef()
            val nameLower = name.lowercase()
            byExactName.putIfAbsent(nameLower, ref)

            val dotIdx = nameLower.lastIndexOf('.')
            if (dotIdx > 0 && dotIdx < nameLower.length - 1) {
                val stemLower = nameLower.substring(0, dotIdx)
                val extLower = nameLower.substring(dotIdx + 1)
                val baseStem = stripCollisionSuffix(stemLower)
                byBaseStemExt.getOrPut(StemExtKey(baseStem, extLower)) { ArrayList(2) }.add(ref)
            }
        }

        if (byExactName.isEmpty()) return emptyMap()

        val result = HashMap<Long, TargetAssetStatus>()
        for (asset in assets) {
            val primarySrc = asset.rawRef ?: asset.jpgRef ?: continue
            val matchedPrimary = findMatchingMediaRef(primarySrc, byExactName, byBaseStemExt) ?: continue

            val matchedRefs = ArrayList<FileRef>(3)
            matchedRefs += matchedPrimary

            if (asset.rawRef != null && asset.jpgRef != null) {
                val matchedJpg = findMatchingMediaRef(asset.jpgRef, byExactName, byBaseStemExt)
                if (matchedJpg != null && matchedJpg.uriOrPath != matchedPrimary.uriOrPath) {
                    matchedRefs += matchedJpg
                }
            }

            val primaryStemLower = stemWithoutExtension(matchedPrimary.name).lowercase()
            val xmpCandidateA = byExactName["$primaryStemLower.xmp"]
            val xmpCandidateB = byExactName["${matchedPrimary.name.lowercase()}.xmp"]
            val matchedXmp = xmpCandidateA ?: xmpCandidateB
            if (matchedXmp != null) {
                matchedRefs += matchedXmp
            }

            result[asset.id] = TargetAssetStatus(
                state = TargetSyncState.COPIED,
                targetRefs = matchedRefs,
            )
        }
        return result
    }

    private fun findMatchingMediaRef(
        sourceRef: FileRef,
        byExactName: Map<String, FileRef>,
        byBaseStemExt: Map<StemExtKey, List<FileRef>>,
    ): FileRef? {
        val exact = byExactName[sourceRef.name.lowercase()]
        if (exact != null && sizesMatch(sourceRef.sizeBytes, exact.sizeBytes)) {
            return exact
        }

        val nameLower = sourceRef.name.lowercase()
        val dotIdx = nameLower.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx >= nameLower.length - 1) return null

        val stemLower = nameLower.substring(0, dotIdx)
        val extLower = nameLower.substring(dotIdx + 1)
        val candidates = byBaseStemExt[StemExtKey(stemLower, extLower)] ?: return null
        return candidates.firstOrNull { sizesMatch(sourceRef.sizeBytes, it.sizeBytes) }
    }

    private fun sizesMatch(sourceBytes: Long, targetBytes: Long): Boolean {
        if (sourceBytes == 0L && targetBytes == 0L) return true
        return sourceBytes > 0L && targetBytes == sourceBytes
    }

    private fun stripCollisionSuffix(stemLower: String): String {
        val underscoreIdx = stemLower.lastIndexOf('_')
        if (underscoreIdx <= 0 || underscoreIdx >= stemLower.length - 1) return stemLower
        val suffix = stemLower.substring(underscoreIdx + 1)
        if (suffix.length > 4) return stemLower
        for (ch in suffix) {
            if (ch !in '0'..'9') return stemLower
        }
        val num = suffix.toIntOrNull() ?: return stemLower
        return if (num in 1..9999) stemLower.substring(0, underscoreIdx) else stemLower
    }

    private fun stemWithoutExtension(fileName: String): String {
        val dotIdx = fileName.lastIndexOf('.')
        return if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
    }
}
