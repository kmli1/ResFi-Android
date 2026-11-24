
package com.resfi.android.roi

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

class ResistorAxisAligner {

    data class Result(
        val bitmap: Bitmap,
        val angleDegrees: Double,
        val subjectColumns: IntRange
    )

    fun align(bitmap: Bitmap): Result? {

        val w = bitmap.width
        val h = bitmap.height

        if (w < 32 || h < 32) return null

        val rgba = Mat()
        val gray = Mat()
        val blurred = Mat()
        val mask = Mat()
        val cleaned = Mat()
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()
        val rotatedImage = Mat()

        val kernelOpen =
            Imgproc.getStructuringElement(
                Imgproc.MORPH_ELLIPSE,
                Size(3.0, 3.0)
            )

        fun odd(value: Int): Int {
            val v = value.coerceIn(3, 61)
            return if (v % 2 == 0) v + 1 else v
        }

        val kernelClose =
            Imgproc.getStructuringElement(
                Imgproc.MORPH_RECT,
                Size(
                    odd(w / 12).toDouble(),
                    odd(h / 30).toDouble()
                )
            )

        try {
            // 1. OpenCV görüntüsü
            Utils.bitmapToMat(bitmap, rgba)

            Imgproc.cvtColor(
                rgba,
                gray,
                Imgproc.COLOR_RGBA2GRAY
            )

            Imgproc.GaussianBlur(
                gray,
                blurred,
                Size(5.0, 5.0),
                0.0
            )

            // 2. Otsu eşikleme
            Imgproc.threshold(
                blurred,
                mask,
                0.0,
                255.0,
                Imgproc.THRESH_BINARY or
                        Imgproc.THRESH_OTSU
            )

            // 3. Köşe bölgelerinden arka
            // planın açık/koyu olduğunu tahmin et
            val p = (minOf(w, h) / 16)
                .coerceAtLeast(2)

            fun cornerMean(x: Int, y: Int): Double {
                val patch = gray.submat(
                    y, y + p,
                    x, x + p
                )

                return try {
                    Core.mean(patch).`val`[0]
                } finally {
                    patch.release()
                }
            }

            val bgBrightness = listOf(
                cornerMean(0, 0),
                cornerMean(w - p, 0),
                cornerMean(0, h - p),
                cornerMean(w - p, h - p)
            ).average()

            // Açık arka planda koyu nesneleri ara
            if (bgBrightness > 127.0) {
                Core.bitwise_not(mask, mask)
            }

            // 4. Gürültü temizleme
            Imgproc.morphologyEx(
                mask,
                cleaned,
                Imgproc.MORPH_OPEN,
                kernelOpen
            )

            Imgproc.morphologyEx(
                cleaned,
                cleaned,
                Imgproc.MORPH_CLOSE,
                kernelClose
            )

            // 5. Konturlar
            Imgproc.findContours(
                cleaned,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            var bestRect: RotatedRect? = null
            var bestArea = 0.0

            val imageArea = w.toDouble() * h

            for (contour in contours) {

                val area =
                    Imgproc.contourArea(contour)

                if (area < imageArea * 0.07 ||
                    area > imageArea * 0.90
                ) continue

                val points = MatOfPoint2f(
                    *contour.toArray()
                )

                try {
                    val rect =
                        Imgproc.minAreaRect(points)

                    val rw = rect.size.width
                    val rh = rect.size.height

                    if (rw <= 0.0 || rh <= 0.0) {
                        continue
                    }

                    val ratio =
                        maxOf(rw, rh) / minOf(rw, rh)

                    if (ratio !in 1.4..12.0) {
                        continue
                    }

                    if (area > bestArea) {
                        bestArea = area
                        bestRect = rect
                    }

                } finally {
                    points.release()
                }
            }

            val rect = bestRect ?: return null

            // 6. Uzun kenarın açısını hesapla
            val corners = Array(4) { Point() }
            rect.points(corners)

            val edgeIndex = (0..3).maxByOrNull { i ->
                val a = corners[i]
                val b = corners[(i + 1) % 4]

                hypot(
                    b.x - a.x,
                    b.y - a.y
                )
            } ?: return null

            val a = corners[edgeIndex]
            val b = corners[(edgeIndex + 1) % 4]

            var angle = Math.toDegrees(
                atan2(
                    b.y - a.y,
                    b.x - a.x
                )
            )

            while (angle > 90.0) angle -= 180.0
            while (angle <= -90.0) angle += 180.0

            // 7. Görüntüyü döndür.
            // Geniş tuval kullanarak
            // kenarların kesilmesini önle.
            val radians = Math.toRadians(angle)

            val c = abs(cos(radians))
            val s = abs(sin(radians))

            val outW = ceil(w * c + h * s)
                .toInt().coerceAtLeast(2)

            val outH = ceil(w * s + h * c)
                .toInt().coerceAtLeast(2)

            val rotation =
                Imgproc.getRotationMatrix2D(
                    Point(w / 2.0, h / 2.0),
                    angle,
                    1.0
                )

            try {
                rotation.put(
                    0, 2,
                    rotation.get(0, 2)[0] +
                            (outW - w) / 2.0
                )

                rotation.put(
                    1, 2,
                    rotation.get(1, 2)[0] +
                            (outH - h) / 2.0
                )

                Imgproc.warpAffine(
                    rgba,
                    rotatedImage,
                    rotation,
                    Size(
                        outW.toDouble(),
                        outH.toDouble()
                    ),
                    Imgproc.INTER_LINEAR,
                    Core.BORDER_REPLICATE,
                    Scalar(0.0)
                )

                // 8. Döndürülmüş gövdeyi kırp
                val m00 = rotation.get(0, 0)[0]
                val m01 = rotation.get(0, 1)[0]
                val m02 = rotation.get(0, 2)[0]
                val m10 = rotation.get(1, 0)[0]
                val m11 = rotation.get(1, 1)[0]
                val m12 = rotation.get(1, 2)[0]

                val xs = corners.map {
                    m00 * it.x + m01 * it.y + m02
                }

                val ys = corners.map {
                    m10 * it.x + m11 * it.y + m12
                }

                val pad = (minOf(w, h) * 0.04)
                    .roundToInt().coerceAtLeast(3)

                val left = (floor(xs.minOrNull()!!) -
                        pad).toInt().coerceIn(0, outW - 1)

                val top = (floor(ys.minOrNull()!!) -
                        pad).toInt().coerceIn(0, outH - 1)

                val right = (ceil(xs.maxOrNull()!!) +
                        pad).toInt().coerceIn(left + 1, outW)

                val bottom = (ceil(ys.maxOrNull()!!) +
                        pad).toInt().coerceIn(top + 1, outH)

                val cw = right - left
                val ch = bottom - top

                if (cw < 2 || ch < 2) return null

                val crop = rotatedImage.submat(
                    org.opencv.core.Rect(
                        left, top, cw, ch
                    )
                )

                try {
                    val output = Bitmap.createBitmap(
                        cw,
                        ch,
                        Bitmap.Config.ARGB_8888
                    )

                    Utils.matToBitmap(crop, output)

                    return Result(
                        bitmap = output,
                        angleDegrees = angle,
                        subjectColumns = (floor(xs.minOrNull()!!).toInt().coerceIn(left, right - 1) - left)..
                                (ceil(xs.maxOrNull()!!).toInt().coerceIn(left, right - 1) - left)
                    )
                } finally {
                    crop.release()
                }

            } finally {
                rotation.release()
            }

        } finally {
            contours.forEach { it.release() }

            kernelOpen.release()
            kernelClose.release()

            rgba.release()
            gray.release()
            blurred.release()
            mask.release()
            cleaned.release()
            hierarchy.release()
            rotatedImage.release()
        }
    }
}
