package com.resfi.android.roi

import android.graphics.Bitmap
import android.util.Log
import com.resfi.android.contracts.NormalizedRoi
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.RotatedRect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sadece gerçek direnç modunda çağrılacak İSTEĞE BAĞLI ikinci aşama.
 *
 * Mevcut K1 tespitini değiştirmez. Yalnızca gevşek, kareye yakın ROI'de
 * merkezdeki uzun direnç gövdesini bulabilirse yataylaştırır ve daraltır.
 * Başarısız olursa giriş NormalizedRoi nesnesini AYNEN geri verir.
 * Öğrenilmiş model içermez (Lab renk farkı + kontur + minAreaRect).
 *
 * sourceBounds girişteki orijinal tespit kutusudur; bu sınıf orijinal
 * fotoğraf koordinatlarını yeniden hesaplamaz.
 */
class ResistorSmartRoiRefiner {

    companion object {
        private const val TAG = "ResFiSmartROI"
        private const val MAX_ANALYSIS_SIZE = 480.0

        // Tam gövdenin uçlarını ve bantlarını kesmemek için konservatif paylar.
        private const val AXIS_MARGIN = 1.12
        private const val HEIGHT_MARGIN = 1.50
    }

    private data class Candidate(
        val rect: RotatedRect,
        val area: Double
    )

    private data class Refined(
        val bitmap: Bitmap,
        val correctionDegrees: Double
    )

    fun refine(roi: NormalizedRoi): NormalizedRoi {
        val bitmap = roi.bitmap
        if (bitmap.width < 96 || bitmap.height < 96) return roi

        // Eski K1 zaten dar ve yatay bir görüntü verdiğinde hiç dokunma.
        if (bitmap.width.toDouble() / bitmap.height > 2.20) {
            Log.d(TAG, "KEEP_ORIGINAL: already horizontal/tight")
            return roi
        }

        val refined = try {
            refineBitmap(bitmap)
        } catch (error: Exception) {
            Log.w(TAG, "KEEP_ORIGINAL: smart ROI failed", error)
            null
        }

        return if (refined == null) {
            Log.d(TAG, "KEEP_ORIGINAL: no reliable body geometry")
            roi
        } else {
            Log.d(
                TAG,
                "SMART_APPLIED old=${bitmap.width}x${bitmap.height}, " +
                        "new=${refined.bitmap.width}x${refined.bitmap.height}, " +
                        "deltaAngle=${"%.1f".format(refined.correctionDegrees)}"
            )
            roi.copy(
                bitmap = refined.bitmap,
                rotationDegrees =
                    roi.rotationDegrees + refined.correctionDegrees.toFloat()
            )
        }
    }

    private fun refineBitmap(bitmap: Bitmap): Refined? {
        val fullRgba = Mat()
        val fullRgb = Mat()
        val smallRgb = Mat()
        val smallLab = Mat()
        val blurred = Mat()
        val mask = Mat()
        val hierarchy = Mat()
        val rotated = Mat()
        var rotation: Mat? = null

        try {
            Utils.bitmapToMat(bitmap, fullRgba)
            Imgproc.cvtColor(fullRgba, fullRgb, Imgproc.COLOR_RGBA2RGB)

            val scale = min(
                1.0,
                MAX_ANALYSIS_SIZE / max(bitmap.width, bitmap.height).toDouble()
            )
            val sw = max(16, (bitmap.width * scale).roundToInt())
            val sh = max(16, (bitmap.height * scale).roundToInt())
            Imgproc.resize(fullRgb, smallRgb, Size(sw.toDouble(), sh.toDouble()))
            Imgproc.cvtColor(smallRgb, smallLab, Imgproc.COLOR_RGB2Lab)

            val kernel = oddSize(min(sw, sh) * 0.080, 5, 41)
            Imgproc.GaussianBlur(
                smallLab, blurred,
                Size(kernel.toDouble(), kernel.toDouble()), 0.0
            )

            // Görüntünün dört köşesi, çoğunlukla arka plan örneğidir.
            // Merkez gövdenin bu arka plandan renk uzaklığını hesapla.
            val patchSize = max(3, (min(sw, sh) * 0.05).roundToInt())
            val cornerMeans = listOf(
                cornerMean(blurred, 0, 0, patchSize),
                cornerMean(blurred, sw - patchSize, 0, patchSize),
                cornerMean(blurred, 0, sh - patchSize, patchSize),
                cornerMean(blurred, sw - patchSize, sh - patchSize, patchSize)
            )
            val background = DoubleArray(3) { component ->
                cornerMeans.map { it[component] }.sorted().let { (it[1] + it[2]) / 2.0 }
            }

            val pixels = ByteArray(sw * sh * 3)
            blurred.get(0, 0, pixels)
            val distances = IntArray(sw * sh)
            val histogram = IntArray(512)
            var offset = 0
            for (i in distances.indices) {
                val l = (pixels[offset++].toInt() and 255) - background[0]
                val a = (pixels[offset++].toInt() and 255) - background[1]
                val b = (pixels[offset++].toInt() and 255) - background[2]
                val d = sqrt(l * l + a * a + b * b)
                    .roundToInt().coerceIn(0, 511)
                distances[i] = d
                histogram[d]++
            }

            // Sabit parlaklık eşiği yerine görüntüye uyarlanmış eşik.
            val target = (distances.size * 0.87).roundToInt()
            var cumulative = 0
            var percentile = 0
            for (i in histogram.indices) {
                cumulative += histogram[i]
                if (cumulative >= target) {
                    percentile = i
                    break
                }
            }
            val threshold = max(27, percentile)
            val maskBytes = ByteArray(distances.size) { i ->
                if (distances[i] > threshold) 255.toByte() else 0
            }
            mask.create(sh, sw, CvType.CV_8UC1)
            mask.put(0, 0, maskBytes)

            val closeSize = oddSize(min(sw, sh) * 0.085, 5, 41)
            val closeKernel = Imgproc.getStructuringElement(
                Imgproc.MORPH_ELLIPSE, Size(closeSize.toDouble(), closeSize.toDouble())
            )
            val openSize = oddSize(min(sw, sh) * 0.018, 3, 9)
            val openKernel = Imgproc.getStructuringElement(
                Imgproc.MORPH_ELLIPSE, Size(openSize.toDouble(), openSize.toDouble())
            )
            try {
                Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, closeKernel)
                Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, openKernel)
            } finally {
                closeKernel.release()
                openKernel.release()
            }

            val contours = ArrayList<MatOfPoint>()
            val findInput = mask.clone()
            try {
                Imgproc.findContours(
                    findInput, contours, hierarchy,
                    Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE
                )
            } finally {
                findInput.release()
            }

            val candidates = ArrayList<Candidate>()
            try {
                for (contour in contours) {
                    val area = Imgproc.contourArea(contour)
                    val converted = MatOfPoint2f(*contour.toArray())
                    val rect = try {
                        Imgproc.minAreaRect(converted)
                    } finally {
                        converted.release()
                    }
                    val longer = max(rect.size.width, rect.size.height)
                    val shorter = min(rect.size.width, rect.size.height)
                    if (shorter < 4.0) continue
                    val elongation = longer / shorter
                    if (elongation !in 1.70..8.50) continue
                    if (area !in (sw * sh * 0.01)..(sw * sh * 0.52)) continue
                    if (rect.center.x !in (sw * 0.16)..(sw * 0.84)) continue
                    if (rect.center.y !in (sh * 0.16)..(sh * 0.84)) continue
                    if (longer < min(sw, sh) * 0.30) continue
                    candidates.add(Candidate(rect, area))
                }
            } finally {
                contours.forEach { it.release() }
            }

            val best = candidates.maxByOrNull { it.area } ?: return null
            val rect = best.rect
            val longer = max(rect.size.width, rect.size.height) / scale
            val shorter = min(rect.size.width, rect.size.height) / scale
            var axisAngle = rect.angle
            if (rect.size.width < rect.size.height) axisAngle += 90.0
            if (axisAngle > 90.0) axisAngle -= 180.0
            if (axisAngle < -90.0) axisAngle += 180.0

            // Çok küçük açı düzeltmelerinde, görüntü zaten genişse koru.
            if (abs(axisAngle) < 7.0 &&
                bitmap.width > bitmap.height * 1.40
            ) return null

            val angleRad = Math.toRadians(axisAngle)
            val co = abs(cos(angleRad))
            val si = abs(sin(angleRad))
            val newWidth = ceil(bitmap.width * co + bitmap.height * si).toInt()
            val newHeight = ceil(bitmap.height * co + bitmap.width * si).toInt()

            val affine = Imgproc.getRotationMatrix2D(
                Point(bitmap.width / 2.0, bitmap.height / 2.0),
                axisAngle, 1.0
            )
            rotation = affine
            affine.put(
                0, 2,
                affine.get(0, 2)[0] + (newWidth - bitmap.width) / 2.0
            )
            affine.put(
                1, 2,
                affine.get(1, 2)[0] + (newHeight - bitmap.height) / 2.0
            )
            Imgproc.warpAffine(
                fullRgba, rotated, affine,
                Size(newWidth.toDouble(), newHeight.toDouble()),
                Imgproc.INTER_LINEAR,
                Core.BORDER_REPLICATE
            )

            val originCx = rect.center.x / scale
            val originCy = rect.center.y / scale
            val transformedCx = affine.get(0, 0)[0] * originCx +
                    affine.get(0, 1)[0] * originCy + affine.get(0, 2)[0]
            val transformedCy = affine.get(1, 0)[0] * originCx +
                    affine.get(1, 1)[0] * originCy + affine.get(1, 2)[0]

            val targetWidth = (longer * AXIS_MARGIN).roundToInt()
            val targetHeight = (shorter * HEIGHT_MARGIN).roundToInt()
            val left = max(0, (transformedCx - targetWidth / 2.0).roundToInt())
            val top = max(0, (transformedCy - targetHeight / 2.0).roundToInt())
            val right = min(newWidth, left + targetWidth)
            val bottom = min(newHeight, top + targetHeight)
            val cropWidth = right - left
            val cropHeight = bottom - top

            if (cropWidth < targetWidth * 0.85 ||
                cropHeight < targetHeight * 0.85 ||
                cropHeight < 16 || cropWidth < 48 ||
                cropWidth.toDouble() / cropHeight < 1.75 ||
                cropHeight >= bitmap.height * 0.80
            ) return null

            val croppedMat = Mat(rotated, Rect(left, top, cropWidth, cropHeight))
            return try {
                val output = Bitmap.createBitmap(
                    cropWidth, cropHeight, Bitmap.Config.ARGB_8888
                )
                Utils.matToBitmap(croppedMat, output)
                Refined(output, axisAngle)
            } finally {
                croppedMat.release()
            }
        } finally {
            rotation?.release()
            rotated.release()
            hierarchy.release()
            mask.release()
            blurred.release()
            smallLab.release()
            smallRgb.release()
            fullRgb.release()
            fullRgba.release()
        }
    }

    private fun cornerMean(mat: Mat, x: Int, y: Int, size: Int): DoubleArray {
        val patch = Mat(mat, Rect(x, y, size, size))
        return try {
            val mean = Core.mean(patch)
            doubleArrayOf(mean.`val`[0], mean.`val`[1], mean.`val`[2])
        } finally {
            patch.release()
        }
    }

    private fun oddSize(raw: Double, minimum: Int, maximum: Int): Int {
        var value = raw.roundToInt().coerceIn(minimum, maximum)
        if (value % 2 == 0) value = if (value < maximum) value + 1 else value - 1
        return value
    }
}
