package io.github.newtonh725.irismobile

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import io.github.newtonh725.irismobile.core.model.ExifInfo

/**
 * Minimal Phase 1 placeholder Activity verifying :core-photo integration.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val samplePill = ExifInfo(
            focalLengthMm = 33.0,
            aperture = 1.4,
            shutterSpeed = "1/500s",
            iso = 160,
            colorProfile = "sRGB",
        ).formatExifPill()
        val tv = TextView(this).apply {
            text = "Iris Mobile v0.1.0\n$samplePill"
            setPadding(48, 48, 48, 48)
        }
        setContentView(tv)
    }
}
