package com.resfi.android.roi

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import com.resfi.android.contracts.FrameInput
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.RoiExtractor
import com.resfi.android.contracts.RoiOutcome
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * K1 icin bagimsiz, geri alinabilir tam-kart ROI cikaricisi.
 *
 * Dar bir parca yerine dis kart sinirini arar. HSV beyaz ve krem alanlardan,
 * sonra kenar maskesinden uzun dikdortgen adaylari toplar; geometrik uygunluk
 * ve gercek goruntudeki beyaz destek ile en iyi adayi secer.
 *
 * Bulunan karti dort koseden tek seferde perspektif duzeltip K2'ye verir.
 * Basarisizlikta rastgele bolgeyi onaylamaz: NO_OBJECT dondurur.
 * Yalnizca InputMode.CARD icin MainActivity tarafindan cagrilmalidir.
 */
class CardFullFrameRoiExtractor : RoiExtractor {

    private data class CardCandidate(
        val corners: Array<Point>,
        val score: Double,
        val source: String,
        val aspectRatio: Double
    )

    companion object {
        private const val TAG = "ResFiCardFull"
        private const val MAX_DETECT_SIZE = 960.0
        private const val MIN_ASPECT_RATIO = 1.65
        private const val MAX_ASPECT_RATIO = 16.0
        // Once dis karti tespit edip perspektifi duzeltiriz.
        // Yalnizca son ROI kenarlarindan bu oran kadar kirpariz.
        private const val INNER_TRIM_X = 0.012
        private const val INNER_TRIM_Y = 0.012
    }

    override fun extract(frame: FrameInput): RoiOutcome {
        val bitmap = frame.bitmap
        if (bitmap.width < 80 || bitmap.height < 80) {
            return RoiOutcome.Rejected(RejectReason.NO_OBJECT)
        }

        val sourceRgba = Mat()
        var detectRgba: Mat? = null
        val rgb = Mat()
        val hsv = Mat()
        val gray = Mat()
        val edges = Mat()
        val whiteMask = Mat()
        val warmMask = Mat()
        val smoothMask = Mat()
        val edgeSupportMask = Mat()

        return try {
            Utils.bitmapToMat(bitmap, sourceRgba)
            val ratio = min(
                1.0,
                MAX_DETECT_SIZE / max(bitmap.width, bitmap.height).toDouble()
            )
            val detection = if (ratio < 1.0) {
                val downscaled = Mat()
                Imgproc.resize(
                    sourceRgba, downscaled,
                    Size(bitmap.width * ratio, bitmap.height * ratio),
                    0.0, 0.0, Imgproc.INTER_AREA
                )
                detectRgba = downscaled
                downscaled
            } else {
                sourceRgba
            }

            Imgproc.cvtColor(detection, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
            Imgproc.Canny(gray, edges, 55.0, 140.0)

            // Iki aydinlik seviyesi: dusuk isik testini kaybetmemek icin.
            // Beyaz bolgenin doygunlugu dusuk, parlakligi arka plandan yuksektir.
            // Farklı maske türleri aynı sahneden dörtgen adayları üretir. Seçim ortak puan üzerinden yapılır.
            val candidates = mutableListOf<CardCandidate>()
            for (minValue in listOf(75.0, 125.0)) {
                // Ozellikle acik ahsap zeminlerde S=95 zemini de beyaz
                // sayabiliyor. Daha secici S=50 yolunu da deniyoruz.
                for (maxSaturation in listOf(50.0, 80.0)) {
                    Core.inRange(
                        hsv,
                        Scalar(0.0, 0.0, minValue),
                        Scalar(179.0, maxSaturation, 255.0),
                        whiteMask
                    )

                    for (fraction in listOf(0.018, 0.04, 0.08, 0.12)) {
                        candidates += findCandidates(
                            whiteMask,
                            whiteMask,
                            fraction,
                            "WHITE_V${minValue.toInt()}_S${maxSaturation.toInt()}",
                            edgeCandidate = false
                        )
                    }
                }
            }

            // Krem / bej kartlarin HSV doygunlugu beyaz kartlardan yuksek olabilir.
            // Bu maske yalnizca destekleyici aday uretir; kontur geometrisi,
            // dikdortgensellik ve doluluk kontrolleri degismez.
            // Farkli kernel boyutlari renk seritlerinin maskeyi bolmesini onler.
            for (minValue in listOf(75.0, 125.0)) {
                for (maxSaturation in listOf(80.0, 100.0)) {
                    Core.inRange(
                        hsv,
                        Scalar(8.0, 8.0, minValue),
                        Scalar(42.0, maxSaturation, 255.0),
                        whiteMask
                    )
                    for (fraction in listOf(0.018, 0.04, 0.08, 0.12)) {
                        candidates += findCandidates(
                            whiteMask, whiteMask, fraction,
                            "CREAM_V${minValue.toInt()}_S${maxSaturation.toInt()}",
                            edgeCandidate = false
                        )
                    }
                }
            }

            // Acik sari/krem kartlar ozellikle ahsap uzerinde beyaz
            // esikleriyle parcalanabiliyor. Daha genis sicak-ton maskesini
            // yalnizca ilave aday kaynagi olarak deneriz.
            for (maxSaturation in listOf(130.0, 150.0)) {
                Core.inRange(
                    hsv,
                    Scalar(16.0, 15.0, 110.0),
                    Scalar(44.0, maxSaturation, 255.0),
                    warmMask
                )
                for (fraction in listOf(0.04, 0.08, 0.12)) {
                    candidates += findCandidates(
                        warmMask, warmMask, fraction,
                        "WARM_S${maxSaturation.toInt()}", edgeCandidate = false
                    )
                }
            }

            // Zor durum: acik renkli ahsap kartla cok benzer HSV tonunda.
            // Kart yuzeyi genelde homojen, ahsap dokusu daha degiskendir.
            // Bu farki 7x7 yerel gri-seviye varyansi ile destekleyici aday
            // olarak kullaniyoruz. Bu bir ogrenilmis model degildir.
            for (maxVariance in listOf(9.0, 16.0)) {
                fillSmoothSurfaceMask(gray, hsv, maxVariance, smoothMask)
                for (fraction in listOf(0.08, 0.11)) {
                    candidates += findCandidates(
                        smoothMask, smoothMask, fraction,
                        "SMOOTH_VAR${maxVariance.toInt()}", edgeCandidate = false
                    )
                }
            }

            // Beyaz maskenin parcalandigi durumlar icin dis kenar destegi.
            Core.inRange(
                hsv,
                Scalar(0.0, 0.0, 75.0),
                Scalar(179.0, 50.0, 255.0),
                whiteMask
            )
            // Kenar adaylari yalnizca beyaz destekle sinirli olmasin.
            Core.bitwise_or(whiteMask, warmMask, edgeSupportMask)
            for (fraction in listOf(0.012, 0.028)) {
                candidates += findCandidates(
                    edges,
                    edgeSupportMask,
                    fraction,
                    "EDGES",
                    edgeCandidate = true
                )
            }

            val best = candidates.maxByOrNull { it.score }
            if (best == null) {
                Log.w(TAG, "NO_OBJECT: no full-card quadrilateral")
                RoiOutcome.Rejected(RejectReason.NO_OBJECT)
            } else {
                val fullSizeCorners = best.corners.map {
                    Point(it.x / ratio, it.y / ratio)
                }.toTypedArray()

                // Dört köşeyi kaynak çözünürlüğünde düz bir dikdörtgene eşleştir.
                val aligned = perspectiveWarp(sourceRgba, fullSizeCorners)
                if (aligned == null) {
                    Log.w(TAG, "NO_OBJECT: perspective warp failed")
                    RoiOutcome.Rejected(RejectReason.NO_OBJECT)
                } else {
                    val (normalized, angle) = aligned
                    val bounds = Rect(
                        floor(fullSizeCorners.minOf { it.x }).toInt().coerceIn(0, bitmap.width - 1),
                        floor(fullSizeCorners.minOf { it.y }).toInt().coerceIn(0, bitmap.height - 1),
                        ceil(fullSizeCorners.maxOf { it.x }).toInt().coerceIn(1, bitmap.width),
                        ceil(fullSizeCorners.maxOf { it.y }).toInt().coerceIn(1, bitmap.height)
                    )
                    Log.d(
                        TAG,
                        "CARD_FULL selected=${best.source}, " +
                                "aspect=%.2f, score=%.0f, output=%dx%d, angle=%.1f".format(
                                    best.aspectRatio, best.score,
                                    normalized.width, normalized.height, angle
                                )
                    )
                    RoiOutcome.Found(
                        NormalizedRoi(
                            bitmap = normalized,
                            sourceBounds = bounds,
                            rotationDegrees = angle.toFloat(),
                            frameId = frame.frameId
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Card full-frame detection failed", e)
            RoiOutcome.Rejected(RejectReason.NO_OBJECT)
        } finally {
            sourceRgba.release()
            detectRgba?.release()
            rgb.release()
            hsv.release()
            gray.release()
            edges.release()
            whiteMask.release()
            warmMask.release()
            smoothMask.release()
            edgeSupportMask.release()
        }
    }

    /**
     * Acik ve homojen yuzey maskesi: 7x7 yerel varyans ve parlaklik.
     * Var(X) = E[X^2] - E[X]^2. Degerler gri-seviye 0..255 olceginde.
     * Android/OpenCV Mat'leri kullanilir; ML veya OCR icermez.
     */
    private fun fillSmoothSurfaceMask(
        gray: Mat,
        hsv: Mat,
        maxVariance: Double,
        outputMask: Mat
    ) {
        val floatGray = Mat()
        val mean = Mat()
        val squared = Mat()
        val meanSquared = Mat()
        val variance = Mat()
        val varianceMask = Mat()
        val brightMask = Mat()
        val openKernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_RECT, Size(3.0, 3.0)
        )
        try {
            gray.convertTo(floatGray, CvType.CV_32FC1)
            Imgproc.blur(floatGray, mean, Size(7.0, 7.0))
            Core.multiply(floatGray, floatGray, squared)
            Imgproc.blur(squared, meanSquared, Size(7.0, 7.0))
            Core.multiply(mean, mean, squared)
            Core.subtract(meanSquared, squared, variance)
            Imgproc.threshold(
                variance, varianceMask,
                maxVariance, 255.0, Imgproc.THRESH_BINARY_INV
            )
            varianceMask.convertTo(outputMask, CvType.CV_8UC1)
            Core.inRange(
                hsv, Scalar(0.0, 0.0, 130.0),
                Scalar(179.0, 255.0, 255.0), brightMask
            )
            Core.bitwise_and(outputMask, brightMask, outputMask)
            Imgproc.morphologyEx(
                outputMask, outputMask, Imgproc.MORPH_OPEN, openKernel
            )
        } finally {
            floatGray.release()
            mean.release()
            squared.release()
            meanSquared.release()
            variance.release()
            varianceMask.release()
            brightMask.release()
            openKernel.release()
        }
    }

    private fun findCandidates(
        sourceMask: Mat,
        originalWhiteMask: Mat,
        kernelFraction: Double,
        label: String,
        edgeCandidate: Boolean
    ): List<CardCandidate> {
        val minSide = min(sourceMask.cols(), sourceMask.rows())
        val kernelSize = (minSide * kernelFraction).roundToInt()
            .coerceAtLeast(3).let { if (it % 2 == 0) it + 1 else it }
        val element = Imgproc.getStructuringElement(
            Imgproc.MORPH_ELLIPSE, Size(kernelSize.toDouble(), kernelSize.toDouble())
        )
        val closed = Mat()
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()
        val results = mutableListOf<CardCandidate>()

        try {
            Imgproc.morphologyEx(sourceMask, closed, Imgproc.MORPH_CLOSE, element)
            Imgproc.findContours(
                closed,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            val fullArea = (sourceMask.cols() * sourceMask.rows()).toDouble()
            for (contour in contours) {
                val actualArea = Imgproc.contourArea(contour)
                if (actualArea !in (fullArea * 0.015)..(fullArea * 0.90)) continue

                val pts = MatOfPoint2f(*contour.toArray())
                val rotated = try {
                    Imgproc.minAreaRect(pts)
                } finally {
                    pts.release()
                }

                val longSide = max(rotated.size.width, rotated.size.height)
                val shortSide = min(rotated.size.width, rotated.size.height)
                if (shortSide < 16.0) continue
                val aspect = longSide / shortSide
                if (aspect !in MIN_ASPECT_RATIO..MAX_ASPECT_RATIO) continue

                val rectangleArea = longSide * shortSide
                if (rectangleArea !in (fullArea * 0.015)..(fullArea * 0.90)) continue
                val rectangularity = (actualArea / rectangleArea).coerceIn(0.0, 1.0)
                if (rectangularity < 0.52) continue

                val corners = arrayOf(Point(), Point(), Point(), Point())
                rotated.points(corners)
                val whiteFraction = fractionInsidePolygon(originalWhiteMask, corners)
                if (whiteFraction < 0.18) continue

                // Genis bir parcayi secmek yerine gercek beyaz kart destegini
                // iki kez agirliklandir; dis zemini yutan maskeleri cezalandir.
                val score = rectangleArea * whiteFraction * whiteFraction *
                        rectangularity * (if (edgeCandidate) 0.85 else 1.0)

                results += CardCandidate(corners, score, label, aspect)
            }
        } finally {
            for (contour in contours) contour.release()
            element.release()
            closed.release()
            hierarchy.release()
        }
        return results
    }

    private fun fractionInsidePolygon(whiteMask: Mat, corners: Array<Point>): Double {
        val polygonMask = Mat.zeros(whiteMask.size(), CvType.CV_8UC1)
        val intersection = Mat()
        val polygon = MatOfPoint(*corners)
        return try {
            Imgproc.fillConvexPoly(polygonMask, polygon, Scalar(255.0))
            val total = Core.countNonZero(polygonMask)
            if (total == 0) 0.0 else {
                Core.bitwise_and(whiteMask, polygonMask, intersection)
                Core.countNonZero(intersection).toDouble() / total.toDouble()
            }
        } finally {
            polygon.release()
            polygonMask.release()
            intersection.release()
        }
    }

    private fun perspectiveWarp(
        rgba: Mat,
        detectedCorners: Array<Point>
    ): Pair<Bitmap, Double>? {
        val centerX = detectedCorners.map { it.x }.average()
        val centerY = detectedCorners.map { it.y }.average()
        val circular = detectedCorners.sortedBy {
            atan2(it.y - centerY, it.x - centerX)
        }
        if (circular.size != 4) return null

        val lengths = (0 until 4).map { i ->
            val p = circular[i]
            val q = circular[(i + 1) % 4]
            hypot(q.x - p.x, q.y - p.y)
        }
        val maxSide = lengths.maxOrNull() ?: return null
        val longEdges = (0 until 4).filter { lengths[it] >= 0.90 * maxSide }
        val firstEdge = longEdges.minWithOrNull(
            compareBy<Int> {
                (circular[it].y + circular[(it + 1) % 4].y) / 2.0
            }.thenBy {
                (circular[it].x + circular[(it + 1) % 4].x) / 2.0
            }
        ) ?: return null

        val p = (0 until 4).map { circular[(firstEdge + it) % 4] }
        val width = max(
            hypot(p[1].x - p[0].x, p[1].y - p[0].y),
            hypot(p[2].x - p[3].x, p[2].y - p[3].y)
        ).roundToInt().coerceAtMost(rgba.cols() * 2)
        val height = max(
            hypot(p[2].x - p[1].x, p[2].y - p[1].y),
            hypot(p[3].x - p[0].x, p[3].y - p[0].y)
        ).roundToInt().coerceAtMost(rgba.rows() * 2)
        if (height < 12 || width < 40 || width.toDouble() / height < 1.65) return null

        val from = MatOfPoint2f(*p.toTypedArray())
        val to = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((width - 1).toDouble(), 0.0),
            Point((width - 1).toDouble(), (height - 1).toDouble()),
            Point(0.0, (height - 1).toDouble())
        )
        val homography = Mat()
        val output = Mat()
        return try {
            val computed = Imgproc.getPerspectiveTransform(from, to)
            computed.copyTo(homography)
            computed.release()
            Imgproc.warpPerspective(
                rgba,
                output,
                homography,
                Size(width.toDouble(), height.toDouble()),
                Imgproc.INTER_LINEAR,
                Core.BORDER_CONSTANT,
                Scalar(255.0, 255.0, 255.0, 255.0)
            )
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(output, bitmap)

            // Onemli: kenar kirpma SADECE perspektif duzeltmeden sonra.
            // Buyuk bir kirpma, bantlari yok edebilir ve yanlis tespit
            // edilmis kismi tam karta donusturemez.
            val insetX = (width * INNER_TRIM_X).roundToInt()
            val insetY = (height * INNER_TRIM_Y).roundToInt()
            val trimmed = if (
                width - insetX * 2 >= 40 &&
                height - insetY * 2 >= 12 &&
                (insetX > 0 || insetY > 0)
            ) {
                Bitmap.createBitmap(
                    bitmap,
                    insetX, insetY,
                    width - insetX * 2,
                    height - insetY * 2
                )
            } else bitmap

            val angle = Math.toDegrees(atan2(p[1].y - p[0].y, p[1].x - p[0].x))
            trimmed to angle
        } finally {
            from.release()
            to.release()
            homography.release()
            output.release()
        }
    }
}
