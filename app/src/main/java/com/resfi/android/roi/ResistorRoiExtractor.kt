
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

    private val bodyDetector = ResistorBodyDetector()
    private val fallbackDetector = CardBoundsDetector()

    companion object {
        private const val TAG = "ResFiROI"
    }

    override fun extract(frame: FrameInput): RoiOutcome {

        val bitmap = frame.bitmap

        if (bitmap.width < 64 || bitmap.height < 64) {
            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // 1. Once gercek direnc algoritmasini dene.
        val primaryBounds = runCatching {
            bodyDetector.detect(bitmap)
        }.onFailure {
            Log.w(TAG, "Primary detector failed", it)
        }.getOrNull()

        // Tek bant veya cok kucuk nesne secimini ele.
        val primaryValid =
            primaryBounds?.takeIf {
                isValidPrimary(it, bitmap)
            }

        // 2. Ilk tespit gecersizse yedek algoritma.
        val selectedBounds: Rect
        val detectorName: String

        if (primaryValid != null) {

            selectedBounds = primaryValid
            detectorName = "ResistorBodyDetector"

        } else {

            Log.d(
                TAG,
                "Primary ROI rejected; trying fallback"
            )

            val fallbackBounds = runCatching {
                detectFallback(bitmap)
            }.onFailure {
                Log.w(TAG, "Fallback failed", it)
            }.getOrNull()

            if (fallbackBounds == null) {
                return RoiOutcome.Rejected(
                    RejectReason.NO_OBJECT
                )
            }

            selectedBounds = fallbackBounds
            detectorName = "CardBoundsDetector"
        }

        // 3. Goruntu sinirlarini kontrol et.
        val left = selectedBounds.left.coerceIn(
            0, bitmap.width - 1
        )

        val top = selectedBounds.top.coerceIn(
            0, bitmap.height - 1
        )

        val right = selectedBounds.right.coerceIn(
            left + 1, bitmap.width
        )

        val bottom = selectedBounds.bottom.coerceIn(
            top + 1, bitmap.height
        )

        if (right <= left || bottom <= top) {
            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // 4. Govdeyi kirp.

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
            "Detector=$detectorName " +
                    "ROI=${cropped.width}x${cropped.height}"
        )

        // 5. Ortak ROI ciktisi.
        // Hizalama henuz bu sinifa entegre degil.

        // 5. Gercek direnci yatay hizala.

        val aligned = ResistorAxisAligner().align(cropped)

        if (aligned == null) {
            Log.w(TAG, "Resistor alignment failed")

            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        if (aligned == null) {
            Log.w(TAG, "Resistor alignment failed")

            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // 6. K2 icin hizalanmis ROI uret.
        Log.d(
            TAG,
            "Normalized ROI: " +
                    "${aligned.bitmap.width}x" +
                    "${aligned.bitmap.height}, " +
                    "angle=${aligned.angleDegrees}"
        )

        return RoiOutcome.Found(
            NormalizedRoi(
                bitmap = aligned.bitmap,
                sourceBounds = Rect(
                    left, top, right, bottom
                ),
                rotationDegrees =
                    aligned.angleDegrees.toFloat(),
                frameId = frame.frameId
            )
        )

    }

    // Ilk algoritmanin tek bir renk bandini
    // direnç govdesi sanmasini engeller.
    private fun isValidPrimary(
        rect: Rect,
        bitmap: Bitmap
    ): Boolean {

        val w = rect.width()
        val h = rect.height()

        if (w <= 0 || h <= 0) return false

        val areaRatio =
            w.toDouble() * h /
                    (bitmap.width.toDouble() * bitmap.height)

        val aspectRatio =
            maxOf(w, h).toDouble() / minOf(w, h)

        val widthRatio =
            w.toDouble() / bitmap.width

        val heightRatio =
            h.toDouble() / bitmap.height

        return (
                areaRatio in 0.06..0.85 &&
                        aspectRatio >= 1.35 &&
                        widthRatio >= 0.17 &&
                        heightRatio >= 0.09
                )
    }

    // Yedek algoritma:
    // Donuk dikdortgen kosesinden sinir hesaplar.
    private fun detectFallback(
        bitmap: Bitmap
    ): Rect? {

        val corners = fallbackDetector
            .detectCorners(bitmap)
            ?: return null

        if (corners.size != 4) return null

        fun distance(a: Point, b: Point): Double =
            hypot(a.x - b.x, a.y - b.y)

        val sideA = distance(corners[0], corners[1])
        val sideB = distance(corners[1], corners[2])

        if (sideA < 2.0 || sideB < 2.0) return null

        val aspectRatio =
            maxOf(sideA, sideB) / minOf(sideA, sideB)

        val areaRatio =
            sideA * sideB /
                    (bitmap.width.toDouble() * bitmap.height)

        // Cok kucuk nesne ve kareye yakin
        // yanlis adaylari ele.
        if (aspectRatio !in 1.5..10.0 ||
            areaRatio !in 0.065..0.85
        ) {
            return null
        }

        val left = floor(
            corners.minOf { it.x }
        ).toInt().coerceIn(0, bitmap.width - 1)

        val top = floor(
            corners.minOf { it.y }
        ).toInt().coerceIn(0, bitmap.height - 1)

        val right = ceil(
            corners.maxOf { it.x }
        ).toInt().coerceIn(left + 1, bitmap.width)

        val bottom = ceil(
            corners.maxOf { it.y }
        ).toInt().coerceIn(top + 1, bitmap.height)

        return Rect(left, top, right, bottom)
    }
}
