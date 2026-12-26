package io.github.newtonh725.irismobile.ui.adaptive

import kotlin.math.min

enum class IrisFormFactor {
    PHONE,
    TABLET,
}

/**
 * Pure-Kotlin window classification for adaptive Phone vs Tablet UX.
 *
 * Uses the Android smallest-width (sw600dp) rule on the current window dimensions
 * so rotation, split-screen, and foldable posture changes re-evaluate seamlessly.
 */
data class IrisLayoutProfile(
    val formFactor: IrisFormFactor,
    val widthDp: Float,
    val heightDp: Float,
) {
    val isPhone: Boolean get() = formFactor == IrisFormFactor.PHONE
    val isTablet: Boolean get() = formFactor == IrisFormFactor.TABLET
    val isLandscape: Boolean get() = widthDp > heightDp
    val isPhoneLandscape: Boolean get() = isPhone && isLandscape
    val useExifSidebar: Boolean get() = isTablet && widthDp >= EXPANDED_WIDTH_DP
    val showGridSizeSlider: Boolean get() = isTablet

    companion object {
        const val PHONE_MAX_SMALLEST_WIDTH_DP = 600f
        const val EXPANDED_WIDTH_DP = 840f

        fun resolve(widthDp: Float, heightDp: Float): IrisLayoutProfile {
            val safeWidth = widthDp.coerceAtLeast(0f)
            val safeHeight = heightDp.coerceAtLeast(0f)
            val smallestWidth = min(safeWidth, safeHeight)
            val formFactor = if (smallestWidth < PHONE_MAX_SMALLEST_WIDTH_DP) {
                IrisFormFactor.PHONE
            } else {
                IrisFormFactor.TABLET
            }
            return IrisLayoutProfile(
                formFactor = formFactor,
                widthDp = safeWidth,
                heightDp = safeHeight,
            )
        }

        val DefaultTablet: IrisLayoutProfile = resolve(1280f, 800f)
    }
}
