package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PreviewTier
import io.github.newtonh725.irismobile.core.model.RawPreviewIndex

public const val MIN_PREVIEW_LONG_EDGE: Int = 800
public const val MIN_THUMB_PREVIEW_LONG_EDGE: Int = 320

public data class ExtractedPreview(
    public val jpegBytes: ByteArray,
    public val sourceLabel: String,
    public val width: Int? = null,
    public val height: Int? = null,
    public val previewIndex: RawPreviewIndex? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExtractedPreview) return false
        return jpegBytes.contentEquals(other.jpegBytes) &&
            sourceLabel == other.sourceLabel &&
            width == other.width &&
            height == other.height &&
            previewIndex == other.previewIndex
    }

    override fun hashCode(): Int {
        var result = jpegBytes.contentHashCode()
        result = 31 * result + sourceLabel.hashCode()
        result = 31 * result + (width ?: 0)
        result = 31 * result + (height ?: 0)
        result = 31 * result + (previewIndex?.hashCode() ?: 0)
        return result
    }
}

public sealed interface PreviewResult {
    public data class DirectStandardImage(public val ref: FileRef) : PreviewResult
    public data class EmbeddedJpeg(public val preview: ExtractedPreview) : PreviewResult
    public data class RequiresPlatformFallback(
        public val reason: String,
        public val previewIndex: RawPreviewIndex? = null,
    ) : PreviewResult
}

/**
 * Orchestrates Dual-Tier zero-demosaic preview extraction in Iris Desktop priority order:
 * 1. Direct `JPG/PNG/WebP` for `RAW_PLUS_JPG` / `JPG_ONLY`
 * 2. `RafFastPath` for `.raf`
 * 3. `Cr3PreviewExtractor` for `.cr3`
 * 4. `TiffPreviewExtractor` for all other RAW formats (with single 64 KB header prefetch & offset index)
 * 5. [PreviewResult.RequiresPlatformFallback] if no embedded JPEG meets the tier threshold
 *    (`>= 320px` for [PreviewTier.THUMBNAIL], `>= 800px` for [PreviewTier.FULL]).
 */
public object PreviewExtractor {
    public fun extract(
        asset: PhotoAsset,
        tier: PreviewTier = PreviewTier.FULL,
        cachedIndex: RawPreviewIndex? = null,
        openSource: (FileRef) -> RandomAccessSource?,
    ): PreviewResult {
        if (asset.kind == AssetKind.RAW_PLUS_JPG || asset.kind == AssetKind.JPG_ONLY) {
            val jpgRef = asset.jpgRef
            if (jpgRef != null) {
                return PreviewResult.DirectStandardImage(jpgRef)
            }
        }

        val rawRef = asset.rawRef
            ?: return PreviewResult.RequiresPlatformFallback("No RAW or standard image file available")

        return runCatching {
            val source = openSource(rawRef)
                ?: return PreviewResult.RequiresPlatformFallback("Could not open RAW source: ${rawRef.name}")

            source.use { stream ->
                val ext = rawRef.name.substringAfterLast('.', "").lowercase()
                val extracted = when (ext) {
                    "raf" -> RafFastPath.extract(stream, tier, cachedIndex)
                    "cr3" -> Cr3PreviewExtractor.extract(stream, tier, cachedIndex)
                    else -> TiffPreviewExtractor.extract(stream, tier, cachedIndex)
                }

                val minLongEdge = when (tier) {
                    PreviewTier.THUMBNAIL -> MIN_THUMB_PREVIEW_LONG_EDGE
                    PreviewTier.FULL -> MIN_PREVIEW_LONG_EDGE
                }

                extracted.fold(
                    onSuccess = { preview ->
                        val dims = if (preview.width != null && preview.height != null) {
                            JpegDimensions(preview.width, preview.height)
                        } else {
                            JpegHeaderInspector.inspectDimensions(preview.jpegBytes)
                        }
                        if (dims != null && dims.longEdge < minLongEdge) {
                            PreviewResult.RequiresPlatformFallback(
                                reason = "Embedded preview (${dims.width}x${dims.height}) below ${minLongEdge}px threshold",
                                previewIndex = preview.previewIndex,
                            )
                        } else {
                            PreviewResult.EmbeddedJpeg(preview)
                        }
                    },
                    onFailure = { err ->
                        PreviewResult.RequiresPlatformFallback(
                            reason = err.message ?: "No embedded JPEG preview found",
                            previewIndex = cachedIndex,
                        )
                    },
                )
            }
        }.getOrElse { err ->
            PreviewResult.RequiresPlatformFallback(err.message ?: "Unexpected error extracting preview")
        }
    }
}
