package io.github.newtonh725.irismobile

import io.github.newtonh725.irismobile.core.model.AssetKind
import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.FilterMode
import io.github.newtonh725.irismobile.core.model.PickFlag
import io.github.newtonh725.irismobile.core.xmp.XmpCodec
import io.github.newtonh725.irismobile.decoder.AndroidImageDecoder
import io.github.newtonh725.irismobile.storage.IrisConfig
import io.github.newtonh725.irismobile.ui.adaptive.IrisLayoutProfile
import io.github.newtonh725.irismobile.ui.canvas.IrisCanvasController
import io.github.newtonh725.irismobile.ui.screen.phone.PhoneLayoutMetrics
import io.github.newtonh725.irismobile.ui.state.ActiveDialog
import io.github.newtonh725.irismobile.ui.state.FilterCounts
import io.github.newtonh725.irismobile.ui.state.GestureFeedback
import io.github.newtonh725.irismobile.ui.state.GestureFeedbackKind
import io.github.newtonh725.irismobile.ui.state.IrisUiState
import io.github.newtonh725.irismobile.ui.state.ViewMode
import io.github.newtonh725.irismobile.updater.GitHubUpdater
import io.github.newtonh725.irismobile.updater.ReleaseInfo
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSanityTest {
    @Test
    fun corePhotoModelsAccessibleFromApp() {
        val meta = CullingMetadata(rating = 9, pick = PickFlag.PICKED)
        assertEquals(5, meta.rating)
        assertEquals(3, meta.pick.xmpValue)
        assertEquals("RAW_PLUS_JPG", AssetKind.RAW_PLUS_JPG.name)
    }

    @Test
    fun calculateInSampleSizeCapsHighMegapixelAndPanoramicJpgsBelowCanvasLimit() {
        val highMpCases = listOf(
            6000 to 4000,   // 24 MP
            7728 to 5152,   // 40 MP
            9504 to 6336,   // 61 MP
            16320 to 12240, // 200 MP
        )
        for ((w, h) in highMpCases) {
            val sample = AndroidImageDecoder.calculateInSampleSize(
                srcW = w,
                srcH = h,
                maxEdge = AndroidImageDecoder.MAX_FULL_DECODE_EDGE,
            )
            val decodedW = (w / sample).coerceAtLeast(1)
            val decodedH = (h / sample).coerceAtLeast(1)
            val bytes = decodedW.toLong() * decodedH.toLong() * 4L
            assertTrue("Expected <= 80 MB for ${w}x$h (sample=$sample, bytes=$bytes)", bytes <= AndroidImageDecoder.MAX_CANVAS_BITMAP_BYTES)
            assertTrue("Expected long edge < 8192 for ${w}x$h", max(decodedW, decodedH) < AndroidImageDecoder.MAX_FULL_DECODE_EDGE * 2)
        }

        // Extreme panorama: 16384 x 2000 must still be subsampled
        val panoFullSample = AndroidImageDecoder.calculateInSampleSize(16384, 2000, AndroidImageDecoder.MAX_FULL_DECODE_EDGE)
        assertTrue("Expected sampleSize >= 4 for 16384x2000 full decode, got $panoFullSample", panoFullSample >= 4)

        val panoThumbSample = AndroidImageDecoder.calculateInSampleSize(16384, 2000, 360)
        assertTrue("Expected sampleSize >= 32 for 16384x2000 thumb decode, got $panoThumbSample", panoThumbSample >= 32)

        // Small image stays unscaled (sampleSize == 1)
        assertEquals(1, AndroidImageDecoder.calculateInSampleSize(1600, 1080, AndroidImageDecoder.MAX_FULL_DECODE_EDGE))
    }

    @Test
    fun uiStateAnyDialogOpenCoversUpdateAndConfirmDialogs() {
        val base = IrisUiState()
        assertFalse(base.anyDialogOpen)
        assertTrue(base.copy(activeDialog = ActiveDialog.GUIDE).anyDialogOpen)
        assertTrue(base.copy(isDownloadingUpdate = true).anyDialogOpen)
        assertTrue(base.copy(needsInstallPackagesPermission = true).anyDialogOpen)
        assertTrue(
            base.copy(
                availableUpdate = ReleaseInfo(
                    versionName = "1.6.0",
                    tagName = "v1.6.0",
                    releaseNotes = "notes",
                    apkDownloadUrl = "https://example.com/app.apk",
                    checksumDownloadUrl = "https://example.com/app.apk.sha256",
                    expectedSizeBytes = 1024L,
                    htmlUrl = "https://example.com/releases/v1.6.0",
                ),
            ).anyDialogOpen,
        )
    }

    @Test
    fun filterCountsTracksIncrementalUpdatesAccurately() {
        val initial = FilterCounts(all = 1, hideRejected = 1)
        val afterPick = initial.updateForAssetChange(
            oldMeta = CullingMetadata(rating = 0, pick = PickFlag.NONE),
            newMeta = CullingMetadata(rating = 5, pick = PickFlag.PICKED),
        )
        assertEquals(1, afterPick.countFor(FilterMode.ALL))
        assertEquals(1, afterPick.countFor(FilterMode.PICKED_ONLY))
        assertEquals(1, afterPick.countFor(FilterMode.HIDE_REJECTED))
        assertEquals(1, afterPick.countFor(FilterMode.MIN_RATING_1))
        assertEquals(1, afterPick.countFor(FilterMode.MIN_RATING_3))
        assertEquals(1, afterPick.countFor(FilterMode.RATING_5))
    }

    @Test
    fun canvasControllerPreservesCustomZoomAcrossViewportResize() {
        val controller = IrisCanvasController()
        controller.updateGeometry(vpW = 1200f, vpH = 800f, imgW = 4000f, imgH = 3000f, resetToFit = true)
        assertTrue(controller.isFitMode)

        controller.toggleFitAndOneToOne()
        assertFalse(controller.isFitMode)
        assertEquals(1.0f, controller.scale, 0.001f)

        // Simulates opening EXIF sidebar shrinking viewport width from 1200 to 880
        controller.updateGeometry(vpW = 880f, vpH = 800f, imgW = 4000f, imgH = 3000f, resetToFit = false)
        assertFalse(controller.isFitMode)
        assertEquals(1.0f, controller.scale, 0.001f)
    }

    @Test
    fun coordinatorCanvasControllerIsolatesPagesResetsSettledAndDetectsPanEdges() {
        val coordinator = IrisCanvasController()
        val page1 = coordinator.forAsset(101L)
        val page2 = coordinator.forAsset(102L)

        page1.updateGeometry(vpW = 1000f, vpH = 800f, imgW = 4000f, imgH = 3000f, resetToFit = true)
        page2.updateGeometry(vpW = 1000f, vpH = 800f, imgW = 3000f, imgH = 4000f, resetToFit = true)

        coordinator.bindActiveAsset(101L)
        assertTrue(coordinator.isFitMode)

        // Zoom page 1 to 1:1 (wider than viewport -> neither edge is reached while centered)
        coordinator.toggleFitAndOneToOne()
        assertFalse(coordinator.isFitMode)
        assertFalse(page1.isFitMode)
        assertTrue(page2.isFitMode)
        assertFalse(coordinator.isAtLeftEdge())
        assertFalse(coordinator.isAtRightEdge())

        // Pan all the way right (+X) -> reaches left edge of photo
        page1.panBy(androidx.compose.ui.geometry.Offset(5000f, 0f))
        assertTrue(coordinator.isAtLeftEdge())
        assertFalse(coordinator.isAtRightEdge())

        // Pan all the way left (-X) -> reaches right edge of photo
        page1.panBy(androidx.compose.ui.geometry.Offset(-10000f, 0f))
        assertFalse(coordinator.isAtLeftEdge())
        assertTrue(coordinator.isAtRightEdge())

        // Settle onto page 2 -> page 1 resets back to Fit automatically
        coordinator.onSettledAsset(102L)
        assertTrue(page1.isFitMode)
        assertTrue(coordinator.isFitMode)
        assertEquals(0.2f, coordinator.fitScale, 0.001f)
    }

    @Test
    fun filmstripOpenByDefaultAndUnifiedSnackbarOffsetsClearDock() {
        assertTrue(IrisConfig().filmstripOpen)
        assertFalse(IrisConfig().evaluationMode)
        val defaultState = IrisUiState()
        assertTrue(defaultState.filmstripOpen)
        assertFalse(defaultState.evaluationMode)
        val loadedState = defaultState.copy(isScanning = true)
        val evalState = loadedState.copy(evaluationMode = true)

        val phoneProfile = IrisLayoutProfile.resolve(412f, 915f)
        val tabletProfile = IrisLayoutProfile.resolve(1352f, 846f)

        val phoneDefault = PhoneLayoutMetrics.snackbarBottomPadding(loadedState, phoneProfile)
        val phoneEvalOpen = PhoneLayoutMetrics.snackbarBottomPadding(evalState, phoneProfile)
        val phoneOpenWithStarStrip = PhoneLayoutMetrics.snackbarBottomPadding(
            evalState,
            phoneProfile,
            dockExpanded = true,
            starStripOpen = true,
        )
        val phoneLandscapeProfile = IrisLayoutProfile.resolve(915f, 412f)
        val phoneLandscapeOpen = PhoneLayoutMetrics.snackbarBottomPadding(evalState, phoneLandscapeProfile)
        val tabletOpen = PhoneLayoutMetrics.snackbarBottomPadding(evalState, tabletProfile)
        val phoneClosed = PhoneLayoutMetrics.snackbarBottomPadding(evalState.copy(filmstripOpen = false), phoneProfile)
        val gridMode = PhoneLayoutMetrics.snackbarBottomPadding(loadedState.copy(viewMode = ViewMode.GRID), phoneProfile)

        assertTrue(phoneEvalOpen > phoneDefault)
        assertTrue(tabletOpen > phoneEvalOpen)
        assertTrue(phoneOpenWithStarStrip > phoneEvalOpen)
        assertTrue(phoneEvalOpen > phoneLandscapeOpen)
        assertTrue(phoneEvalOpen > phoneClosed)
        assertEquals(20f, gridMode.value, 0.001f)

        val feedback = GestureFeedback(GestureFeedbackKind.PICKED, "Copiato nella destinazione target", 1L)
        assertEquals(GestureFeedbackKind.PICKED, feedback.kind)
    }

    @Test
    fun gitHubUpdaterRejectsUntrustedOrInsecureUrls() {
        assertTrue(GitHubUpdater.isAllowedDownloadUrl("https://github.com/NewtonH725/iris-mobile/releases/download/v1.0.0/app.apk"))
        assertTrue(GitHubUpdater.isAllowedDownloadUrl("https://objects.githubusercontent.com/some/asset"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("http://github.com/NewtonH725/iris-mobile/app.apk"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("https://evil.example.com/app.apk"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("https://github.com@evil.example.com/app.apk"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("file:///sdcard/app.apk"))
    }

    @Test
    fun xmpCodecHandlesMalformedAndOversizedXmlSafely() {
        assertEquals(CullingMetadata(), XmpCodec.parse("<<<not xml>>>"))
        val oversized = "<x:xmpmeta>" + "a".repeat(2 * 1024 * 1024 + 10)
        assertEquals(CullingMetadata(), XmpCodec.parse(oversized))
    }
}
