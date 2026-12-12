package io.github.newtonh725.irismobile.core.cache

import io.github.newtonh725.irismobile.core.model.PhotoAsset
import java.security.MessageDigest

/**
 * Deterministic SHA-256 disk-cache key generator for thumbnails, keyed by normalized path/URI,
 * byte size, and modified timestamp so stale previews invalidate automatically when files change.
 */
public object ThumbCacheKey {
    public fun build(
        uriOrPath: String,
        fileSizeBytes: Long,
        modifiedTsSeconds: Long,
    ): String {
        val normalized = normalizePathOrUri(uriOrPath)
        val raw = "$normalized|$fileSizeBytes|$modifiedTsSeconds"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return hex.concatToString()
    }

    public fun forAsset(asset: PhotoAsset): String? {
        val primary = asset.primaryRef() ?: return null
        return build(
            uriOrPath = primary.uriOrPath,
            fileSizeBytes = asset.fileSizeBytes,
            modifiedTsSeconds = asset.modifiedTsSeconds,
        )
    }

    private fun normalizePathOrUri(input: String): String {
        val trimmed = input.trim()
        if (trimmed.contains("://")) {
            return trimmed
        }
        val slashFixed = trimmed.replace('\\', '/')
        val sb = StringBuilder(slashFixed.length)
        var prevSlash = false
        for (ch in slashFixed) {
            if (ch == '/') {
                if (!prevSlash) sb.append(ch)
                prevSlash = true
            } else {
                sb.append(ch)
                prevSlash = false
            }
        }
        return sb.toString()
    }
}
