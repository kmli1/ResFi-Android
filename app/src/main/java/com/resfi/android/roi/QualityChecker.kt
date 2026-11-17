
package com.resfi.android.roi

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.imgproc.Imgproc

class QualityChecker {

    fun measure(bitmap: Bitmap): QualityMetrics {

        require(bitmap.width > 0 && bitmap.height > 0)

        val rgba = Mat()
        val gray = Mat()
        val laplacian = Mat()
        val mean = MatOfDouble()
        val stdDev = MatOfDouble()
        val darkMask = Mat()
        val brightMask = Mat()

        try {
            // Bitmap görüntüsünü OpenCV Mat biçimine çevir.
            val safeBitmap = bitmap.copy(
                Bitmap.Config.ARGB_8888, false
            ) ?: error("Bitmap conversion failed")

            try {
                Utils.bitmapToMat(safeBitmap, rgba)
            } finally {
                safeBitmap.recycle()
            }

            // 1. Görüntüyü gri tona dönüştür.
            Imgproc.cvtColor(
                rgba, gray, Imgproc.COLOR_RGBA2GRAY
            )

            // 2. Laplacian varyansı ile keskinliği ölç.
            Imgproc.Laplacian(
                gray, laplacian, CvType.CV_64F
            )

            Core.meanStdDev(laplacian, mean, stdDev)

            val sigma = stdDev.get(0, 0)[0]
            val blurVariance = sigma * sigma

            // 3. Karanlık pikselleri belirle.
            Imgproc.threshold(
                gray, darkMask,
                50.0, 255.0,
                Imgproc.THRESH_BINARY_INV
            )

            // 4. Çok parlak pikselleri belirle.
            Imgproc.threshold(
                gray, brightMask,
                245.0, 255.0,
                Imgproc.THRESH_BINARY
            )

            val totalPixels =
                gray.rows().toDouble() * gray.cols()

            val darkFraction =
                Core.countNonZero(darkMask) / totalPixels

            val glareFraction =
                Core.countNonZero(brightMask) / totalPixels

            return QualityMetrics(
                blurVariance = blurVariance,
                darkFraction = darkFraction,
                glareFraction = glareFraction
            )

        } finally {
            rgba.release()
            gray.release()
            laplacian.release()
            mean.release()
            stdDev.release()
            darkMask.release()
            brightMask.release()
        }
    }
}
