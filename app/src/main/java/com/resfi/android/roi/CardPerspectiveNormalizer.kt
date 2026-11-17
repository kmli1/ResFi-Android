
package com.resfi.android.roi

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

class CardPerspectiveNormalizer {

    data class Result(
        val bitmap: Bitmap,
        val angleDegrees: Double
    )

    fun normalize(bitmap: Bitmap): Result? {

        // K1-02 ile aynı tespit yöntemini kullan.
        val corners = CardBoundsDetector()
            .detectCorners(bitmap) ?: return null

        // Köşeleri sırala.
        val tl = corners.minByOrNull {
            it.x + it.y
        } ?: return null

        val br = corners.maxByOrNull {
            it.x + it.y
        } ?: return null

        val tr = corners.maxByOrNull {
            it.x - it.y
        } ?: return null

        val bl = corners.minByOrNull {
            it.x - it.y
        } ?: return null

        if (listOf(tl, tr, br, bl).distinct().size != 4) {
            return null
        }

        fun distance(a: Point, b: Point): Double {
            return hypot(a.x - b.x, a.y - b.y)
        }

        var width = maxOf(
            distance(tl, tr),
            distance(bl, br)
        ).roundToInt()

        var height = maxOf(
            distance(tl, bl),
            distance(tr, br)
        ).roundToInt()

        // Uzun kenar yatay olacak.
        val orderedCorners: List<Point>

        if (width >= height) {
            orderedCorners = listOf(tl, tr, br, bl)
        } else {
            orderedCorners = listOf(bl, tl, tr, br)

            val temp = width
            width = height
            height = temp
        }

        if (width < 2 || height < 2) return null

        val srcPoints = MatOfPoint2f(
            *orderedCorners.toTypedArray()
        )

        val dstPoints = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((width - 1).toDouble(), 0.0),
            Point(
                (width - 1).toDouble(),
                (height - 1).toDouble()
            ),
            Point(0.0, (height - 1).toDouble())
        )

        val source = Mat()
        val corrected = Mat()

        try {
            Utils.bitmapToMat(bitmap, source)

            val transform = Imgproc.getPerspectiveTransform(
                srcPoints, dstPoints
            )

            try {
                Imgproc.warpPerspective(
                    source,
                    corrected,
                    transform,
                    Size(width.toDouble(), height.toDouble())
                )

                val output = Bitmap.createBitmap(
                    width,
                    height,
                    Bitmap.Config.ARGB_8888
                )

                Utils.matToBitmap(corrected, output)

                val first = orderedCorners[0]
                val second = orderedCorners[1]

                val angle = Math.toDegrees(
                    atan2(
                        second.y - first.y,
                        second.x - first.x
                    )
                )

                return Result(
                    bitmap = output,
                    angleDegrees = angle
                )

            } finally {
                transform.release()
            }

        } finally {
            srcPoints.release()
            dstPoints.release()
            source.release()
            corrected.release()
        }
    }
}
