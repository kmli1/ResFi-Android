
package com.resfi.android.bands

import com.resfi.android.colors.ColorClassifier
import com.resfi.android.colors.ColorMatchResult
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.BandAnalyzer
import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.ResistorColor
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * K1'in yatay hizaladigi ROI icindeki bant adaylarini bulur.
 *
 * K2 v4 (deneysel):
 * 1) Dikey govde/arka plan farkiyla govdenin yatay sinirlarini arar.
 * 2) Yalnizca guvenilir bir govde bulunursa dis arka plan adaylarini eler.
 * 3) Govde rengini ROI kenarlarindan degil, govde icinden tahmin eder.
 * 4) Dusuk isikta sinirli parlaklik normalizasyonu uygular.
 *
 * Bant sayisi 4'e zorlanmaz. Renk/kural puani olasilik degildir.
 */
class ProjectionBandAnalyzer(
    private val colorMethod: ColorMethod = ColorMethod.HSV_RULE_BASED,
    private val profileThresholdRatio: Double = 0.35
) : BandAnalyzer {

    private val colorClassifier = ColorClassifier(method = colorMethod)

    private data class BodySpan(
        val start: Int,
        val endExclusive: Int
    )

    override fun analyze(roi: NormalizedRoi): List<BandObservation> {

        val bitmap = roi.bitmap

        if (bitmap.width < 20 || bitmap.height < 16) {
            return emptyList()
        }

        val rgba = Mat()
        val bgr = Mat()
        val blurred = Mat()
        val normalizedBgr = Mat()
        val lab = Mat()

        var centerLab: Mat? = null
        var centerOriginal: Mat? = null
        var centerNormalized: Mat? = null

        try {
            // 1. Bitmap -> OpenCV BGR
            Utils.bitmapToMat(bitmap, rgba)

            Imgproc.cvtColor(
                rgba,
                bgr,
                Imgproc.COLOR_RGBA2BGR
            )

            // 2. Gurultu azaltma
            Imgproc.GaussianBlur(
                bgr,
                blurred,
                Size(5.0, 5.0),
                0.0
            )

            val width = blurred.cols()
            val height = blurred.rows()

            // Merkezi seridi kullan.
            val yStart = (height * 0.25).toInt()

            val yEnd = (height * 0.75)
                .toInt()
                .coerceAtLeast(yStart + 1)

            // 3. Dusuk isik icin sinirli parlaklik duzeltmesi
            val gain = estimateBrightnessGain(
                blurred,
                yStart,
                yEnd
            )

            blurred.convertTo(
                normalizedBgr,
                -1,
                gain
            )

            // 4. Lab renk uzayina gecis
            Imgproc.cvtColor(
                normalizedBgr,
                lab,
                Imgproc.COLOR_BGR2Lab
            )

            centerLab = lab.submat(
                yStart,
                yEnd,
                0,
                width
            )

            centerOriginal = blurred.submat(
                yStart,
                yEnd,
                0,
                width
            )

            centerNormalized = normalizedBgr.submat(
                yStart,
                yEnd,
                0,
                width
            )

            // 5. Sutun bazinda Lab renk profili
            val colLab = Array(width) {
                DoubleArray(3)
            }

            for (x in 0 until width) {

                val column = centerLab.col(x)

                try {
                    val mean = Core.mean(column)

                    colLab[x] = doubleArrayOf(
                        mean.`val`[0],
                        mean.`val`[1],
                        mean.`val`[2]
                    )
                } finally {
                    column.release()
                }
            }

            // 6. Direncin gercek yatay govde sinirlarini ara.
            // Eski 2D tespit kisa govde parcasi donerse tum
            // bandlari kesme: iki-uc renk tek basina govde degildir.
            val bodySpan = detectBodySpan(lab, colLab)
                ?.takeIf { it.endExclusive - it.start >= width * 0.55 }
                ?: detectBodyFromEdgeColors(lab, colLab)

            // 7. Govde rengini tahmin et.
            val substrateLab = estimateSubstrateLab(
                colLab,
                bodySpan
            )

            // 8. Govde rengine gore Lab fark sinyali
            val rawSignal = DoubleArray(width) { x ->

                labDistance(
                    colLab[x],
                    substrateLab
                )
            }

            val smoothSignal = smooth1D(rawSignal)

            val maxPeak = smoothSignal.maxOrNull() ?: 0.0
            if (maxPeak < 9.0) return emptyList()

            // Eski global 0.35*maxPeak esigi, altin gibi zayif
            // bantlari guclu kirmizi/mor varken dusurebiliyordu.
            val threshold = adaptiveBandThreshold(
                smoothSignal, bodySpan, profileThresholdRatio
            )

            val minWidth = max(
                2,
                (width * 0.015).toInt()
            )

            val maxWidth = max(
                minWidth,
                (width * 0.25).toInt()
            )

            val rawIntervals = extractBandIntervals(
                smoothSignal,
                threshold,
                minWidth,
                maxWidth
            )

            // Sadece dis fon olduguna dair hem geometri hem
            // renk kaniti varsa ele; gercek siyah bantlari koru.
            val intervals = rawIntervals.filter { (from, until) ->
                keepInterval(from, until, bodySpan, colLab)
            }

            android.util.Log.d(
                "ResFiK2",
                "width=$width bodySpan=$bodySpan gain=$gain maxPeak=$maxPeak " +
                        "threshold=$threshold raw=$rawIntervals kept=$intervals"
            )

            // Govde baz rengini gercek (parlaklik duzeltilmemis) BGR'de
            // bant disi sutunlardan medyan olarak tahmin et.
            val substrateBgr = estimateSubstrateBgr(
                centerOriginal, colLab, substrateLab, intervals, bodySpan
            )
            val normalizedSubstrateBgr = substrateBgr?.let { bg ->
                DoubleArray(3) { k -> (bg[k] * gain).coerceIn(0.0, 255.0) }
            }

            // 11. Her aday bant icin renk siniflandirmasi
            return intervals.mapIndexed { index, (from, until) ->

                val inset = max(
                    1,
                    (until - from) / 4
                )

                val innerFrom = min(
                    until - 1,
                    from + inset
                )

                val innerUntil = max(
                    innerFrom + 1,
                    until - inset
                )

                // Eski surum bant + krem zemin piksel ortalamasini aliyordu.
                // Lab kontrasti en yuksek merkez sutunlarindan renk ornekle:
                // boylece ince kahverengi ve siyah bantlar zemine karismaz.
                val sampleColumns = (innerFrom until innerUntil)
                    .sortedByDescending { x -> labDistance(colLab[x], substrateLab) }
                    .take(max(2, ((innerUntil - innerFrom) * 0.60).toInt())
                        .coerceAtMost(innerUntil - innerFrom))

                val originalBgr = meanSelectedColumns(centerOriginal, sampleColumns)
                val normalizedBgrSample = meanSelectedColumns(centerNormalized, sampleColumns)

                // Metalik gumus/altinda parcali yansima ve doku bilgisi.
                val textureRegion = centerOriginal.colRange(innerFrom, innerUntil)
                val texture = try {
                    regionColorStdDev(textureRegion)
                } finally {
                    textureRegion.release()
                }

                val originalMatch = colorClassifier.classifyBandBgr(
                    originalBgr[0], originalBgr[1], originalBgr[2],
                    substrateBgr, texture
                )

                val normalizedMatch = colorClassifier.classifyBandBgr(
                    normalizedBgrSample[0],
                    normalizedBgrSample[1],
                    normalizedBgrSample[2],
                    normalizedSubstrateBgr, texture
                )

                // Ham ve parlakligi duzeltilmis renkleri karsilastir.
                val match = selectColorMatch(
                    originalMatch,
                    normalizedMatch,
                    originalBgr,
                    gain
                )

                android.util.Log.d(
                    "ResFiK2",
                    "band=$index x=[$from,$until) " +
                            "original=${originalMatch.candidates} " +
                            "originalScore=${originalMatch.ruleScore} " +
                            "normalized=${normalizedMatch.candidates} " +
                            "normalizedScore=${normalizedMatch.ruleScore} " +
                            "selected=${match.candidates}"
                )


                BandObservation(
                    candidateId = "band_${index}_x$from",
                    xStart = from,
                    xEndExclusive = until,
                    colorCandidates = match.candidates,
                    ruleScore = if (match.candidates.isEmpty()) {
                        0.0
                    } else {
                        (match.ruleScore * 0.8 + 0.2)
                            .coerceIn(0.0, 1.0)
                    }
                )
            }

        } finally {

            // OpenCV native belleklerini her durumda serbest birak.
            centerLab?.release()
            centerOriginal?.release()
            centerNormalized?.release()

            lab.release()
            normalizedBgr.release()
            blurred.release()
            bgr.release()
            rgba.release()
        }
    }

    /** BGR kanal ortalamasi, yalnizca banta ait en guclu sutunlardan. */
    private fun meanSelectedColumns(mat: Mat, xs: List<Int>): DoubleArray {
        if (xs.isEmpty()) return doubleArrayOf(0.0, 0.0, 0.0)
        val sums = DoubleArray(3)
        for (x in xs) {
            val col = mat.col(x)
            try {
                val mean = Core.mean(col)
                for (k in 0..2) sums[k] += mean.`val`[k]
            } finally {
                col.release()
            }
        }
        return DoubleArray(3) { sums[it] / xs.size }
    }

    /**
     * Govde arka planinin orijinal BGR medyani.
     * Yalnizca tahmini zemin Lab renginde olan bant-disi kolonlar kullanilir.
     */
    private fun estimateSubstrateBgr(
        originalCenter: Mat,
        colLab: Array<DoubleArray>,
        substrateLab: DoubleArray,
        bands: List<Pair<Int, Int>>,
        bodySpan: BodySpan?
    ): DoubleArray? {
        val width = colLab.size
        val start = bodySpan?.start ?: (width * 0.05).toInt()
        val end = bodySpan?.endExclusive ?: (width * 0.95).toInt()
        val goodXs = (start until end).filter { x ->
            x in 0 until width &&
                    labDistance(colLab[x], substrateLab) < 13.0 &&
                    bands.none { (a, b) -> x >= a - 3 && x < b + 3 }
        }
        if (goodXs.size < 6) return null
        val stride = max(1, goodXs.size / 80)
        val selected = goodXs.filterIndexed { idx, _ -> idx % stride == 0 }
        val values = Array(3) { mutableListOf<Double>() }
        for (x in selected) {
            val column = originalCenter.col(x)
            try {
                val m = Core.mean(column)
                for (k in 0..2) values[k].add(m.`val`[k])
            } finally {
                column.release()
            }
        }
        return DoubleArray(3) { k ->
            val ordered = values[k].sorted()
            ordered[ordered.size / 2]
        }
    }

    /** BGR kanal standart sapmalarinin ortalamasi; olasilik degildir. */
    private fun regionColorStdDev(region: Mat): Double {
        val mean = MatOfDouble()
        val std = MatOfDouble()
        return try {
            Core.meanStdDev(region, mean, std)
            val values = std.toArray()
            if (values.size < 3) 0.0 else (values[0] + values[1] + values[2]) / 3.0
        } finally {
            mean.release()
            std.release()
        }
    }

    /**
     * Merkezi goruntunun parlakligina gore,
     * en fazla 2.2 kat aydinlatma uygula.
     */
    private fun estimateBrightnessGain(
        bgr: Mat,
        yStart: Int,
        yEnd: Int
    ): Double {

        val width = bgr.cols()

        val from = (width * 0.2).toInt()

        val until = max(
            from + 1,
            (width * 0.8).toInt()
        )

        val sample = bgr.submat(
            yStart,
            yEnd,
            from,
            until
        )

        val mean = try {
            Core.mean(sample)
        } finally {
            sample.release()
        }

        val brightness = max(
            mean.`val`[0],
            max(mean.`val`[1], mean.`val`[2])
        )

        return (
                175.0 / brightness.coerceAtLeast(45.0)
                ).coerceIn(1.0, 2.2)
    }

    /**
     * Direncin orta seridi ile ust/alt arka plani
     * arasindaki renk farkindan govde siniri bulur.
     */
    private fun detectBodySpan(
        lab: Mat,
        colLab: Array<DoubleArray>
    ): BodySpan? {

        val width = lab.cols()
        val height = lab.rows()

        if (width < 40 || height < 20) {
            return null
        }

        val topY = (height * 0.10)
            .toInt()
            .coerceIn(0, height - 1)

        val bottomY = (height * 0.90)
            .toInt()
            .coerceIn(0, height - 1)

        // Her sutunda govde varligina dair renk kaniti.
        val evidence = DoubleArray(width) { x ->

            val upper = lab.get(topY, x)
                ?: return@DoubleArray 0.0

            val lower = lab.get(bottomY, x)
                ?: return@DoubleArray 0.0

            min(
                labDistance(colLab[x], upper),
                labDistance(colLab[x], lower)
            )
        }

        val smooth = movingAverage(
            evidence,
            radius = 3
        )

        val sorted = smooth.sorted()

        val low = sorted[
            (width * 0.04)
                .toInt()
                .coerceIn(0, width - 1)
        ]

        val high = sorted[
            (width * 0.70)
                .toInt()
                .coerceIn(0, width - 1)
        ]

        // Yeterli govde/arka plan farki yoksa
        // sinir tespiti yapma.
        if (high < 18.0 || high - low < 12.0) {
            return null
        }

        val threshold = max(
            12.0,
            low + 0.35 * (high - low)
        )

        val foreground = BooleanArray(width) {
            smooth[it] > threshold
        }

        // Sari arka plan uzerindeki sari bant gibi
        // gecici bosluklar govdeyi bolmesin.
        fillSmallGaps(
            foreground,
            max(4, (width * 0.12).toInt())
        )

        var bestFrom = 0
        var bestUntil = 0
        var x = 0

        // En uzun butunlesik govde araligini bul.
        while (x < width) {

            if (!foreground[x]) {
                x++
                continue
            }

            val from = x

            while (x < width && foreground[x]) {
                x++
            }

            if (x - from > bestUntil - bestFrom) {
                bestFrom = from
                bestUntil = x
            }
        }

        val spanWidth = bestUntil - bestFrom

        val minOutside = max(
            4,
            (width * 0.008).toInt()
        )

        if (spanWidth < width * 0.40) {
            return null
        }

        // Yalnizca renk bantlarini govde sanmayalim.
        val supportedColumns = (bestFrom until bestUntil)
            .count { smooth[it] > threshold }

        if (supportedColumns < spanWidth * 0.55) {
            return null
        }

        // Iki dis kenarda da arka plan gorunmeli.
        if (
            bestFrom < minOutside ||
            width - bestUntil < minOutside
        ) {
            return null
        }

        // Secilen govde merkezden gecmeli.
        if (width / 2 !in bestFrom until bestUntil) {
            return null
        }

        return BodySpan(
            start = bestFrom,
            endExclusive = bestUntil
        )
    }

    /**
     * Govde boyunca bulunan kisa bosluklari kapatir.
     */
    private fun fillSmallGaps(
        mask: BooleanArray,
        maxGap: Int
    ) {

        var x = 0

        while (x < mask.size) {

            if (mask[x]) {
                x++
                continue
            }

            val from = x

            while (x < mask.size && !mask[x]) {
                x++
            }

            // Sadece iki govde bolgesi arasindaki boslugu kapat.
            if (
                from > 0 &&
                x < mask.size &&
                x - from <= maxGap
            ) {

                for (i in from until x) {
                    mask[i] = true
                }
            }
        }
    }

    /**
     * Govde renginin medyan Lab degerini hesapla.
     */
    private fun estimateSubstrateLab(
        columns: Array<DoubleArray>,
        span: BodySpan?
    ): DoubleArray {

        val width = columns.size

        val start: Int
        val until: Int

        if (span != null && span.endExclusive - span.start >= width * 0.60) {

            val inset = max(
                2,
                (span.endExclusive - span.start) / 15
            )

            start = span.start + inset
            until = span.endExclusive - inset

        } else {

            start = (width * 0.15).toInt()

            until = (width * 0.85)
                .toInt()
                .coerceAtLeast(start + 1)
        }

        return DoubleArray(3) { channel ->

            val values = (start until until)
                .map { columns[it][channel] }
                .sorted()

            val mid = values.size / 2

            if (values.size % 2 == 0) {
                (values[mid - 1] + values[mid]) / 2.0
            } else {
                values[mid]
            }
        }
    }

    /**
     * Ham renk ile aydinlatilmis rengi karsilastir.
     * Gercek koyu renkleri korumaya calis.
     */
    private fun selectColorMatch(
        original: ColorMatchResult,
        normalized: ColorMatchResult,
        originalBgr: DoubleArray,
        gain: Double
    ): ColorMatchResult {
        if (gain < 1.05 || normalized.candidates.isEmpty()) return original
        if (original.candidates.isEmpty()) return normalized

        val bright = originalBgr.take(3).maxOrNull() ?: 0.0
        val dark = originalBgr.take(3).minOrNull() ?: 0.0
        if (ResistorColor.BLACK in original.candidates && bright - dark < 14.0) {
            return original
        }

        // Parlaklik kazanci iyi bir orijinal kahverengiyi turuncuya,
        // yansimayi ise beyaza itebiliyor. Bu kesin renkleri koru.
        val stableColors = setOf(
            ResistorColor.BROWN, ResistorColor.BLACK,
            ResistorColor.GOLD, ResistorColor.SILVER
        )
        if (original.candidates.size == 1 &&
            original.candidates.first() in stableColors &&
            original.ruleScore >= 0.78
        ) return original

        val shared = original.candidates.intersect(normalized.candidates)
        if (shared.isNotEmpty()) {
            return if (normalized.ruleScore > original.ruleScore + 0.10) {
                normalized
            } else original
        }

        // Dusuk isikta normalize edilen renk baska bir renge donustuyse
        // tek bir yanlis karar yerine ihtimalleri birlikte bildir.
        return ColorMatchResult(
            original.candidates + normalized.candidates,
            min(original.ruleScore, normalized.ruleScore) * 0.75
        )
    }

    /**
     * Agirlikli Lab renk uzakligi.
     */
    private fun labDistance(
        a: DoubleArray,
        b: DoubleArray
    ): Double {

        val dL = (a[0] - b[0]) * 0.6
        val da = (a[1] - b[1]) * 1.2
        val db = (a[2] - b[2]) * 1.2

        return sqrt(
            dL * dL +
                    da * da +
                    db * db
        )
    }

    private fun detectBodyFromEdgeColors(
        lab: Mat,
        columns: Array<DoubleArray>
    ): BodySpan? {
        val width = columns.size
        val height = lab.rows()
        val topY = (height * 0.10).toInt().coerceIn(0, height - 1)
        val bottomY = (height * 0.90).toInt().coerceIn(0, height - 1)
        val n = max(4, (width * 0.025).toInt()).coerceAtMost(width / 5)
        val left = medianLab(columns, 0, n)
        val right = medianLab(columns, width - n, width)
        val center = medianLab(
            columns,
            (width * 0.22).toInt(),
            (width * 0.78).toInt().coerceAtLeast(1)
        )
        val dl = labDistance(left, center)
        val dr = labDistance(right, center)
        if (dl < 26.0 || dr < 26.0) return null

        // Dis kenar sutunlari gercekten ust/alt arka plana benzemeli.
        // Govdenin icindeki siyah bandi arka plan sanmamaya yardim eder.
        fun edgeMatchesSurrounding(x: Int, reference: DoubleArray): Boolean {
            val upper = lab.get(topY, x) ?: return false
            val lower = lab.get(bottomY, x) ?: return false
            return labDistance(upper, reference) < 22.0 &&
                    labDistance(lower, reference) < 22.0
        }
        if (!edgeMatchesSurrounding(n / 2, left) ||
            !edgeMatchesSurrounding(width - 1 - n / 2, right)
        ) return null

        val required = 3
        val leftThreshold = max(16.0, dl * 0.38)
        val rightThreshold = max(16.0, dr * 0.38)
        var from = -1
        var until = -1
        for (x in n until (width * 0.40).toInt()) {
            if ((x until x + required).all {
                    labDistance(columns[it], left) > leftThreshold
                }) { from = x; break }
        }
        for (x in width - n - required downTo (width * 0.60).toInt()) {
            if ((x until x + required).all {
                    labDistance(columns[it], right) > rightThreshold
                }) { until = x + required; break }
        }
        if (from < 0 || until <= from) return null
        val minOutside = max(4, (width * 0.008).toInt())
        if (from < minOutside || width - until < minOutside ||
            until - from < width * 0.48 || width / 2 !in from until until
        ) return null
        return BodySpan(from, until)
    }

    /** Govde disinda kalan, dis fon rengine benzeyen adayi ayikla. */
    private fun keepInterval(
        from: Int,
        until: Int,
        body: BodySpan?,
        columns: Array<DoubleArray>
    ): Boolean {
        if (body == null) return true
        val overlap = max(0, min(until, body.endExclusive) - max(from, body.start))
        if (overlap >= (until - from) * 0.45) return true
        val n = max(4, (columns.size * 0.025).toInt())
        val leftSide = (from + until) / 2 < body.start
        val rightSide = (from + until) / 2 >= body.endExclusive
        if (!leftSide && !rightSide) return true

        val reference = if (leftSide) {
            medianLab(columns, 0, n)
        } else {
            medianLab(columns, columns.size - n, columns.size)
        }
        val candidateColor = medianLab(columns, from, until)
        // Aday dis fonla ayni degilse kesilmis gercek bant olabilir:
        // belirsizligi koru, otomatik olarak silme.
        return labDistance(candidateColor, reference) > 20.0
    }

    private fun medianLab(
        columns: Array<DoubleArray>,
        from: Int,
        until: Int
    ): DoubleArray {
        val first = from.coerceIn(0, columns.size - 1)
        val last = until.coerceIn(first + 1, columns.size)
        return DoubleArray(3) { channel ->
            val values = (first until last).map { columns[it][channel] }.sorted()
            val mid = values.size / 2
            if (values.size % 2 == 0) (values[mid - 1] + values[mid]) * 0.5
            else values[mid]
        }
    }

    private fun percentile(values: DoubleArray, p: Double): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        return sorted[(p.coerceIn(0.0, 1.0) * (sorted.size - 1)).toInt()]
    }

    private fun adaptiveBandThreshold(
        signal: DoubleArray,
        body: BodySpan?,
        ratio: Double
    ): Double {
        val width = signal.size
        val from = if (body != null) body.start else (width * 0.15).toInt()
        val until = if (body != null) body.endExclusive else (width * 0.85).toInt()
        val core = signal.copyOfRange(from, until)
        val base = percentile(core, 0.20)
        val strong = percentile(core, 0.90)
        // Eski algoritmadaki maksimum tepeye gore esik,
        // zayif altin/sari bantlari kacirabiliyordu.
        val effectiveRatio = (ratio * 0.45).coerceIn(0.12, 0.24)
        return max(9.0, base + max(6.0, (strong - base) * effectiveRatio))
    }

    /**
     * Hareketli ortalama ile profil yumusatma.
     */
    private fun movingAverage(
        signal: DoubleArray,
        radius: Int
    ): DoubleArray {

        val out = DoubleArray(signal.size)
        val prefix = DoubleArray(signal.size + 1)

        for (i in signal.indices) {
            prefix[i + 1] = prefix[i] + signal[i]
        }

        for (i in signal.indices) {

            val left = max(0, i - radius)
            val right = min(signal.size, i + radius + 1)

            out[i] = (
                    prefix[right] - prefix[left]
                    ) / (right - left)
        }

        return out
    }

    /**
     * 3 nokta yumusatma filtresi.
     */
    private fun smooth1D(
        signal: DoubleArray
    ): DoubleArray {

        if (signal.size < 3) {
            return signal.copyOf()
        }

        val out = DoubleArray(signal.size)

        out[0] = signal[0]

        for (i in 1 until signal.size - 1) {

            out[i] = (
                    signal[i - 1] +
                            2.0 * signal[i] +
                            signal[i + 1]
                    ) / 4.0
        }

        out[signal.size - 1] = signal.last()

        return out
    }

    /**
     * Esik uzerindeki bant araliklarini bul.
     * Araliklar [baslangic, bitis) bicimindedir.
     */
    private fun extractBandIntervals(
        signal: DoubleArray,
        threshold: Double,
        minWidth: Int,
        maxWidth: Int
    ): List<Pair<Int, Int>> {

        val result = mutableListOf<Pair<Int, Int>>()

        var from = -1

        for (x in signal.indices) {

            if (
                signal[x] >= threshold &&
                from == -1
            ) {
                from = x
            }

            if (
                signal[x] < threshold &&
                from >= 0
            ) {

                if (x - from in minWidth..maxWidth) {
                    result.add(from to x)
                }

                from = -1
            }
        }

        if (
            from >= 0 &&
            signal.size - from in minWidth..maxWidth
        ) {
            result.add(from to signal.size)
        }

        return result
    }
}

