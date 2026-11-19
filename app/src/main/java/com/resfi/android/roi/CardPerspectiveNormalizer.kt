package com.resfi.android.roi

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

class CardPerspectiveNormalizer {

    data class Result(
        val bitmap: Bitmap,
        val angleDegrees: Double,
        val sourceBounds: Rect
    )

    fun normalize(bitmap: Bitmap): Result? {

        val corners = CardBoundsDetector().detectCorners(bitmap)

        if (corners == null || corners.size != 4) {
            Log.w("ResFiK1", "CARD_NO_CORNERS")
            return null
        }

        fun distance(a: Point, b: Point): Double =
            hypot(a.x - b.x, a.y - b.y)

        for (i in corners.indices) {
            for (j in i + 1 until corners.size) {
                if (distance(corners[i], corners[j]) < 2.0) {
                    Log.w("ResFiK1", "CARD_DUPLICATE_CORNERS")
                    return null
                }
            }
        }

        val centerX = corners.map { it.x }.average()
        val centerY = corners.map { it.y }.average()

        val circular = corners.sortedBy { point ->
            atan2(point.y - centerY, point.x - centerX)
        }

        val sides = DoubleArray(4) { i ->
            distance(circular[i], circular[(i + 1) % 4])
        }

        val longest = sides.maxOrNull() ?: return null
        if (longest < 20.0) return null

        val longEdges = (0 until 4).filter { i ->
            sides[i] >= longest * 0.75
        }

        if (longEdges.isEmpty()) return null

        val firstEdge = longEdges.minWithOrNull(
            compareBy<Int> { i ->
                (circular[i].y + circular[(i + 1) % 4].y) / 2.0
            }.thenBy { i ->
                (circular[i].x + circular[(i + 1) % 4].x) / 2.0
            }
        ) ?: return null

        val ordered = Array(4) { i ->
            circular[(firstEdge + i) % 4]
        }

        var outputWidth = maxOf(
            distance(ordered[0], ordered[1]),
            distance(ordered[2], ordered[3])
        ).roundToInt()

        var outputHeight = maxOf(
            distance(ordered[1], ordered[2]),
            distance(ordered[3], ordered[0])
        ).roundToInt()

        if (outputWidth < 20 || outputHeight < 10) return null

        val aspect = outputWidth.toDouble() / outputHeight
        if (aspect !in 1.20..15.0) {
            Log.w("ResFiK1", "CARD_INVALID_ASPECT=$aspect")
            return null
        }

        if (
            outputWidth > bitmap.width * 3 ||
            outputHeight > bitmap.height * 3
        ) {
            return null
        }

        // --------------------------------------------------
        // YENI KISIM:
        // Kose noktalarini hafif iceri cekiyoruz.
        // Böylece tahta / arka plan daha az gelir.
        // --------------------------------------------------
        val tightened = insetQuad(
            ordered = ordered,
            insetRatio = 0.15  // %3.5 iceri
        )

        outputWidth = maxOf(
            distance(tightened[0], tightened[1]),
            distance(tightened[2], tightened[3])
        ).roundToInt()

        outputHeight = maxOf(
            distance(tightened[1], tightened[2]),
            distance(tightened[3], tightened[0])
        ).roundToInt()

        if (outputWidth < 20 || outputHeight < 10) return null

        val left = floor(
            tightened.minOf { it.x }
        ).toInt().coerceIn(0, bitmap.width - 1)

        val top = floor(
            tightened.minOf { it.y }
        ).toInt().coerceIn(0, bitmap.height - 1)

        val right = ceil(
            tightened.maxOf { it.x }
        ).toInt().coerceIn(left + 1, bitmap.width)

        val bottom = ceil(
            tightened.maxOf { it.y }
        ).toInt().coerceIn(top + 1, bitmap.height)

        val sourceBounds = Rect(left, top, right, bottom)

        val sourcePoints = MatOfPoint2f(*tightened)

        val destinationPoints = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((outputWidth - 1).toDouble(), 0.0),
            Point((outputWidth - 1).toDouble(), (outputHeight - 1).toDouble()),
            Point(0.0, (outputHeight - 1).toDouble())
        )

        val source = Mat()
        val corrected = Mat()
        var transform: Mat? = null

        try {
            Utils.bitmapToMat(bitmap, source)

            transform = Imgproc.getPerspectiveTransform(
                sourcePoints,
                destinationPoints
            )

            Imgproc.warpPerspective(
                source,
                corrected,
                transform,
                Size(outputWidth.toDouble(), outputHeight.toDouble())
            )

            val output = Bitmap.createBitmap(
                outputWidth,
                outputHeight,
                Bitmap.Config.ARGB_8888
            )

            Utils.matToBitmap(corrected, output)

            val angle = Math.toDegrees(
                atan2(
                    tightened[1].y - tightened[0].y,
                    tightened[1].x - tightened[0].x
                )
            )

            Log.d(
                "ResFiK1",
                "CARD_NORMALIZED " +
                        "angle=$angle " +
                        "size=${outputWidth}x${outputHeight} " +
                        "bounds=$sourceBounds"
            )

            return Result(
                bitmap = output,
                angleDegrees = angle,
                sourceBounds = sourceBounds
            )

        } finally {
            transform?.release()
            sourcePoints.release()
            destinationPoints.release()
            source.release()
            corrected.release()
        }
    }

    private fun insetQuad(
        ordered: Array<Point>,
        insetRatio: Double
    ): Array<Point> {
        val centerX = ordered.map { it.x }.average()
        val centerY = ordered.map { it.y }.average()

        val width = maxOf(
            hypot(ordered[0].x - ordered[1].x, ordered[0].y - ordered[1].y),
            hypot(ordered[2].x - ordered[3].x, ordered[2].y - ordered[3].y)
        )

        val height = maxOf(
            hypot(ordered[1].x - ordered[2].x, ordered[1].y - ordered[2].y),
            hypot(ordered[3].x - ordered[0].x, ordered[3].y - ordered[0].y)
        )

        val insetAmount = minOf(width, height) * insetRatio

        return Array(4) { i ->
            val p = ordered[i]
            val vx = centerX - p.x
            val vy = centerY - p.y
            val len = hypot(vx, vy)

            if (len < 1e-6) {
                Point(p.x, p.y)
            } else {
                Point(
                    p.x + vx / len * insetAmount,
                    p.y + vy / len * insetAmount
                )
            }
        }
    }
}