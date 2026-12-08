package io.github.newtonh725.irismobile.core.raw

import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.io.RandomAccessSource
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.PhotoAsset

public const val MIN_PREVIEW_LONG_EDGE: Int = 800

public data class ExtractedPreview(
    public val jpegBytes: ByteArray,
    public val sourceLabel: String,
    public val width: Int? = null,
    public val height: Int? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExtractedPreview) return false
        return jpegBytes.contentEquals(other.jpegBytes) &&
            sourceLabel == other.sourceLabel &&
            width == other.width &&
            height == other.height
    }

    override fun hashCode(): Int {
        var result = jpegBytes.contentHashCode()
        result = 31 * result + sourceLabel.hashCode()
        result = 31 * result + (width ?: 0)
        result = 31 * result + (height ?: 0)
        return result
    }
}

public sealed interface PreviewResult {
    public data class DirectStandardImage(public val ref: FileRef) : PreviewResult
    public data class EmbeddedJpeg(public val preview: ExtractedPreview) : PreviewResult
    public data class RequiresPlatformFallback(public val reason: String) : PreviewResult
}

/**
 * Orchestrates zero-demosaic preview extraction in Iris Desktop priority order:
 * 1. Direct `JPG/PNG/WebP` for `RAW_PLUS_JPG` / `JPG_ONLY`
 * 2. `RafFastPath` for `.raf`
 * 3. `Cr3PreviewExtractor` for `.cr3`
 * 4. `TiffPreviewExtractor` for all other RAW formats
 * 5. [PreviewResult.RequiresPlatformFallback] if no embedded JPEG >= 800px is available.
 */
public object PreviewExtractor {
    public fun extract(
        asset: PhotoAsset,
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
                    "raf" -> RafFastPath.extract(stream)
                    "cr3" -> Cr3PreviewExtractor.extract(stream)
                    else -> TiffPreviewExtractor.extract(stream)
                }

                extracted.fold(
                    onSuccess = { preview ->
                        val dims = if (preview.width != null && preview.height != null) {
                            JpegDimensions(preview.width, preview.height)
                        } else {
                            JpegHeaderInspector.inspectDimensions(preview.jpegBytes)
                        }
                        if (dims != null && dims.longEdge < MIN_PREVIEW_LONG_EDGE) {
                            PreviewResult.RequiresPlatformFallback(
                                "Embedded preview (${dims.width}x${dims.height}) below ${MIN_PREVIEW_LONG_EDGE}px threshold",
                            )
                        } else {
                            PreviewResult.EmbeddedJpeg(preview)
                        }
                    },
                    onFailure = { err ->
                        PreviewResult.RequiresPlatformFallback(err.message ?: "No embedded JPEG preview found")
                    },
                )
            }
        }.getOrElse { err ->
            PreviewResult.RequiresPlatformFallback(err.message ?: "Unexpected error extracting preview")
        }
    }
}
