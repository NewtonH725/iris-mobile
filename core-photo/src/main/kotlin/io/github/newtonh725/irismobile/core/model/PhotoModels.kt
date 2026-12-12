package io.github.newtonh725.irismobile.core.model

import io.github.newtonh725.irismobile.core.io.FileRef
import kotlin.math.roundToInt

public enum class AssetKind {
    RAW_ONLY,
    JPG_ONLY,
    RAW_PLUS_JPG,
}

public enum class PickFlag(public val xmpValue: Int) {
    NONE(0),
    REJECTED(1),
    PICKED(3),
    ;

    public companion object {
        public fun fromXmpValue(value: Int?): PickFlag = when (value) {
            REJECTED.xmpValue -> REJECTED
            PICKED.xmpValue -> PICKED
            else -> NONE
        }
    }
}

/**
 * Non-destructive culling state synchronized with XMP sidecar (`xmp:Rating`, `digiKam:PickLabel`).
 * [rating] is always clamped to `0..5`.
 */
public class CullingMetadata private constructor(
    public val rating: Int,
    public val pick: PickFlag,
    @Suppress("UNUSED_PARAMETER") clamped: Boolean,
) {
    public constructor(
        rating: Int = 0,
        pick: PickFlag = PickFlag.NONE,
    ) : this(
        rating = rating.coerceIn(0, 5),
        pick = pick,
        clamped = true,
    )

    public operator fun component1(): Int = rating

    public operator fun component2(): PickFlag = pick

    public fun copy(
        rating: Int = this.rating,
        pick: PickFlag = this.pick,
    ): CullingMetadata = CullingMetadata(rating = rating, pick = pick)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CullingMetadata) return false
        return rating == other.rating && pick == other.pick
    }

    override fun hashCode(): Int = 31 * rating + pick.hashCode()

    override fun toString(): String = "CullingMetadata(rating=$rating, pick=$pick)"
}

public data class PhotoAsset(
    public val id: Long,
    public val stem: String,
    public val rawRef: FileRef? = null,
    public val jpgRef: FileRef? = null,
    public val xmpRef: FileRef? = null,
    public val kind: AssetKind,
    public val fileSizeBytes: Long,
    public val modifiedTsSeconds: Long,
    public val culling: CullingMetadata = CullingMetadata(),
    public val relativeParent: String = "",
) {
    public fun primaryRef(): FileRef? = rawRef ?: jpgRef

    public fun allAssociatedRefs(): List<FileRef> = listOfNotNull(rawRef, jpgRef, xmpRef)

    public fun matches(filter: FilterMode): Boolean = when (filter) {
        FilterMode.ALL -> true
        FilterMode.PICKED_ONLY -> culling.pick == PickFlag.PICKED
        FilterMode.HIDE_REJECTED -> culling.pick != PickFlag.REJECTED
        FilterMode.MIN_RATING_1 -> culling.rating >= 1
        FilterMode.MIN_RATING_3 -> culling.rating >= 3
        FilterMode.RATING_5 -> culling.rating == 5
    }
}

public data class ExifInfo(
    public val cameraModel: String? = null,
    public val lensModel: String? = null,
    public val focalLengthMm: Double? = null,
    public val focalLength35mm: Int? = null,
    public val shutterSpeed: String? = null,
    public val aperture: Double? = null,
    public val iso: Int? = null,
    public val colorProfile: String = "sRGB",
    public val orientation: Int = 1,
    public val dateTaken: String? = null,
) {
    /**
     * Formats the compact EXIF pill matching Iris Desktop:
     * e.g. `"33mm  ·  f/1.4  ·  1/500s  ·  ISO 160  ·  sRGB"`.
     */
    public fun formatExifPill(): String {
        val parts = ArrayList<String>(5)
        focalLengthMm?.takeIf { it > 0.0 }?.let { mm ->
            parts += "${formatCompactNumber(mm)}mm"
        }
        aperture?.takeIf { it > 0.0 }?.let { f ->
            parts += "f/${formatCompactNumber(f)}"
        }
        shutterSpeed?.takeIf { it.isNotBlank() }?.let { s ->
            parts += s.trim()
        }
        iso?.takeIf { it > 0 }?.let { i ->
            parts += "ISO $i"
        }
        if (colorProfile.isNotBlank()) {
            parts += colorProfile.trim()
        }
        return parts.joinToString(separator = "  ·  ")
    }

    private companion object {
        private fun formatCompactNumber(value: Double): String {
            val tenths = (value * 10.0).roundToInt()
            return if (tenths % 10 == 0) {
                (tenths / 10).toString()
            } else {
                "${tenths / 10}.${kotlin.math.abs(tenths % 10)}"
            }
        }
    }
}

public enum class SortOrder {
    NATURAL_NAME,
    MODIFIED_TIME,
}

public enum class FilterMode {
    ALL,
    PICKED_ONLY,
    HIDE_REJECTED,
    MIN_RATING_1,
    MIN_RATING_3,
    RATING_5,
}

public enum class PreviewTier {
    THUMBNAIL,
    FULL,
}

public data class RawPreviewIndex(
    public val smallOffset: Long? = null,
    public val smallLen: Int? = null,
    public val fullOffset: Long? = null,
    public val fullLen: Int? = null,
    public val orientation: Int = 1,
    public val sourceLabel: String = "",
) {
    public fun hasSliceFor(tier: PreviewTier): Boolean = when (tier) {
        PreviewTier.THUMBNAIL -> smallOffset != null && (smallLen ?: 0) >= 4
        PreviewTier.FULL -> fullOffset != null && (fullLen ?: 0) >= 4
    }
}
