package com.resfi.android.bands

import android.graphics.Bitmap
import com.resfi.android.colors.ColorClassifier
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.BandAnalyzer
import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.NormalizedRoi
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Yatay hizalanmış NormalizedRoi üzerinden klasik görüntü işleme yöntemleriyle
 * (Gaussian bulanıklaştırma, Lab renk farkı 1D dikey izdüşüm profili ve adaptif tepe tespiti)
 * direnç/kart renk bantlarını tespit eder.
 */
class ProjectionBandAnalyzer(
    private val colorMethod: ColorMethod = ColorMethod.HSV_RULE_BASED,
    private val profileThresholdRatio: Double = 0.35
) : BandAnalyzer {

    private val colorClassifier = ColorClassifier(method = colorMethod)

    override fun analyze(roi: NormalizedRoi): List<BandObservation> {
        val bitmap = roi.bitmap
        if (bitmap.width < 10 || bitmap.height < 5) return emptyList()

        // 1. Bitmap -> OpenCV BGR Mat dönüşümü
        val rgbaMat = Mat()
        Utils.bitmapToMat(bitmap, rgbaMat)
        val bgrMat = Mat()
        Imgproc.cvtColor(rgbaMat, bgrMat, Imgproc.COLOR_RGBA2BGR)
        rgbaMat.release()

        // 2. Kenar parlamalarını ve gölgeleri dışlamak için dikeyde orta %50 şeridi (merkez eksen) kırp
        val yMargin = (bgrMat.rows() * 0.25).toInt()
        val yEnd = max(yMargin + 1, bgrMat.rows() - yMargin)
        val centerStrip = bgrMat.submat(yMargin, yEnd, 0, bgrMat.cols())

        // 3. Gürültü azaltma (Gaussian Blur) ve CIE Lab dönüşümü
        val blurred = Mat()
        Imgproc.GaussianBlur(centerStrip, blurred, Size(5.0, 5.0), 0.0)
        val labMat = Mat()
        Imgproc.cvtColor(blurred, labMat, Imgproc.COLOR_BGR2Lab)

        // 4. Sütun bazında (x = 0..width-1) ortalama renk profili çıkar
        val width = labMat.cols()
        val colLabMeans = Array(width) { DoubleArray(3) }
        for (x in 0 until width) {
            val col = labMat.col(x)
            val meanScalar = Core.mean(col)
            colLabMeans[x] = doubleArrayOf(meanScalar.`val`[0], meanScalar.`val`[1], meanScalar.`val`[2])
            col.release()
        }

        // 5. Gövde / Kart arka plan rengini kestir (En sol ve en sağ %10 kenar sütunlarının medyanı)
        val bgLab = estimateBackgroundLab(colLabMeans)

        // 6. Her x sütununun arka plandan renk uzaklığını hesapla (1D Sinyal Profili)
        val rawSignal = DoubleArray(width) { x ->
            val dL = (colLabMeans[x][0] - bgLab[0]) * 0.6
            val da = (colLabMeans[x][1] - bgLab[1]) * 1.2
            val db = (colLabMeans[x][2] - bgLab[2]) * 1.2
            sqrt(dL * dL + da * da + db * db)
        }

        // 1D sinyal yumuşatma (3-noktalı hareketli ortalama)
        val smoothSignal = smooth1D(rawSignal)

        // 7. Adaptif eşikleme ile aday bant aralıklarını [xStart, xEndExclusive) bul
        val maxPeak = smoothSignal.maxOrNull() ?: 0.0
        if (maxPeak < 12.0) {
            // Belirgin bir bant kontrastı yok
            releaseMats(bgrMat, centerStrip, blurred, labMat)
            return emptyList()
        }

        val threshold = maxPeak * profileThresholdRatio
        val minBandWidth = max(2, (width * 0.015).toInt())
        val maxBandWidth = (width * 0.25).toInt()

        val intervals = extractBandIntervals(smoothSignal, threshold, minBandWidth, maxBandWidth)

        // 8. Her tespit edilen aralığın merkez piksellerinden rengi sınıflandır ve BandObservation üret
        val observations = mutableListOf<BandObservation>()
        intervals.forEachIndexed { index, (xStart, xEndExclusive) ->
            // Kenar geçiş karışımını (anti-aliasing) önlemek için aralığın iç kısmından örnekle
            val innerStart = min(xEndExclusive - 1, xStart + (xEndExclusive - xStart) / 4)
            val innerEnd = max(innerStart + 1, xEndExclusive - (xEndExclusive - xStart) / 4)

            val bandRegion = blurred.colRange(innerStart, innerEnd)
            val meanBgr: Scalar = Core.mean(bandRegion)
            bandRegion.release()

            val matchResult = colorClassifier.classifyBgr(meanBgr.`val`[0], meanBgr.`val`[1], meanBgr.`val`[2])

            // Geometrik genişlik tutarlılığı ile renk kural skorunu birleştir
            val bandWidth = xEndExclusive - xStart
            val widthScore = if (bandWidth in minBandWidth..maxBandWidth) 1.0 else 0.5
            val combinedRuleScore = (matchResult.ruleScore * 0.8 + widthScore * 0.2).coerceIn(0.0, 1.0)

            observations.add(
                BandObservation(
                    candidateId = "band_${index}_x${xStart}",
                    xStart = xStart,
                    xEndExclusive = xEndExclusive,
                    colorCandidates = matchResult.candidates,
                    ruleScore = combinedRuleScore
                )
            )
        }

        releaseMats(bgrMat, centerStrip, blurred, labMat)
        return observations
    }

    private fun estimateBackgroundLab(colLabMeans: Array<DoubleArray>): DoubleArray {
        val sampleCount = max(2, (colLabMeans.size * 0.10).toInt())
        val borderSamples = mutableListOf<DoubleArray>()
        for (i in 0 until sampleCount) {
            borderSamples.add(colLabMeans[i])
            borderSamples.add(colLabMeans[colLabMeans.size - 1 - i])
        }
        val lMedian = borderSamples.map { it[0] }.sorted()[borderSamples.size / 2]
        val aMedian = borderSamples.map { it[1] }.sorted()[borderSamples.size / 2]
        val bMedian = borderSamples.map { it[2] }.sorted()[borderSamples.size / 2]
        return doubleArrayOf(lMedian, aMedian, bMedian)
    }

    private fun smooth1D(signal: DoubleArray): DoubleArray {
        if (signal.size < 3) return signal.copyOf()
        val out = DoubleArray(signal.size)
        out[0] = signal[0]
        for (i in 1 until signal.size - 1) {
            out[i] = (signal[i - 1] + 2.0 * signal[i] + signal[i + 1]) / 4.0
        }
        out[signal.size - 1] = signal[signal.size - 1]
        return out
    }

    private fun extractBandIntervals(
        signal: DoubleArray,
        threshold: Double,
        minWidth: Int,
        maxWidth: Int
    ): List<Pair<Int, Int>> {
        val intervals = mutableListOf<Pair<Int, Int>>()
        var inBand = false
        var start = 0

        for (x in signal.indices) {
            if (signal[x] >= threshold && !inBand) {
                inBand = true
                start = x
            } else if (signal[x] < threshold && inBand) {
                inBand = false
                val bandWidth = x - start
                if (bandWidth in minWidth..maxWidth) {
                    intervals.add(Pair(start, x))
                }
            }
        }
        if (inBand) {
            val bandWidth = signal.size - start
            if (bandWidth in minWidth..maxWidth) {
                intervals.add(Pair(start, signal.size))
            }
        }
        return intervals
    }

    private fun releaseMats(vararg mats: Mat) {
        mats.forEach { it.release() }
    }
}