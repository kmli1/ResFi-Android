
package com.resfi.android.roi

import android.graphics.Bitmap
import android.graphics.Rect
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

class ResistorBodyDetector {

    fun detect(bitmap: Bitmap): Rect? {

        val w = bitmap.width
        val h = bitmap.height

        if (w < 64 || h < 64) return null

        val rgba = Mat()
        val rgb = Mat()
        val lab = Mat()
        val background = Mat()
        val difference = Mat()
        val strength = Mat()
        val mask = Mat()
        val cleaned = Mat()
        val hierarchy = Mat()
        val silhouette = Mat()

        val channels = mutableListOf<Mat>()
        val contours = mutableListOf<MatOfPoint>()

        try {
            // 1. Goruntuyu Lab renk uzayina donustur.
            Utils.bitmapToMat(bitmap, rgba)

            Imgproc.cvtColor(
                rgba, rgb, Imgproc.COLOR_RGBA2RGB
            )

            Imgproc.cvtColor(
                rgb, lab, Imgproc.COLOR_RGB2Lab
            )

            // 2. Dort kosede arka plan orneklemesi.
            val p = (minOf(w, h) / 18)
                .coerceAtLeast(3)

            val patches = listOf(
                intArrayOf(0, p, 0, p),
                intArrayOf(0, p, w - p, w),
                intArrayOf(h - p, h, 0, p),
                intArrayOf(h - p, h, w - p, w)
            )

            val bgValues = DoubleArray(3)

            for (bounds in patches) {
                val patch = lab.submat(
                    bounds[0], bounds[1],
                    bounds[2], bounds[3]
                )

                try {
                    val mean = Core.mean(patch)

                    for (c in 0..2) {
                        bgValues[c] += mean.`val`[c] / 4.0
                    }
                } finally {
                    patch.release()
                }
            }

            // 3. Arka plandan renk farkini hesapla.
            background.create(
                lab.size(), lab.type()
            )

            background.setTo(
                Scalar(
                    bgValues[0],
                    bgValues[1],
                    bgValues[2]
                )
            )

            Core.absdiff(
                lab, background, difference
            )

            Core.split(difference, channels)

            Core.max(
                channels[0],
                channels[1],
                strength
            )

            Core.max(
                strength,
                channels[2],
                strength
            )

            // Acik ve koyu arka planlar icin
            // farkli baslangic esikleri.
            val threshold =
                if (bgValues[0] > 185.0) 20.0
                else 35.0

            Imgproc.threshold(
                strength,
                mask,
                threshold,
                255.0,
                Imgproc.THRESH_BINARY
            )

            // 4. Ince yatay metal uclari ve
            // kucuk gurultuleri azalt.
            fun odd(v: Int): Int {
                val x = v.coerceIn(3, 61)
                return if (x % 2 == 0) x + 1 else x
            }

            val openKernel =
                Imgproc.getStructuringElement(
                    Imgproc.MORPH_RECT,
                    Size(
                        3.0,
                        odd(h / 18).toDouble()
                    )
                )

            val closeKernel =
                Imgproc.getStructuringElement(
                    Imgproc.MORPH_RECT,
                    Size(
                        odd(w / 12).toDouble(),
                        odd(h / 25).toDouble()
                    )
                )

            try {
                Imgproc.morphologyEx(
                    mask, cleaned,
                    Imgproc.MORPH_OPEN,
                    openKernel
                )

                // Govde uzerindeki kopuk renk
                // bolgelerini birlestirmeyi dene.
                Imgproc.morphologyEx(
                    cleaned, cleaned,
                    Imgproc.MORPH_CLOSE,
                    closeKernel
                )
            } finally {
                openKernel.release()
                closeKernel.release()
            }

            // 5. Govde adayi konturlari bul.
            Imgproc.findContours(
                cleaned,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            val imageArea = w.toDouble() * h

            var bestIndex = -1
            var bestScore = 0.0
            var bestBounds: org.opencv.core.Rect? = null

            for (i in contours.indices) {

                val contour = contours[i]
                val area = Imgproc.contourArea(contour)

                if (area < imageArea * 0.02 ||
                    area > imageArea * 0.80
                ) continue

                val bounds =
                    Imgproc.boundingRect(contour)

                // Tek renk bandini govde sanma.
                if (bounds.width < w * 0.22 ||
                    bounds.height < h * 0.09
                ) continue



                val points = MatOfPoint2f(
                    *contour.toArray()
                )

                try {
                    val rotated =
                        Imgproc.minAreaRect(points)

                    val rw = rotated.size.width
                    val rh = rotated.size.height

                    if (rw <= 0.0 || rh <= 0.0) {
                        continue
                    }

                    val ratio =
                        maxOf(rw, rh) /
                                minOf(rw, rh)

                    if (ratio !in 1.5..10.0) {
                        continue
                    }

                    val fill = area / (rw * rh)

                    if (fill !in 0.35..1.10) {
                        continue
                    }

                    val score = area * fill

                    if (score > bestScore) {
                        bestScore = score
                        bestIndex = i
                        bestBounds = bounds
                    }

                } finally {
                    points.release()
                }
            }

            val bounds = bestBounds ?: return null

            // 6. Secilen konturun siluetini olustur.
            silhouette.create(
                h, w, CvType.CV_8UC1
            )
            silhouette.setTo(Scalar(0.0))

            Imgproc.drawContours(
                silhouette,
                contours,
                bestIndex,
                Scalar(255.0),
                -1
            )

            val pixels = ByteArray(w * h)
            silhouette.get(0, 0, pixels)

            // Govdenin dikey olarak yeterince
            // dolu oldugu sutunlari bul.
            // Ince metal uclari disarida birakir.
            val minColumnCount =
                (bounds.height * 0.40)
                    .roundToInt()
                    .coerceAtLeast(4)

            var firstX = -1
            var lastX = -1

            val endX = bounds.x + bounds.width
            val endY = bounds.y + bounds.height

            for (x in bounds.x until endX) {

                var count = 0

                for (y in bounds.y until endY) {

                    val value =
                        pixels[y * w + x].toInt() and 0xFF

                    if (value != 0) count++
                }

                if (count >= minColumnCount) {
                    if (firstX == -1) firstX = x
                    lastX = x
                }
            }

            // Yeterli govde sutunu bulunmazsa
            // aday konturun sinirlarini kullan.
            if (firstX < 0 ||
                lastX - firstX < w * 0.20
            ) {
                return Rect(
                    bounds.x,
                    bounds.y,
                    endX,
                    endY
                )
            }

            // Yuvarlatilmis govde uclarini
            // korumak icin kenar payi ekle.

            val margin = (bounds.height * 0.05)
                .roundToInt()
                .coerceIn(2, 8)

// Govdenin sol ve sag sinirlarini
// daha dar bir kenar payiyla belirle.

// Secilen konturun tum sinirlarini koru.
// firstX / lastX sutun filtresi egik direncin
// gercek govde kisimlarini kesebiliyor.

            val horizontalMargin = (bounds.height * 0.12)
                .roundToInt()
                .coerceIn(3, 20)

            val verticalMargin = (bounds.height * 0.04)
                .roundToInt()
                .coerceIn(2, 8)

            val left = (bounds.x - horizontalMargin)
                .coerceAtLeast(0)

            val right = (endX + horizontalMargin)
                .coerceAtMost(w)

            val top = (bounds.y - verticalMargin)
                .coerceAtLeast(0)

            val bottom = (endY + verticalMargin)
                .coerceAtMost(h)



            android.util.Log.d(
                "ResFiROI",
                "Contour bounds=${bounds.x},${bounds.y}," +
                        "${bounds.width},${bounds.height}; " +
                        "columnRange=$firstX..$lastX; " +
                        "finalROI=[$left,$top,$right,$bottom]"
            )


            return Rect(left, top, right, bottom)


        } finally {
            contours.forEach { it.release() }
            channels.forEach { it.release() }

            rgba.release()
            rgb.release()
            lab.release()
            background.release()
            difference.release()
            strength.release()
            mask.release()
            cleaned.release()
            hierarchy.release()
            silhouette.release()
        }
    }
}
