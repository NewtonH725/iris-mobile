package io.github.newtonh725.irismobile.decoder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import androidx.core.net.toUri
import android.system.Os
import android.system.OsConstants
import androidx.exifinterface.media.ExifInterface
import io.github.newtonh725.irismobile.core.exif.ExifSanitizer
import io.github.newtonh725.irismobile.core.histogram.HistogramEngine
import io.github.newtonh725.irismobile.core.histogram.RgbHistogram
import io.github.newtonh725.irismobile.core.io.FileRef
import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.ExifInfo
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.PreviewTier
import io.github.newtonh725.irismobile.core.model.RawPreviewIndex
import io.github.newtonh725.irismobile.core.raw.JpegHeaderInspector
import io.github.newtonh725.irismobile.core.raw.PreviewExtractor
import io.github.newtonh725.irismobile.core.raw.PreviewResult
import io.github.newtonh725.irismobile.storage.AndroidPhotoStorage
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class DecodedPhoto(
    val assetId: Long,
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val exif: ExifInfo,
    val histogram: RgbHistogram,
    val sourceLabel: String,
    val isExtendedMetadataReady: Boolean = true,
    val isProgressivePlaceholder: Boolean = false,
)

/**
 * Hardware-accelerated Android bitmap decoder backed by `:core-photo`'s Dual-Tier zero-demosaic
 * [PreviewExtractor] (`RawPreviewIndex` offset cache), `FileDescriptor` subsampled decoding for
 * microSD/SAF JPEGs, `RGB_565` single-pass thumbnail decoding, `ARGB_8888` capped (`4096 px` / `80 MB`)
 * full-resolution decoding, `ImageDecoder` Android 12+ fallback (`ALLOCATOR_SOFTWARE` +
 * `MEMORY_POLICY_LOW_RAM`), EXIF orientation normalization, ICC color profile detection,
 * and `< 2 ms` Rec.709 histogram sampling.
 */
class AndroidImageDecoder(
    private val context: Context,
    private val storage: AndroidPhotoStorage,
) {
    fun decodeFull(
        asset: PhotoAsset,
        includeHistogramAndRawExif: Boolean = false,
        cachedIndex: RawPreviewIndex? = null,
        onIndexResolved: ((RawPreviewIndex) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): DecodedPhoto? {
        return try {
            if (isCancelled()) return null
            var previewResult = PreviewExtractor.extract(
                asset = asset,
                tier = PreviewTier.FULL,
                cachedIndex = cachedIndex,
            ) { ref ->
                storage.openRandomAccess(ref)
            }
            notifyPreviewIndex(previewResult, onIndexResolved)
            if (isCancelled()) return null

            var rawResult = decodeFullFromPreview(asset, previewResult)
            if (rawResult == null && previewResult is PreviewResult.DirectStandardImage && asset.rawRef != null) {
                if (isCancelled()) return null
                val rawOnlyAsset = asset.copy(kind = AssetKind.RAW_ONLY, jpgRef = null)
                previewResult = PreviewExtractor.extract(
                    asset = rawOnlyAsset,
                    tier = PreviewTier.FULL,
                    cachedIndex = cachedIndex,
                ) { ref ->
                    storage.openRandomAccess(ref)
                }
                notifyPreviewIndex(previewResult, onIndexResolved)
                if (isCancelled()) return null
                rawResult = decodeFullFromPreview(rawOnlyAsset, previewResult)
            }

            if (isCancelled()) return null
            val intermediate = rawResult ?: return null
            val exif = extractCombinedExif(
                asset = asset,
                embeddedOrHeaderBytes = intermediate.exifOrIccBytes,
                directRef = intermediate.directRef,
                allowSlowRawFallback = includeHistogramAndRawExif,
            )
            if (isCancelled()) {
                intermediate.bitmap.recycle()
                return null
            }
            val orientedBmp = if (intermediate.alreadyOriented) {
                intermediate.bitmap
            } else {
                applyExifOrientation(intermediate.bitmap, exif.orientation)
            }
            val finalBmp = normalizeAndClampBitmap(
                bitmap = orientedBmp,
                maxEdge = MAX_FULL_DECODE_EDGE,
                targetConfig = Bitmap.Config.ARGB_8888,
            ) ?: return null
            if (isCancelled()) {
                finalBmp.recycle()
                return null
            }
            val histogram = if (includeHistogramAndRawExif) {
                runCatching {
                    computeSampledHistogram(finalBmp)
                }.getOrElse {
                    HistogramEngine.computeFromArgb(IntArray(0))
                }
            } else {
                HistogramEngine.computeFromArgb(IntArray(0))
            }

            DecodedPhoto(
                assetId = asset.id,
                bitmap = finalBmp,
                width = finalBmp.width,
                height = finalBmp.height,
                exif = exif,
                histogram = histogram,
                sourceLabel = intermediate.sourceLabel,
                isExtendedMetadataReady = includeHistogramAndRawExif,
                isProgressivePlaceholder = false,
            )
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun populateHistogramAndExtendedExif(
        asset: PhotoAsset,
        decoded: DecodedPhoto,
    ): DecodedPhoto {
        if (decoded.isExtendedMetadataReady || decoded.bitmap.isRecycled) return decoded
        val histogram = runCatching {
            computeSampledHistogram(decoded.bitmap)
        }.getOrElse { decoded.histogram }

        var extendedExif = decoded.exif
        val rawRef = asset.rawRef
        if (rawRef != null && hasMissingCoreExifInfo(extendedExif)) {
            val rawExif = readExifInterfaceFromRef(rawRef)
            if (rawExif != null) {
                extendedExif = mergeExifInfo(
                    base = extendedExif,
                    exifA = rawExif,
                    exifB = null,
                    embeddedOrHeaderBytes = null,
                )
            }
        }
        return decoded.copy(
            exif = extendedExif,
            histogram = histogram,
            isExtendedMetadataReady = true,
        )
    }

    fun decodeThumbnail(
        asset: PhotoAsset,
        maxEdge: Int,
        cachedIndex: RawPreviewIndex? = null,
        onIndexResolved: ((RawPreviewIndex) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): Bitmap? {
        return try {
            if (isCancelled()) return null
            var previewResult = PreviewExtractor.extract(
                asset = asset,
                tier = PreviewTier.THUMBNAIL,
                cachedIndex = cachedIndex,
            ) { ref ->
                storage.openRandomAccess(ref)
            }
            notifyPreviewIndex(previewResult, onIndexResolved)
            if (isCancelled()) return null

            var thumbIntermediate = decodeThumbFromPreview(asset, previewResult, maxEdge)
            if (thumbIntermediate == null && previewResult is PreviewResult.DirectStandardImage && asset.rawRef != null) {
                if (isCancelled()) return null
                val rawOnlyAsset = asset.copy(kind = AssetKind.RAW_ONLY, jpgRef = null)
                previewResult = PreviewExtractor.extract(
                    asset = rawOnlyAsset,
                    tier = PreviewTier.THUMBNAIL,
                    cachedIndex = cachedIndex,
                ) { ref ->
                    storage.openRandomAccess(ref)
                }
                notifyPreviewIndex(previewResult, onIndexResolved)
                if (isCancelled()) return null
                thumbIntermediate = decodeThumbFromPreview(rawOnlyAsset, previewResult, maxEdge)
            }

            val intermediate = thumbIntermediate ?: return null
            if (isCancelled()) {
                intermediate.bitmap.recycle()
                return null
            }
            val oriented = if (intermediate.alreadyOriented) {
                intermediate.bitmap
            } else {
                applyExifOrientation(intermediate.bitmap, intermediate.orientation)
            }
            normalizeAndClampBitmap(
                bitmap = oriented,
                maxEdge = maxEdge,
                targetConfig = Bitmap.Config.RGB_565,
            )
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun notifyPreviewIndex(
        result: PreviewResult,
        onIndexResolved: ((RawPreviewIndex) -> Unit)?,
    ) {
        if (onIndexResolved == null) return
        when (result) {
            is PreviewResult.EmbeddedJpeg -> result.preview.previewIndex?.let(onIndexResolved)
            is PreviewResult.RequiresPlatformFallback -> result.previewIndex?.let(onIndexResolved)
            is PreviewResult.DirectStandardImage -> Unit
        }
    }

    private data class DecodedBitmapWithState(
        val bitmap: Bitmap,
        val alreadyOriented: Boolean,
    )

    private data class FullDecodeIntermediate(
        val bitmap: Bitmap,
        val sourceLabel: String,
        val exifOrIccBytes: ByteArray?,
        val directRef: FileRef?,
        val alreadyOriented: Boolean,
    )

    private data class ThumbDecodeIntermediate(
        val bitmap: Bitmap,
        val orientation: Int,
        val alreadyOriented: Boolean,
    )

    private fun decodeFullFromPreview(
        asset: PhotoAsset,
        previewResult: PreviewResult,
    ): FullDecodeIntermediate? = when (previewResult) {
        is PreviewResult.DirectStandardImage -> {
            val ext = previewResult.ref.name.substringAfterLast('.', "").uppercase()
            val label = when (ext) {
                "JPEG", "JPG" -> "JPG"
                "PNG" -> "PNG"
                "WEBP" -> "WEBP"
                else -> ext.ifBlank { "IMG" }
            }
            val decoded = decodeRefSubsampled(
                ref = previewResult.ref,
                maxEdge = MAX_FULL_DECODE_EDGE,
                preferredConfig = Bitmap.Config.ARGB_8888,
            ) ?: return null
            val headerBytes = if (ext == "JPG" || ext == "JPEG") {
                storage.readBytes(previewResult.ref, maxBytes = ICC_HEADER_READ_BYTES)
            } else {
                null
            }
            FullDecodeIntermediate(
                bitmap = decoded.bitmap,
                sourceLabel = label,
                exifOrIccBytes = headerBytes,
                directRef = previewResult.ref,
                alreadyOriented = decoded.alreadyOriented,
            )
        }

        is PreviewResult.EmbeddedJpeg -> {
            val bytes = previewResult.preview.jpegBytes
            val bmp = decodeBytesSubsampled(
                bytes = bytes,
                maxEdge = MAX_FULL_DECODE_EDGE,
                knownWidth = previewResult.preview.width,
                knownHeight = previewResult.preview.height,
                preferredConfig = Bitmap.Config.ARGB_8888,
            ) ?: return null
            FullDecodeIntermediate(
                bitmap = bmp,
                sourceLabel = previewResult.preview.sourceLabel,
                exifOrIccBytes = bytes,
                directRef = null,
                alreadyOriented = false,
            )
        }

        is PreviewResult.RequiresPlatformFallback -> {
            val ref = asset.rawRef ?: asset.jpgRef ?: return null
            val bmp = decodeFallbackPlatform(ref, maxFallbackEdge = 3072) ?: return null
            FullDecodeIntermediate(
                bitmap = bmp,
                sourceLabel = "Android-RawFallback",
                exifOrIccBytes = null,
                directRef = ref,
                alreadyOriented = true,
            )
        }
    }

    private fun decodeThumbFromPreview(
        asset: PhotoAsset,
        previewResult: PreviewResult,
        maxEdge: Int,
    ): ThumbDecodeIntermediate? = when (previewResult) {
        is PreviewResult.DirectStandardImage -> {
            val decoded = decodeRefSubsampled(
                ref = previewResult.ref,
                maxEdge = maxEdge,
                preferredConfig = Bitmap.Config.RGB_565,
            ) ?: return null
            val orient = if (decoded.alreadyOriented) {
                ExifInterface.ORIENTATION_NORMAL
            } else {
                readExifOrientationFromRef(previewResult.ref)
            }
            ThumbDecodeIntermediate(decoded.bitmap, orient, decoded.alreadyOriented)
        }

        is PreviewResult.EmbeddedJpeg -> {
            val bytes = previewResult.preview.jpegBytes
            val dims = if (previewResult.preview.width != null && previewResult.preview.height != null) {
                previewResult.preview.width to previewResult.preview.height
            } else {
                JpegHeaderInspector.inspectDimensions(bytes)?.let { it.width to it.height }
            }
            val bmp = decodeBytesSubsampled(
                bytes = bytes,
                maxEdge = maxEdge,
                knownWidth = dims?.first,
                knownHeight = dims?.second,
                preferredConfig = Bitmap.Config.RGB_565,
            ) ?: return null
            val jpegOrient = readExifOrientationFromBytes(bytes)
            val finalOrient = if (jpegOrient in 2..8) {
                jpegOrient
            } else {
                previewResult.preview.previewIndex?.orientation?.takeIf { it in 2..8 }
                    ?: ExifInterface.ORIENTATION_NORMAL
            }
            ThumbDecodeIntermediate(bmp, finalOrient, alreadyOriented = false)
        }

        is PreviewResult.RequiresPlatformFallback -> {
            val ref = asset.rawRef ?: asset.jpgRef ?: return null
            val bmp = decodeFallbackPlatform(ref, maxFallbackEdge = maxEdge) ?: return null
            ThumbDecodeIntermediate(bmp, ExifInterface.ORIENTATION_NORMAL, alreadyOriented = true)
        }
    }

    private fun decodeRefSubsampled(
        ref: FileRef,
        maxEdge: Int,
        preferredConfig: Bitmap.Config,
    ): DecodedBitmapWithState? {
        val bytesPerPixel = if (preferredConfig == Bitmap.Config.RGB_565) 2L else 4L
        if (!isUriRef(ref)) {
            val fileBmp = runCatching {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(ref.uriOrPath, boundsOpts)
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW <= 0 || srcH <= 0) return@runCatching null

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(srcW, srcH, maxEdge, bytesPerPixel = bytesPerPixel)
                    inPreferredConfig = preferredConfig
                    inMutable = false
                }
                BitmapFactory.decodeFile(ref.uriOrPath, decodeOpts)
            }.getOrNull()
            if (fileBmp != null) return DecodedBitmapWithState(fileBmp, alreadyOriented = false)
            return decodeFallbackPlatform(ref, maxEdge)?.let { DecodedBitmapWithState(it, alreadyOriented = true) }
        }

        val uri = ref.uriOrPath.toUri()

        // 1. Seekable FileDescriptor two-pass decode (zero full-file ByteArray allocation)
        val fdBmp = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val fd = pfd.fileDescriptor
                Os.lseek(fd, 0L, OsConstants.SEEK_SET)
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(fd, null, boundsOpts)
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW <= 0 || srcH <= 0) return@use null

                Os.lseek(fd, 0L, OsConstants.SEEK_SET)
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(srcW, srcH, maxEdge, bytesPerPixel = bytesPerPixel)
                    inPreferredConfig = preferredConfig
                    inMutable = false
                }
                BitmapFactory.decodeFileDescriptor(fd, null, decodeOpts)
            }
        }.getOrNull()
        if (fdBmp != null) return DecodedBitmapWithState(fdBmp, alreadyOriented = false)

        // 2. Fallback: two-pass InputStream decode
        val streamBmp = runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return@runCatching null

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(srcW, srcH, maxEdge, bytesPerPixel = bytesPerPixel)
                inPreferredConfig = preferredConfig
                inMutable = false
            }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            }
        }.getOrNull()
        if (streamBmp != null) return DecodedBitmapWithState(streamBmp, alreadyOriented = false)

        // 3. Final fallback: Android ImageDecoder (auto-rotates via EXIF)
        return decodeFallbackPlatform(ref, maxEdge)?.let { DecodedBitmapWithState(it, alreadyOriented = true) }
    }

    private fun decodeBytesSubsampled(
        bytes: ByteArray,
        maxEdge: Int,
        knownWidth: Int? = null,
        knownHeight: Int? = null,
        preferredConfig: Bitmap.Config = Bitmap.Config.ARGB_8888,
    ): Bitmap? = runCatching {
        val bytesPerPixel = if (preferredConfig == Bitmap.Config.RGB_565) 2L else 4L
        val srcW: Int
        val srcH: Int
        if (knownWidth != null && knownHeight != null && knownWidth > 0 && knownHeight > 0) {
            srcW = knownWidth
            srcH = knownHeight
        } else {
            val boundsOpts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            srcW = boundsOpts.outWidth
            srcH = boundsOpts.outHeight
        }
        if (srcW <= 0 || srcH <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(srcW, srcH, maxEdge, bytesPerPixel = bytesPerPixel)
            inPreferredConfig = preferredConfig
            inMutable = false
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }.getOrNull()

    private fun decodeFallbackPlatform(ref: FileRef, maxFallbackEdge: Int): Bitmap? = runCatching {
        val source = if (isUriRef(ref)) {
            ImageDecoder.createSource(context.contentResolver, ref.uriOrPath.toUri())
        } else {
            ImageDecoder.createSource(File(ref.uriOrPath))
        }

        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
            val srcW = info.size.width
            val srcH = info.size.height
            val longEdge = max(srcW, srcH)
            if (longEdge > maxFallbackEdge && longEdge > 0) {
                val ratio = maxFallbackEdge.toFloat() / longEdge.toFloat()
                decoder.setTargetSize(
                    (srcW * ratio).roundToInt().coerceAtLeast(1),
                    (srcH * ratio).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }.getOrNull()

    private fun normalizeAndClampBitmap(
        bitmap: Bitmap,
        maxEdge: Int,
        targetConfig: Bitmap.Config = Bitmap.Config.ARGB_8888,
    ): Bitmap? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        var current = bitmap

        val longEdge = max(current.width, current.height)
        if (longEdge > maxEdge && maxEdge > 0) {
            val scale = maxEdge.toFloat() / longEdge.toFloat()
            val dstW = (current.width * scale).roundToInt().coerceAtLeast(1)
            val dstH = (current.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = runCatching {
                Bitmap.createScaledBitmap(current, dstW, dstH, true)
            }.getOrNull()
            if (scaled != null) {
                if (scaled !== current) current.recycle()
                current = scaled
            }
        }

        val effectiveTarget = if (targetConfig == Bitmap.Config.RGB_565 && current.hasAlpha()) {
            Bitmap.Config.ARGB_8888
        } else {
            targetConfig
        }
        if (current.config != effectiveTarget) {
            val copied = runCatching {
                current.copy(effectiveTarget, false)
            }.getOrNull()
            if (copied != null) {
                if (copied !== current) current.recycle()
                current = copied
            }
        }

        val allocBytes = current.allocationByteCount.toLong()
        if (allocBytes > MAX_CANVAS_BITMAP_BYTES) {
            val ratio = sqrt(MAX_CANVAS_BITMAP_BYTES.toDouble() / allocBytes.toDouble()).toFloat()
            val dstW = (current.width * ratio).roundToInt().coerceAtLeast(1)
            val dstH = (current.height * ratio).roundToInt().coerceAtLeast(1)
            val clamped = runCatching {
                Bitmap.createScaledBitmap(current, dstW, dstH, true)
            }.getOrNull()
            if (clamped != null) {
                if (clamped !== current) current.recycle()
                current = clamped
            }
        }

        return current
    }

    private fun extractCombinedExif(
        asset: PhotoAsset,
        embeddedOrHeaderBytes: ByteArray?,
        directRef: FileRef?,
        allowSlowRawFallback: Boolean = true,
    ): ExifInfo {
        val primaryExif = embeddedOrHeaderBytes?.let { readExifInterfaceFromBytes(it) }
            ?: directRef?.let { readExifInterfaceFromRef(it) }
            ?: asset.jpgRef?.let { readExifInterfaceFromRef(it) }

        val needsRawExif = allowSlowRawFallback && (primaryExif == null || hasMissingCoreExifTags(primaryExif))
        val rawExif = if (needsRawExif) {
            asset.rawRef?.let { readExifInterfaceFromRef(it) }
        } else {
            null
        }

        val exifA = primaryExif ?: rawExif
        val exifB = if (primaryExif != null) rawExif else null

        return mergeExifInfo(
            base = null,
            exifA = exifA,
            exifB = exifB,
            embeddedOrHeaderBytes = embeddedOrHeaderBytes,
        )
    }

    private fun mergeExifInfo(
        base: ExifInfo?,
        exifA: ExifInterface?,
        exifB: ExifInterface?,
        embeddedOrHeaderBytes: ByteArray?,
    ): ExifInfo {
        fun tag(name: String): String? =
            exifA?.getAttribute(name)?.takeIf { it.isNotBlank() }
                ?: exifB?.getAttribute(name)?.takeIf { it.isNotBlank() }

        fun doubleTag(name: String): Double? {
            val a = exifA?.getAttributeDouble(name, Double.NaN)
            if (a != null && a.isFinite() && a > 0.0) return a
            val b = exifB?.getAttributeDouble(name, Double.NaN)
            if (b != null && b.isFinite() && b > 0.0) return b
            return null
        }

        fun intTag(name: String): Int? {
            val a = exifA?.getAttributeInt(name, -1) ?: -1
            if (a > 0) return a
            val b = exifB?.getAttributeInt(name, -1) ?: -1
            if (b > 0) return b
            return null
        }

        val cameraModel = base?.cameraModel ?: ExifSanitizer.sanitizeString(tag(ExifInterface.TAG_MODEL))
        val lensModel = base?.lensModel ?: ExifSanitizer.sanitizeString(tag(ExifInterface.TAG_LENS_MODEL))
        val focalMm = base?.focalLengthMm ?: doubleTag(ExifInterface.TAG_FOCAL_LENGTH)
        val focal35 = base?.focalLength35mm ?: intTag(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)
        val shutter = base?.shutterSpeed ?: ExifSanitizer.formatShutterSpeed(doubleTag(ExifInterface.TAG_EXPOSURE_TIME))
        val aperture = base?.aperture ?: doubleTag(ExifInterface.TAG_F_NUMBER)
        val iso = base?.iso ?: intTag(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY) ?: intTag("ISOSpeedRatings")
        val orientation = base?.orientation ?: (exifA?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        ) ?: ExifInterface.ORIENTATION_NORMAL).coerceIn(1, 8)
        val dateTaken = base?.dateTaken ?: ExifSanitizer.sanitizeString(
            tag(ExifInterface.TAG_DATETIME_ORIGINAL) ?: tag(ExifInterface.TAG_DATETIME),
        )

        val exifColorSpace = when (intTag(ExifInterface.TAG_COLOR_SPACE)) {
            1 -> "sRGB"
            2 -> "Adobe RGB"
            65535 -> "Uncalibrated"
            else -> null
        }
        val embeddedIcc = embeddedOrHeaderBytes?.let { JpegHeaderInspector.inspectEmbeddedColorProfile(it) }
        val colorProfile = embeddedIcc
            ?: exifColorSpace
            ?: base?.colorProfile
            ?: "sRGB"

        return ExifInfo(
            cameraModel = cameraModel,
            lensModel = lensModel,
            focalLengthMm = focalMm,
            focalLength35mm = focal35,
            shutterSpeed = shutter,
            aperture = aperture,
            iso = iso,
            colorProfile = colorProfile,
            orientation = orientation,
            dateTaken = dateTaken,
        )
    }

    private fun hasMissingCoreExifInfo(exif: ExifInfo): Boolean =
        exif.cameraModel == null ||
            exif.lensModel == null ||
            exif.focalLengthMm == null ||
            exif.shutterSpeed == null ||
            exif.aperture == null ||
            exif.iso == null ||
            exif.dateTaken == null

    private fun hasMissingCoreExifTags(exif: ExifInterface): Boolean =
        exif.getAttribute(ExifInterface.TAG_MODEL).isNullOrBlank() ||
            exif.getAttribute(ExifInterface.TAG_LENS_MODEL).isNullOrBlank() ||
            exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH).isNullOrBlank() ||
            exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME).isNullOrBlank() ||
            exif.getAttribute(ExifInterface.TAG_F_NUMBER).isNullOrBlank() ||
            (exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY).isNullOrBlank() &&
                exif.getAttribute("ISOSpeedRatings").isNullOrBlank()) ||
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).isNullOrBlank()

    private fun readExifInterfaceFromBytes(bytes: ByteArray): ExifInterface? = runCatching {
        ByteArrayInputStream(bytes).use { ExifInterface(it) }
    }.getOrNull()

    private fun readExifInterfaceFromRef(ref: FileRef): ExifInterface? = runCatching {
        if (isUriRef(ref)) {
            val uri = ref.uriOrPath.toUri()
            val fromFd = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    ExifInterface(pfd.fileDescriptor)
                }
            }.getOrNull()
            fromFd ?: context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
        } else {
            ExifInterface(ref.uriOrPath)
        }
    }.getOrNull()

    private fun readExifOrientationFromBytes(bytes: ByteArray): Int =
        readExifInterfaceFromBytes(bytes)?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        ) ?: ExifInterface.ORIENTATION_NORMAL

    private fun readExifOrientationFromRef(ref: FileRef): Int =
        readExifInterfaceFromRef(ref)?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        ) ?: ExifInterface.ORIENTATION_NORMAL

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        if (orientation <= ExifInterface.ORIENTATION_NORMAL || orientation > 8) {
            return bitmap
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }

        val transformed = runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrNull() ?: return bitmap
        if (transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    private fun computeSampledHistogram(bitmap: Bitmap): RgbHistogram {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) {
            return HistogramEngine.computeFromArgb(IntArray(0))
        }

        val total = w.toLong() * h.toLong()
        if (total <= 200_000L) {
            val pixels = IntArray(total.toInt())
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            return HistogramEngine.computeFromArgb(pixels)
        }

        // Sample evenly spaced rows (~150k pixels) to stay < 2 ms without large temporary allocations.
        val targetRows = (150_000 / w.coerceAtLeast(1)).coerceIn(32, h)
        val rowStep = (h / targetRows).coerceAtLeast(1)
        val sampledRows = ((h + rowStep - 1) / rowStep)
        val samplePixels = IntArray(sampledRows * w)
        var dstOffset = 0
        var y = 0
        while (y < h && dstOffset + w <= samplePixels.size) {
            bitmap.getPixels(samplePixels, dstOffset, w, 0, y, w, 1)
            dstOffset += w
            y += rowStep
        }
        return HistogramEngine.computeFromArgb(samplePixels)
    }

    private fun isUriRef(ref: FileRef): Boolean =
        ref.uriOrPath.startsWith("content://") || ref.uriOrPath.startsWith("file://")

    internal companion object {
        internal const val MAX_FULL_DECODE_EDGE: Int = 4096
        internal const val SHARED_THUMB_DECODE_EDGE: Int = 360
        internal const val MAX_CANVAS_BITMAP_BYTES: Long = 80L * 1024L * 1024L
        private const val ICC_HEADER_READ_BYTES: Int = 512 * 1024

        internal fun calculateInSampleSize(
            srcW: Int,
            srcH: Int,
            maxEdge: Int,
            maxBytes: Long = MAX_CANVAS_BITMAP_BYTES,
            bytesPerPixel: Long = 4L,
        ): Int {
            if (srcW <= 0 || srcH <= 0 || maxEdge <= 0) return 1
            val longEdge = max(srcW, srcH)
            var sampleSize = 1
            while (longEdge / (sampleSize * 2) >= maxEdge) {
                sampleSize *= 2
            }
            while (((srcW / sampleSize).coerceAtLeast(1)).toLong() *
                ((srcH / sampleSize).coerceAtLeast(1)).toLong() * bytesPerPixel > maxBytes
            ) {
                sampleSize *= 2
            }
            return sampleSize
        }
    }
}
