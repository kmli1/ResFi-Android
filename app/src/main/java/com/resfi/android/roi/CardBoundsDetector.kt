
package com.resfi.android.roi

import android.graphics.Bitmap
import android.graphics.Rect
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

class CardBoundsDetector {

    private data class Candidate(
        val corners: Array<Point>,
        val score: Double
    )

    // Mevcut MainActivity ve CardRoiExtractor ile uyumlu.
    fun detect(bitmap: Bitmap): Rect? {

        val corners = detectCorners(bitmap) ?: return null

        val left = floor(corners.minOf { it.x })
            .toInt().coerceIn(0, bitmap.width - 1)

        val top = floor(corners.minOf { it.y })
            .toInt().coerceIn(0, bitmap.height - 1)

        val right = ceil(corners.maxOf { it.x })
            .toInt().coerceIn(left + 1, bitmap.width)

        val bottom = ceil(corners.maxOf { it.y })
            .toInt().coerceIn(top + 1, bitmap.height)

        return Rect(left, top, right, bottom)
    }

    // Perspektif modülü için dört döndürülmüş köşe.
    fun detectCorners(bitmap: Bitmap): Array<Point>? {

        if (bitmap.width < 32 || bitmap.height < 32) {
            return null
        }

        val safe = bitmap.copy(
            Bitmap.Config.ARGB_8888, false
        ) ?: return null

        val rgba = Mat()
        val gray = Mat()
        val blurred = Mat()
        val edges = Mat()
        val background = Mat()
        val difference = Mat()
        val foreground = Mat()

        try {
            Utils.bitmapToMat(safe, rgba)

            Imgproc.cvtColor(
                rgba, gray, Imgproc.COLOR_RGBA2GRAY
            )

            Imgproc.GaussianBlur(
                gray, blurred, Size(5.0, 5.0), 0.0
            )

            // Yöntem A: Kenar tespiti
            Imgproc.Canny(
                blurred, edges, 50.0, 140.0
            )

            val smallKernel =
                Imgproc.getStructuringElement(
                    Imgproc.MORPH_RECT,
                    Size(3.0, 3.0)
                )

            try {
                Imgproc.morphologyEx(
                    edges, edges,
                    Imgproc.MORPH_CLOSE,
                    smallKernel
                )
            } finally {
                smallKernel.release()
            }

            // Yöntem B: Köşelerden arka plan tahmini
            val h = gray.rows()
            val w = gray.cols()

            val samples = listOf(
                gray.get(0, 0)[0],
                gray.get(0, w - 1)[0],
                gray.get(h - 1, 0)[0],
                gray.get(h - 1, w - 1)[0]
            ).sorted()

            val backgroundLevel =
                (samples[1] + samples[2]) / 2.0

            background.create(
                gray.size(), gray.type()
            )
            background.setTo(Scalar(backgroundLevel))

            Core.absdiff(
                gray, background, difference
            )

            Imgproc.threshold(
                difference,
                foreground,
                35.0,
                255.0,
                Imgproc.THRESH_BINARY
            )

            // Renk bantlarının oluşturduğu küçük
            // boşlukları morfolojik kapama ile birleştir.
            val size = (
                    minOf(w, h) * 0.08
                    ).roundToInt().coerceIn(3, 61)

            val oddSize =
                if (size % 2 == 0) size + 1 else size

            val kernel =
                Imgproc.getStructuringElement(
                    Imgproc.MORPH_ELLIPSE,
                    Size(
                        oddSize.toDouble(),
                        oddSize.toDouble()
                    )
                )

            try {
                Imgproc.morphologyEx(
                    foreground,
                    foreground,
                    Imgproc.MORPH_CLOSE,
                    kernel
                )
            } finally {
                kernel.release()
            }

            val imageArea = w.toDouble() * h

            val candidates = listOfNotNull(
                findCandidate(edges, imageArea),
                findCandidate(foreground, imageArea)
            )

            return candidates.maxByOrNull {
                it.score
            }?.corners

        } finally {
            rgba.release()
            gray.release()
            blurred.release()
            edges.release()
            background.release()
            difference.release()
            foreground.release()
            safe.recycle()
        }
    }

    private fun findCandidate(
        binary: Mat,
        imageArea: Double
    ): Candidate? {

        val working = binary.clone()
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()

        try {
            Imgproc.findContours(
                working,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            var best: Candidate? = null

            for (contour in contours) {

                val area = Imgproc.contourArea(contour)

                if (area < imageArea * 0.04 ||
                    area > imageArea * 0.90
                ) continue

                val points = MatOfPoint2f(
                    *contour.toArray()
                )

                try {
                    val rect = Imgproc.minAreaRect(points)

                    val width = rect.size.width
                    val height = rect.size.height

                    if (width <= 0.0 || height <= 0.0) {
                        continue
                    }

                    val ratio =
                        maxOf(width, height) /
                                minOf(width, height)

                    if (ratio !in 1.4..8.0) continue

                    val rectangularity =
                        area / (width * height)

                    if (rectangularity < 0.60 ||
                        rectangularity > 1.10
                    ) continue

                    val corners = Array(4) { Point() }
                    rect.points(corners)

                    val score = area * rectangularity

                    if (best == null ||
                        score > best.score
                    ) {
                        best = Candidate(corners, score)
                    }

                } finally {
                    points.release()
                }
            }

            return best

        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            working.release()
        }
    }
}
