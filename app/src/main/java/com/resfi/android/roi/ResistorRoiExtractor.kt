
package com.resfi.android.roi

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import com.resfi.android.contracts.FrameInput
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.RoiExtractor
import com.resfi.android.contracts.RoiOutcome
import org.opencv.core.Point
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

class ResistorRoiExtractor : RoiExtractor {

    private val bodyDetector =
        ResistorBodyDetector()

    private val fallbackDetector =
        CardBoundsDetector()

    companion object {
        private const val TAG = "ResFiROI"
    }

    override fun extract(
        frame: FrameInput
    ): RoiOutcome {

        val bitmap = frame.bitmap

        if (
            bitmap.width < 64 ||
            bitmap.height < 64
        ) {
            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // 1. Gercek direnç govdesini ara.
        val primary = runCatching {
            bodyDetector.detect(bitmap)
        }.onFailure {
            Log.w(
                TAG,
                "ResistorBodyDetector error",
                it
            )
        }.getOrNull()

        val validPrimary = primary?.takeIf {
            isValidPrimary(it, bitmap)
        }

        Log.d(
            TAG,
            "Primary=$primary, " +
                    "accepted=${validPrimary != null}, " +
                    "input=${bitmap.width}x${bitmap.height}"
        )

        // 2. Yedek tespit.
        val selected: Rect
        val detectorName: String

        if (validPrimary != null) {

            selected = validPrimary
            detectorName = "ResistorBodyDetector"

        } else {

            val fallback = runCatching {
                detectFallback(bitmap)
            }.onFailure {
                Log.w(
                    TAG,
                    "Fallback error",
                    it
                )
            }.getOrNull()

            if (fallback == null) {
                Log.w(
                    TAG,
                    "NO_OBJECT: no valid resistor ROI"
                )

                return RoiOutcome.Rejected(
                    RejectReason.NO_OBJECT
                )
            }

            selected = fallback
            detectorName =
                "CardBoundsDetector(fallback)"
        }

        // 3. Guvenli ROI koordinatlari.
        val left = selected.left.coerceIn(
            0, bitmap.width - 1
        )

        val top = selected.top.coerceIn(
            0, bitmap.height - 1
        )

        val right = selected.right.coerceIn(
            left + 1,
            bitmap.width
        )

        val bottom = selected.bottom.coerceIn(
            top + 1,
            bitmap.height
        )

        if (
            right - left < 12 ||
            bottom - top < 12
        ) {
            Log.w(
                TAG,
                "NO_OBJECT: ROI too small"
            )

            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // 4. Goruntuyu kirp.
        val cropped = Bitmap.createBitmap(
            bitmap,
            left,
            top,
            right - left,
            bottom - top
        ).copy(
            Bitmap.Config.ARGB_8888,
            false
        ) ?: return RoiOutcome.Rejected(
            RejectReason.NO_OBJECT
        )

        Log.d(
            TAG,
            "Detector=$detectorName, " +
                    "crop=${cropped.width}x${cropped.height}, " +
                    "rect=[$left,$top,$right,$bottom]"
        )

        // 5. Direnci yatay hizala.
        val aligned = runCatching {
            ResistorAxisAligner().align(cropped)
        }.onFailure {
            Log.w(
                TAG,
                "ResistorAxisAligner exception",
                it
            )
        }.getOrNull()

        if (aligned == null) {
            Log.w(
                TAG,
                "ALIGNMENT_FAILED: " +
                        "ROI found but alignment failed"
            )

            // Mevcut RejectReason sozlesmesinde
            // ayri hizalama hatasi olmadigi icin
            // NO_OBJECT ile geriye donuyoruz.
            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // 6. K2'ye hizalanmis ROI ver.
        Log.d(
            TAG,
            "Normalized ROI=" +
                    "${aligned.bitmap.width}x" +
                    "${aligned.bitmap.height}, " +
                    "angle=${aligned.angleDegrees}"
        )

        return RoiOutcome.Found(
            NormalizedRoi(
                bitmap = aligned.bitmap,
                sourceBounds = Rect(
                    left,
                    top,
                    right,
                    bottom
                ),
                rotationDegrees =
                    aligned.angleDegrees.toFloat(),
                frameId = frame.frameId
            )
        )
    }

    /**
     * Capraz direncin axis-aligned ROI kutusu
     * kareye yakin olabilir.
     *
     * Eski aspectRatio >= 1.35 kontrolunu
     * bu nedenle kullanmiyoruz.
     */
    private fun isValidPrimary(
        rect: Rect,
        bitmap: Bitmap
    ): Boolean {

        val w = rect.width()
        val h = rect.height()

        if (w < 12 || h < 12) {
            return false
        }

        val areaRatio =
            w.toDouble() * h /
                    (
                            bitmap.width.toDouble() *
                                    bitmap.height
                            )

        val widthRatio =
            w.toDouble() / bitmap.width

        val heightRatio =
            h.toDouble() / bitmap.height

        return (
                areaRatio in 0.008..0.82 &&
                        widthRatio >= 0.10 &&
                        heightRatio >= 0.07
                )
    }

    /**
     * Eski kart tespitini konservatif
     * yedek olarak koruyoruz.
     *
     * Donen kose sirasi garanti edilmedigi
     * icin merkezi aciya gore siraliyoruz.
     */
    private fun detectFallback(
        bitmap: Bitmap
    ): Rect? {

        val corners = fallbackDetector
            .detectCorners(bitmap)
            ?: return null

        if (corners.size != 4) {
            return null
        }

        val centerX =
            corners.map { it.x }.average()

        val centerY =
            corners.map { it.y }.average()

        val ordered = corners.sortedBy {
            kotlin.math.atan2(
                it.y - centerY,
                it.x - centerX
            )
        }

        val lengths = (0..3).map { i ->
            val a: Point = ordered[i]
            val b: Point = ordered[(i + 1) % 4]

            hypot(
                a.x - b.x,
                a.y - b.y
            )
        }

        val major =
            lengths.maxOrNull() ?: return null

        val minor =
            lengths.minOrNull() ?: return null

        if (
            minor < 2.0 ||
            major / minor !in 1.5..10.0
        ) {
            return null
        }

        val left = floor(
            corners.minOf { it.x }
        ).toInt().coerceIn(
            0,
            bitmap.width - 1
        )

        val top = floor(
            corners.minOf { it.y }
        ).toInt().coerceIn(
            0,
            bitmap.height - 1
        )

        val right = ceil(
            corners.maxOf { it.x }
        ).toInt().coerceIn(
            left + 1,
            bitmap.width
        )

        val bottom = ceil(
            corners.maxOf { it.y }
        ).toInt().coerceIn(
            top + 1,
            bitmap.height
        )

        val result = Rect(
            left,
            top,
            right,
            bottom
        )

        val areaRatio =
            result.width().toDouble() *
                    result.height() /
                    (
                            bitmap.width.toDouble() *
                                    bitmap.height
                            )

        if (areaRatio !in 0.015..0.50) {
            return null
        }

        if (
            centerX !in
            bitmap.width * 0.12..
            bitmap.width * 0.88 ||
            centerY !in
            bitmap.height * 0.12..
            bitmap.height * 0.88
        ) {
            return null
        }

        return result
    }
}
