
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

        private const val SIDE_CROP_RATIO = 0.15
        private const val SIDE_MARGIN_PX = 4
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

        // 1. Gercek direnc govdesini ara.
        val primary = runCatching {
            bodyDetector.detect(bitmap)
        }.onFailure {
            Log.w(
                TAG,
                "ResistorBodyDetector error",
                it
            )
        }.getOrNull()

        // Birincil gövde kutusunu boyut ve alan kurallarına göre denetle.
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

        // 3. Gercek direnc icin guvenli ROI.
        // Egik govdenin erken kirpilmasini azaltir.
        // Sadece RESISTOR modunda calisir.

        // Eğik gövdenin uçları ilk kırpmada kalabilsin diye kaynak kutusunu genişlet.
        val padX = maxOf(
            (selected.width() * 0.60).toInt(),
            (bitmap.width * 0.03).toInt()
        )

        val padY = maxOf(
            (selected.height() * 0.60).toInt(),
            (bitmap.height * 0.03).toInt()
        )

        val left = (selected.left - padX)
            .coerceIn(0, bitmap.width - 1)

        val top = (selected.top - padY)
            .coerceIn(0, bitmap.height - 1)

        val right = (selected.right + padX)
            .coerceIn(left + 1, bitmap.width)

        val bottom = (selected.bottom + padY)
            .coerceIn(top + 1, bitmap.height)

        Log.d(
            TAG,
            "RESISTOR_ROI_EXPANDED " +
                    "original=$selected, " +
                    "expanded=[$left,$top,$right,$bottom]"
        )

        // 4. Ilk ROI kirpma.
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

            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // =========================================
        // 6. YENI: HIZALAMA SONRASI YATAY KIRPMA
        // =========================================

        val alignedBitmap = aligned.bitmap

        // The aligned contour can already span the cropped bitmap. Cap the
        // optional side trim at the measured subject bounds in aligned coordinates.
        // İstenen yan kırpmayı hesapla. Aşağıdaki sınırlar ölçülen öznenin çevresindeki payı korur.
        val requestedTrim = if (alignedBitmap.width >= 40) {
            (alignedBitmap.width * SIDE_CROP_RATIO).toInt().coerceAtMost((alignedBitmap.width - 20) / 2)
        } else 0
        val leftTrim = minOf(requestedTrim, (aligned.subjectColumns.first - SIDE_MARGIN_PX).coerceAtLeast(0))
        val rightTrim = minOf(
            requestedTrim,
            (alignedBitmap.width - 1 - aligned.subjectColumns.last - SIDE_MARGIN_PX).coerceAtLeast(0)
        )
        val finalWidth = alignedBitmap.width - leftTrim - rightTrim
        val finalBitmap = if (leftTrim > 0 || rightTrim > 0) {
            Bitmap.createBitmap(alignedBitmap, leftTrim, 0, finalWidth, alignedBitmap.height)
        } else alignedBitmap

        Log.d(
            TAG,
            "POST_ALIGNMENT_CROP: " +
                    "ratio=$SIDE_CROP_RATIO, " +
                    "subject=${aligned.subjectColumns}, " +
                    "leftCrop=$leftTrim, " +
                    "rightCrop=$rightTrim, " +
                    "original=${alignedBitmap.width}x" +
                    "${alignedBitmap.height}, " +
                    "final=${finalBitmap.width}x" +
                    "${finalBitmap.height}"
        )

        // =========================================
        // 7. K2 ICIN SON ROI
        // =========================================

        Log.d(
            TAG,
            "Normalized ROI=" +
                    "${finalBitmap.width}x" +
                    "${finalBitmap.height}, " +
                    "angle=${aligned.angleDegrees}"
        )

        return RoiOutcome.Found(
            NormalizedRoi(
                bitmap = finalBitmap,

                // Bunlar orijinal fotoğraftaki
                // ilk tespit koordinatlaridir.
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
     * Kart tespitini yedek olarak koru.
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
