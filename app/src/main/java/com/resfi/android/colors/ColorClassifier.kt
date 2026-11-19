package com.resfi.android.colors

import com.resfi.android.contracts.ResistorColor
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

enum class ColorMethod {
    HSV_RULE_BASED,
    LAB_DISTANCE_BASED
}

data class ColorMatchResult(
    val candidates: Set<ResistorColor>,
    val ruleScore: Double
)

/**
 * Klasik görüntü işleme yöntemleriyle (HSV eşikleme ve CIE Lab renk uzayı mesafesi)
 * direnç bant renklerini sınıflandırır. Öğrenilen model (ML/DL/k-NN/SVM) içermez.
 * Native C++ (JNI) bağımlılığı olmadan hem Android cihazda hem JVM birim testlerinde çalışır.
 */
class ColorClassifier(
    private val method: ColorMethod = ColorMethod.HSV_RULE_BASED,
    private val ambiguityThreshold: Double = 0.15
) {

    /**
     * Verilen ortalama BGR değerlerini (0.0..255.0 aralığında) seçili klasik yöntemle sınıflandırır.
     */
    fun classifyBgr(b: Double, g: Double, r: Double): ColorMatchResult {
        return when (method) {
            ColorMethod.HSV_RULE_BASED -> classifyWithHsv(b, g, r)
            ColorMethod.LAB_DISTANCE_BASED -> classifyWithLab(b, g, r)
        }
    }

    /**
     * Yöntem 1: HSV Renk Uzayı Kural Tabanlı Sınıflandırma
     * OpenCV uyumlu ölçekler: H [0..179], S [0..255], V [0..255]
     */

    private fun classifyWithHsv(
        b: Double,
        g: Double,
        r: Double
    ): ColorMatchResult {

        val (h, s, v) = bgrToOpenCvHsv(b, g, r)

        val scores = mutableMapOf<ResistorColor, Double>()

        // Akromatik renkler
        if (v < 48.0 && s < 72.0) {
            scores[ResistorColor.BLACK] =
                (1.0 - v / 58.0).coerceIn(0.35, 1.0)
        }

        if (s < 45.0) {

            if (v in 48.0..185.0) {
                scores[ResistorColor.GRAY] =
                    (1.0 - s / 45.0) * 0.85
            }

            if (v > 185.0) {
                scores[ResistorColor.WHITE] =
                    ((v - 185.0) / 70.0)
                        .coerceIn(0.5, 1.0)
            }

            if (v in 140.0..210.0) {
                scores[ResistorColor.SILVER] =
                    (1.0 - s / 45.0) * 0.70
            }
        }

        // Kromatik renkler
        if (s >= 40.0 && v >= 38.0) {

            val redDist = min(
                abs(h),
                abs(180.0 - h)
            )

            if (redDist <= 10.0) {
                scores[ResistorColor.RED] =
                    (1.0 - redDist / 12.0)
                        .coerceIn(0.3, 1.0)
            }

            if (h in 4.0..20.0 && v < 145.0) {

                val score =
                    (1.0 - abs(h - 11.0) / 10.0) *
                            (1.0 - v / 175.0)

                if (score > 0.25) {
                    scores[ResistorColor.BROWN] =
                        score.coerceIn(0.3, 0.95)
                }
            }

            if (h in 8.0..20.0 && v >= 100.0) {
                scores[ResistorColor.ORANGE] =
                    (1.0 - abs(h - 14.0) / 8.0)
                        .coerceIn(0.3, 1.0)
            }

            // Altin: dusuk isikta tamamen kaybolmasin.
            if (
                h in 16.0..30.0 &&
                s in 38.0..215.0 &&
                v >= 48.0
            ) {

                val hueScore =
                    (1.0 - abs(h - 23.0) / 14.0)
                        .coerceIn(0.0, 1.0)

                val saturationScore =
                    (1.0 - abs(s - 135.0) / 240.0)
                        .coerceIn(0.0, 1.0)

                scores[ResistorColor.GOLD] =
                    (
                            0.33 +
                                    0.33 * hueScore +
                                    0.15 * saturationScore
                            ).coerceIn(0.0, 1.0)
            }

            // Sari: onceki sabit V >= 140 kosulu
            // karanlik fotograflarda cok kisitlayiciydi.
            if (
                h in 21.0..36.0 &&
                s >= 62.0 &&
                v >= 55.0
            ) {

                val hueScore =
                    (1.0 - abs(h - 29.0) / 13.0)
                        .coerceIn(0.0, 1.0)

                val saturationScore =
                    ((s - 55.0) / 180.0)
                        .coerceIn(0.0, 1.0)

                scores[ResistorColor.YELLOW] =
                    (
                            0.35 +
                                    0.42 * hueScore +
                                    0.12 * saturationScore
                            ).coerceIn(0.0, 1.0)
            }

            if (h in 36.0..85.0) {
                scores[ResistorColor.GREEN] =
                    (1.0 - abs(h - 60.0) / 26.0)
                        .coerceIn(0.3, 1.0)
            }

            if (h in 86.0..130.0) {
                scores[ResistorColor.BLUE] =
                    (1.0 - abs(h - 110.0) / 24.0)
                        .coerceIn(0.3, 1.0)
            }

            if (h in 131.0..165.0) {
                scores[ResistorColor.VIOLET] =
                    (1.0 - abs(h - 145.0) / 20.0)
                        .coerceIn(0.3, 1.0)
            }
        }

        return selectCandidates(scores)
    }


    /**
     * Yöntem 2: CIE Lab Renk Uzayı Referans Prototip Mesafesi (Işık değişimlerine daha dayanıklı)
     * OpenCV Lab ölçekleri: L [0..255], a [0..255], b [0..255]
     */
    private fun classifyWithLab(b: Double, g: Double, r: Double): ColorMatchResult {
        val sampleLab = bgrToOpenCvLab(b, g, r)
        val references = mapOf(
            ResistorColor.BLACK to doubleArrayOf(25.0, 128.0, 128.0),
            ResistorColor.BROWN to doubleArrayOf(75.0, 145.0, 150.0),
            ResistorColor.RED to doubleArrayOf(115.0, 185.0, 165.0),
            ResistorColor.ORANGE to doubleArrayOf(160.0, 168.0, 185.0),
            ResistorColor.YELLOW to doubleArrayOf(215.0, 120.0, 200.0),
            ResistorColor.GREEN to doubleArrayOf(135.0, 80.0, 160.0),
            ResistorColor.BLUE to doubleArrayOf(105.0, 135.0, 75.0),
            ResistorColor.VIOLET to doubleArrayOf(95.0, 165.0, 95.0),
            ResistorColor.GRAY to doubleArrayOf(130.0, 128.0, 128.0),
            ResistorColor.WHITE to doubleArrayOf(235.0, 128.0, 128.0),
            ResistorColor.GOLD to doubleArrayOf(175.0, 138.0, 175.0),
            ResistorColor.SILVER to doubleArrayOf(185.0, 128.0, 128.0)
        )

        val scores = mutableMapOf<ResistorColor, Double>()
        for ((color, ref) in references) {

            val lightnessWeight = if (
                color in setOf(
                    ResistorColor.BLACK,
                    ResistorColor.GRAY,
                    ResistorColor.WHITE,
                    ResistorColor.SILVER
                )
            ) {
                0.60
            } else if (sampleLab[0] < 150.0) {
                0.30
            } else {
                0.45
            }

            val dL = (sampleLab[0] - ref[0]) *
                    lightnessWeight

            val da = (sampleLab[1] - ref[1]) * 1.2
            val db = (sampleLab[2] - ref[2]) * 1.2
            val dist = sqrt(dL * dL + da * da + db * db)

            if (dist < 75.0) {
                scores[color] = (1.0 - (dist / 75.0)).coerceIn(0.0, 1.0)
            }
        }

        return selectCandidates(scores)
    }

    private fun bgrToOpenCvHsv(b: Double, g: Double, r: Double): DoubleArray {
        val rf = (r / 255.0).coerceIn(0.0, 1.0)
        val gf = (g / 255.0).coerceIn(0.0, 1.0)
        val bf = (b / 255.0).coerceIn(0.0, 1.0)

        val cMax = max(rf, max(gf, bf))
        val cMin = min(rf, min(gf, bf))
        val delta = cMax - cMin

        val hDeg = when {
            delta == 0.0 -> 0.0
            cMax == rf -> 60.0 * (((gf - bf) / delta) % 6.0)
            cMax == gf -> 60.0 * (((bf - rf) / delta) + 2.0)
            else -> 60.0 * (((rf - gf) / delta) + 4.0)
        }.let { if (it < 0.0) it + 360.0 else it }

        val s = if (cMax == 0.0) 0.0 else (delta / cMax) * 255.0
        val v = cMax * 255.0
        return doubleArrayOf(hDeg / 2.0, s, v)
    }

    private fun bgrToOpenCvLab(b: Double, g: Double, r: Double): DoubleArray {
        fun pivotRgb(n: Double): Double {
            val v = (n / 255.0).coerceIn(0.0, 1.0)
            return if (v > 0.04045) ((v + 0.055) / 1.055).pow(2.4) else v / 12.92
        }
        val lr = pivotRgb(r)
        val lg = pivotRgb(g)
        val lb = pivotRgb(b)

        // sRGB -> XYZ (D65)
        val x = (lr * 0.4124564 + lg * 0.3575761 + lb * 0.1804375) / 0.95047
        val y = (lr * 0.2126729 + lg * 0.7151522 + lb * 0.0721750) / 1.00000
        val z = (lr * 0.0193339 + lg * 0.1191920 + lb * 0.9503041) / 1.08883

        fun pivotXyz(t: Double): Double {
            return if (t > 0.008856) cbrt(t) else (7.787 * t) + (16.0 / 116.0)
        }
        val fx = pivotXyz(x)
        val fy = pivotXyz(y)
        val fz = pivotXyz(z)

        val lStar = (116.0 * fy) - 16.0
        val aStar = 500.0 * (fx - fy)
        val bStar = 200.0 * (fy - fz)

        // OpenCV 8-bit Lab ölçeğine dönüştürme
        return doubleArrayOf(
            (lStar * 255.0 / 100.0).coerceIn(0.0, 255.0),
            (aStar + 128.0).coerceIn(0.0, 255.0),
            (bStar + 128.0).coerceIn(0.0, 255.0)
        )
    }

    private fun selectCandidates(scores: Map<ResistorColor, Double>): ColorMatchResult {
        if (scores.isEmpty()) {
            return ColorMatchResult(emptySet(), 0.0)
        }
        val bestEntry = scores.maxByOrNull { it.value }!!
        val bestScore = bestEntry.value
        val candidates = scores.filter { (bestScore - it.value) <= ambiguityThreshold }.keys
        return ColorMatchResult(candidates, bestScore)
    }
}