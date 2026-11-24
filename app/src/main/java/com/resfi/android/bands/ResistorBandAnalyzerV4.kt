// ResFi gercek direnc K2: mevcut V4.1 + V5 merkez-Lab yedek analizi.
// Tek Kotlin dosyasi. Kart modu icin ProjectionBandAnalyzer degismez.
package com.resfi.android.bands

import android.graphics.Bitmap
import android.util.Log
import kotlin.math.sqrt
import kotlin.math.min
import org.opencv.imgproc.Imgproc
import org.opencv.core.Mat
import org.opencv.android.Utils
import com.resfi.android.colors.ColorClassifier
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.BandAnalyzer
import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.ResistorColor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * K2: YALNIZCA gercek direnc modu icin alternatif bant analizi (V4).
 *
 * V3'un geometrik olarak guvenilir dort-band sonucunu korur. Eksik/fazla bant durumunda,
 * ayni goruntunun daha dar merkezi yukseklik seridinde ve iki ayri
 * izd usum esiginde ikinci gorus alir. Bant uretmez, rastgele dort secmez.
 *
 * Kart modunda asla cagrilmaz; mevcut ProjectionBandAnalyzer korunur.
 */
class ResistorBandAnalyzerV4(
    private val colorMethod: ColorMethod = ColorMethod.HSV_RULE_BASED
) : BandAnalyzer {

    private data class Proposal(
        val label: String,
        val bands: List<BandObservation>
    )

    internal data class LegacyProposals(
        val reviewed: List<BandObservation>,
        val all: List<BandObservation>,
        val surface: ResistorBandSurface.Hint?
    )

    internal fun propose(roi: NormalizedRoi): LegacyProposals {
        val baseline = analyzeV41(roi)
        var surface: ResistorBandSurface.Hint? = null
        val recovered = ResistorCenterLabFallback(colorMethod).enhance(roi, baseline) { surface = it }
        val verified = ResistorColorEvidenceVerifier(colorMethod).verify(roi, recovered)
        val local = LocalBandCheck(roi.bitmap).review(verified)
        val reviewed = ResistorSurfaceCheck(ColorClassifier(method = colorMethod)).review(roi, local)
        // A count-based review can suggest an interval but cannot veto independent surface evidence.
        val all = (baseline + recovered + local + reviewed).distinctBy { it.xStart to it.xEndExclusive }
        return LegacyProposals(reviewed, all, surface)
    }

    override fun analyze(roi: NormalizedRoi): List<BandObservation> {
        val proposals = propose(roi)
        val image = roi.bitmap
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        val result = ResistorBandSurface(colorMethod).analyze(pixels, image.width, image.height, proposals.all, proposals.surface)
        Log.d(TAG, "SURFACE_VERIFICATION roi=${image.width}x${image.height} " +
                "body=${result.body} legacy=${spans(proposals.reviewed)} " +
                "verified=${spans(result.bands)} method=$colorMethod")
        return result.bands
    }

    private fun analyzeV41(roi: NormalizedRoi): List<BandObservation> {
        val width = roi.bitmap.width
        val height = roi.bitmap.height
        val baseline = ResistorBandAnalyzer(colorMethod).analyze(roi)

        // Calisan 4-band goruntusunu gereksiz yere farkli lastirmiyoruz.
        if (plausibleFour(baseline, width)) {
            Log.d(TAG, "V41_KEEP_V3 validFour=${spans(baseline)}")
            return baseline
        }
        if (width < 100 || height < 40) {
            Log.d(TAG, "V41_KEEP_V3 smallRoi=${width}x$height")
            return baseline
        }

        val proposals = mutableListOf(Proposal("V3", baseline))
        val thresholds = listOf(0.24, 0.40, 0.58)

        // Ayni ROI'de farkli esikler: bitisik koyu bantlari ayirma ve
        // dusuk kontrastli altin gibi bantlari kacirmama amacli.
        for (ratio in thresholds) {
            val found = safeAnalyze(roi, ratio)
            if (found != null) proposals += Proposal("full_$ratio", found)
        }

        // ROI'nin ust/alt kisimlarindaki ahsap, golge ve pinler yerine
        // yalniz orta seritten renk profili elde edilir. Orijinal Bitmap
        // degistirilmez, K3'e aktarilan x koordinatlari ayni kalir.
        val top = (height * 0.20).roundToInt().coerceIn(0, height - 2)
        val bottom = (height * 0.80).roundToInt().coerceIn(top + 2, height)
        val center = cropProposals(roi, 0, top, width, bottom - top, "center")
        proposals += center

        // Ilk onerilerde fazla bant varsa, sadece alternatif olarak
        // dikey + yatay ic bolgeyi deniyoruz. Bu kesim K1 ROI'sine
        // uygulanmaz; yalnizca K2 analizinin gecici ornegidir.
        if (baseline.size > 4) {
            val side = (width * 0.055).roundToInt().coerceAtLeast(2)
            val innerW = width - side * 2
            if (innerW >= 100) {
                proposals += cropProposals(
                    roi, side, top, innerW, bottom - top, "inner"
                )
            }
        }

        // V4'teki esas hata: x=0'dan baslayan genis bir ahsap/kenar
        // alani bazen "4 bant" diye guvenilir kabul ediliyordu.
        // Bu durumda yalnizca gercek direnc K2'de, supheli dis alani
        // gecici analiz goruntusunden dislayip V3'u tekrar deneyelim.
        val orderedBase = baseline.sortedBy { it.xStart }
        val leftSuspect = orderedBase.firstOrNull()?.takeIf { band ->
            isSuspiciousEdgeBand(band, width) &&
                    band.xStart <= max(3, (width * 0.012).roundToInt())
        }
        val rightSuspect = orderedBase.lastOrNull()?.takeIf { band ->
            isSuspiciousEdgeBand(band, width) &&
                    band.xEndExclusive >= width - max(3, (width * 0.012).roundToInt())
        }
        val leftCut = if (leftSuspect != null)
            (leftSuspect.xEndExclusive + max(4, (width * 0.015).roundToInt()))
                .coerceAtMost((width * 0.30).roundToInt())
        else 0
        val rightCut = if (rightSuspect != null)
            (rightSuspect.xStart - max(4, (width * 0.015).roundToInt()))
                .coerceAtLeast((width * 0.70).roundToInt())
        else width
        if (leftCut > 0 || rightCut < width) {
            val cw = rightCut - leftCut
            if (cw >= 100) {
                proposals += cropProposals(roi, leftCut, 0, cw, height, "edge_excluded")
                proposals += cropProposals(
                    roi, leftCut, top, cw, bottom - top, "center_edge_excluded"
                )
            }
        }

        val good = proposals.filter { plausibleFour(it.bands, width) }
        Log.d(TAG, "V41_CHOICES baseline=${spans(baseline)} " +
                proposals.joinToString(" | ") {
                    "${it.label}:${spans(it.bands)}:${"%.2f".format(quality(it.bands, width))}"
                })

        if (good.isEmpty()) {
            // Supheli tam-kenar bantlarini oldugu gibi K3'e iletmek,
            // yanlis bir 4-bant sonucu uretme riski tasir.
            val safe = baseline.filterNot { isSuspiciousEdgeBand(it, width) }
            Log.d(TAG, "V41_DECISION=NO_CONFIRMED_FOUR " +
                    "baseline=${spans(baseline)} safe=${spans(safe)}")
            return safe
        }

        val sorted = good.sortedByDescending { quality(it.bands, width) }
        val best = sorted.first()
        val next = sorted.drop(1).firstOrNull()
        // Tek bir alternatif 4 bant buluyorsa, mevcut algoritmayi
        // degistirmek icin yeterli renk ve geometri delili ariyoruz.
        val minimumQuality = if (baseline.size > 4) 0.74 else 0.77
        val bestScore = quality(best.bands, width)
        val consensus = sorted.count { samePositions(best.bands, it.bands, width) }
        val clearLead = next == null || bestScore - quality(next.bands, width) >= 0.13

        if (bestScore < minimumQuality || (consensus < 2 && !clearLead)) {
            val safe = baseline.filterNot { isSuspiciousEdgeBand(it, width) }
            Log.d(TAG, "V41_DECISION=EVIDENCE_INSUFFICIENT " +
                    "quality=$bestScore consensus=$consensus safe=${spans(safe)}")
            return safe
        }

        Log.d(TAG, "V41_DECISION=ALTERNATIVE source=${best.label} " +
                "quality=$bestScore consensus=$consensus bands=${spans(best.bands)}")
        return best.bands.sortedBy { it.xStart }
    }

    private fun safeAnalyze(roi: NormalizedRoi, ratio: Double): List<BandObservation>? =
        try {
            ProjectionBandAnalyzer(
                colorMethod = colorMethod,
                profileThresholdRatio = ratio
            ).analyze(roi)
        } catch (e: Exception) {
            Log.w(TAG, "V4 alternative K2 failed", e)
            null
        }

    private fun cropProposals(
        roi: NormalizedRoi,
        left: Int,
        top: Int,
        cropW: Int,
        cropH: Int,
        label: String
    ): List<Proposal> {
        if (cropW < 40 || cropH < 20) return emptyList()
        val temporary: Bitmap = Bitmap.createBitmap(roi.bitmap, left, top, cropW, cropH)
        return try {
            val shiftedRoi = roi.copy(bitmap = temporary)
            listOf(0.24, 0.40, 0.58).mapNotNull { ratio ->
                safeAnalyze(shiftedRoi, ratio)?.let { found ->
                    Proposal(
                        "${label}_$ratio",
                        found.map { band ->
                            band.copy(
                                // Tum noktalar orijinal ROI'ye geri tasinir.
                                candidateId = "res_v4_${label}_${ratio}_${band.candidateId}",
                                xStart = band.xStart + left,
                                xEndExclusive = band.xEndExclusive + left
                            )
                        }
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "V4 crop=$label failed", e)
            emptyList()
        } finally {
            // Original ROI bitmap'i degil, gecici goruntuyu temizle.
            temporary.recycle()
        }
    }

    // Bant "goruntu kenari"ndan basliyor ve orantisiz genisse
    // buyuk olasilikla arka plan/nesne siniridir. Gercek, ince bantlar
    // icin burada otomatik renk kararini degistirmiyoruz.
    private fun isSuspiciousEdgeBand(band: BandObservation, width: Int): Boolean {
        val bandWidth = band.xEndExclusive - band.xStart
        val touches = band.xStart <= max(2, (width * 0.010).roundToInt()) ||
                band.xEndExclusive >= width - max(2, (width * 0.010).roundToInt())
        return touches || bandWidth > width * 0.18
    }

    /** Dört bandi garanti eden degil, yalnizca kural tabanli delil kontrolu. */
    private fun plausibleFour(bands: List<BandObservation>, width: Int): Boolean {
        if (bands.size != 4 || width < 20) return false
        val sorted = bands.sortedBy { it.xStart }
        if (sorted.any { isSuspiciousEdgeBand(it, width) }) return false
        if (sorted.any {
                it.xStart < 0 || it.xEndExclusive > width ||
                        it.xEndExclusive - it.xStart < max(2, (width * 0.009).roundToInt()) ||
                        it.xEndExclusive - it.xStart > width * 0.18 ||
                        it.colorCandidates.isEmpty()
            }) return false
        for (i in 0 until 3) {
            val gap = sorted[i + 1].xStart - sorted[i].xEndExclusive
            val minW = minOf(
                sorted[i].xEndExclusive - sorted[i].xStart,
                sorted[i + 1].xEndExclusive - sorted[i + 1].xStart
            ).toDouble()
            if (gap < 0 && minW > 0.0 && -gap / minW > 0.20) return false
            val centerGap = (sorted[i + 1].xStart + sorted[i + 1].xEndExclusive -
                    sorted[i].xStart - sorted[i].xEndExclusive) / 2.0
            if (centerGap < width * 0.025) return false
        }
        // Tolerans adayini en az bir ucta bulmak, sahte ortadaki
        // metalik parlama ile dort-band tamamlamayi engeller.
        val metalOrTolerance = setOf(
            ResistorColor.GOLD, ResistorColor.SILVER,
            ResistorColor.BROWN, ResistorColor.RED
        )
        if (sorted.first().colorCandidates.none { it in metalOrTolerance } &&
            sorted.last().colorCandidates.none { it in metalOrTolerance }) return false
        return true
    }

    private fun quality(bands: List<BandObservation>, width: Int): Double {
        if (!plausibleFour(bands, width)) return -1.0
        val ordered = bands.sortedBy { it.xStart }
        val meanRuleScore = ordered.map { it.ruleScore }.average()
        val definite = ordered.count { it.colorCandidates.size == 1 }
        val span = (ordered.last().xEndExclusive - ordered.first().xStart).toDouble() / width
        val edgePenalty = if (ordered.first().xStart <= 1 ||
            ordered.last().xEndExclusive >= width - 1) 0.14 else 0.0
        return meanRuleScore * 0.84 + definite * 0.035 +
                (if (span in 0.20..0.90) 0.05 else 0.0) - edgePenalty
    }

    private fun samePositions(
        left: List<BandObservation>,
        right: List<BandObservation>,
        width: Int
    ): Boolean {
        if (left.size != 4 || right.size != 4) return false
        val a = left.sortedBy { it.xStart }
        val b = right.sortedBy { it.xStart }
        return (0..3).all { i ->
            val ca = (a[i].xStart + a[i].xEndExclusive) / 2.0
            val cb = (b[i].xStart + b[i].xEndExclusive) / 2.0
            abs(ca - cb) <= max(4.0, width * 0.035)
        }
    }

    private fun spans(b: List<BandObservation>): String =
        b.joinToString(prefix="[", postfix="]") {
            "${it.xStart}-${it.xEndExclusive}:${it.colorCandidates}"
        }

    private companion object {
        const val TAG = "ResFiResistorK2"
    }
}

/** V4.1 sonucunu yalniz supheli durumlarda sinayan dahili Lab profil yolu. */
private class ResistorCenterLabFallback(
    private val colorMethod: ColorMethod = ColorMethod.HSV_RULE_BASED
) {

    private val classifier = ColorClassifier(method = colorMethod)

    fun enhance(roi: NormalizedRoi, baseline: List<BandObservation>, onSurface: (ResistorBandSurface.Hint) -> Unit): List<BandObservation> {
        val width = roi.bitmap.width
        if (isStableFour(baseline, width)) {
            Log.d(TAG, "V5_KEEP_V41 stable=${positions(baseline)}")
            return baseline
        }
        if (width < 90 || roi.bitmap.height < 32) return baseline

        // 2D silhouette-aware fallback is attempted ONLY when current K2 is not stable.
        // It does not change a working four-band result, and does not force four bands.
        val bodyMasked = try {
            detectByBodyMaskProfile(roi, onSurface)
        } catch (e: Exception) {
            Log.w(TAG, "V6_MASK_FAILURE", e)
            emptyList()
        }
        if (bodyMasked.size == 4 &&
            bodyMasked.count { it.colorCandidates.isNotEmpty() } >= 3 &&
            isGeometricallyPlausible(bodyMasked, width)
        ) {
            Log.d(TAG, "V6_DECISION=BODY_MASK bands=${positions(bodyMasked)}")
            return bodyMasked
        }
        Log.d(TAG, "V6_DECISION=FALLBACK found=${positions(bodyMasked)}")

        val alternative = try {
            detectByCenterLabProfile(roi)
        } catch (e: Exception) {
            Log.w(TAG, "V5_PROFILE_FAILURE", e)
            emptyList()
        }
        Log.d(TAG, "V5_COMPARE old=${positions(baseline)} new=${positions(alternative)}")

        // Dört bant varsayimi YOK: dort ayri fiziksel bolge ve en az uc
        // renk adayi icin gercek piksel kaniti olmadan degistirme yapmiyoruz.
        if (alternative.size != 4 ||
            alternative.count { it.colorCandidates.isNotEmpty() } < 3 ||
            !isGeometricallyPlausible(alternative, width)
        ) {
            Log.d(TAG, "V5_DECISION=KEEP_OLD insufficientEvidence")
            return baseline
        }
        Log.d(TAG, "V5_DECISION=CENTER_LAB bands=${positions(alternative)}")
        return alternative
    }

    /**
     * 2D body-mask profile for physical resistors only.
     *
     * For each x, estimate the local table color from top/bottom rows, then locate
     * a vertically substantial region differing from that background. Thin metal
     * legs and wood grains should not produce a substantial vertical component.
     * Only pixels inside the detected body region contribute to the 1D Lab profile.
     *
     * Returns empty on weak evidence so K3 can reject rather than invent a band.
     */
    private fun detectByBodyMaskProfile(roi: NormalizedRoi, onSurface: (ResistorBandSurface.Hint) -> Unit): List<BandObservation> {
        val width = roi.bitmap.width
        val height = roi.bitmap.height
        if (width < 90 || height < 48) return emptyList()

        val rgba = Mat()
        val bgr = Mat()
        val lab = Mat()
        try {
            Utils.bitmapToMat(roi.bitmap, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)

            val labRows = Array(height) { ByteArray(width * 3) }
            val bgrRows = Array(height) { ByteArray(width * 3) }
            for (y in 0 until height) {
                lab.get(y, 0, labRows[y])
                bgr.get(y, 0, bgrRows[y])
            }
            fun byteAt(row: ByteArray, x: Int, c: Int): Double =
                (row[x * 3 + c].toInt() and 0xFF).toDouble()
            fun medianLabAt(x: Int, channel: Int, ys: List<Int>): Double =
                median(ys.map { y -> byteAt(labRows[y], x, channel) })

            val upper = (height * 0.06).roundToInt().coerceAtLeast(0)
            val upperEnd = (height * 0.18).roundToInt().coerceAtMost(height - 1)
            val lower = (height * 0.82).roundToInt().coerceAtMost(height - 1)
            val lowerEnd = (height * 0.94).roundToInt().coerceAtMost(height - 1)
            val backgroundYs = (upper..upperEnd step 2).toList() +
                    (lower..lowerEnd step 2).toList()
            if (backgroundYs.size < 4) return emptyList()
            val background = Array(width) { x ->
                DoubleArray(3) { c -> medianLabAt(x, c, backgroundYs) }
            }

            val yTop = (height * 0.18).roundToInt().coerceIn(0, height - 2)
            val yBottom = (height * 0.82).roundToInt().coerceIn(yTop + 1, height)
            val verticalSpan = IntArray(width)
            val bodyTop = IntArray(width) { -1 }
            val bodyBottom = IntArray(width) { -1 }
            val minVertical = max(6, (height * 0.16).roundToInt())

            for (x in 0 until width) {
                var longestStart = -1
                var longestEnd = -1
                var start = -1
                for (y in yTop..yBottom) {
                    val on = if (y == yBottom) false else {
                        val dl = (byteAt(labRows[y], x, 0) - background[x][0]) * 0.65
                        val da = byteAt(labRows[y], x, 1) - background[x][1]
                        val db = byteAt(labRows[y], x, 2) - background[x][2]
                        sqrt(dl * dl + da * da + db * db) >= 16.5
                    }
                    if (on && start < 0) start = y
                    if (!on && start >= 0) {
                        if (y - start > longestEnd - longestStart) {
                            longestStart = start
                            longestEnd = y
                        }
                        start = -1
                    }
                }
                if (longestStart >= 0 && longestEnd - longestStart >= minVertical &&
                    longestStart < height * 0.56 && longestEnd > height * 0.44
                ) {
                    verticalSpan[x] = longestEnd - longestStart
                    bodyTop[x] = longestStart
                    bodyBottom[x] = longestEnd
                }
            }

            // Join small x gaps in the silhouette without filling the entire ROI.
            val bodyColumns = BooleanArray(width) { verticalSpan[it] >= minVertical }
            bridgeShortGaps(bodyColumns, max(3, (width * 0.027).roundToInt()))
            val spans = mutableListOf<Pair<Int, Int>>()
            var x = 0
            while (x < width) {
                if (!bodyColumns[x]) { x++; continue }
                val from = x
                while (x < width && bodyColumns[x]) x++
                if (x - from >= width * 0.14) spans += from to x
            }
            // The resistor should intersect the central portion of the ROI.
            val span = spans.filter {
                val mid = (it.first + it.second) / 2.0
                kotlin.math.abs(mid - width * 0.5) <= width * 0.30
            }.maxByOrNull { it.second - it.first } ?: run {
                Log.d(TAG, "V6_MASK=NO_BODY width=$width height=$height")
                return emptyList()
            }
            val bodyFrom = span.first
            val bodyUntil = span.second
            val bodyWidth = bodyUntil - bodyFrom

            // Sample the middle of the actual vertical body span at each x.
            // This avoids averaging the surrounding wood or white paper.
            val columnLab = Array(width) { DoubleArray(3) }
            val columnBgr = Array(width) { DoubleArray(3) }
            val texture = DoubleArray(width)
            val sampleValid = BooleanArray(width)
            for (column in bodyFrom until bodyUntil) {
                val a = bodyTop[column]
                val b = bodyBottom[column]
                if (a < 0 || b - a < minVertical) continue
                val fromY = a + (0.22 * (b - a)).roundToInt()
                val untilY = b - (0.22 * (b - a)).roundToInt()
                val ys = (fromY until untilY step 2).toList()
                if (ys.size < 3) continue
                for (c in 0..2) {
                    columnLab[column][c] = median(ys.map { y -> byteAt(labRows[y], column, c) })
                    columnBgr[column][c] = median(ys.map { y -> byteAt(bgrRows[y], column, c) })
                }
                val lights = ys.map { y -> byteAt(labRows[y], column, 0) }
                val avg = lights.average()
                texture[column] = sqrt(lights.map { (it - avg) * (it - avg) }.average())
                sampleValid[column] = true
            }
            val valid = (bodyFrom until bodyUntil).filter { sampleValid[it] }
            if (valid.size < max(24, (bodyWidth * 0.55).roundToInt())) {
                Log.d(TAG, "V6_MASK=SPARSE_BODY valid=${valid.size} body=$bodyFrom-$bodyUntil")
                return emptyList()
            }

            val midLightness = median(valid.map { columnLab[it][0] })
            val referenceColumns = valid.filter { col ->
                val c = columnBgr[col]
                val brightest = max(c[0], max(c[1], c[2]))
                val darkest = min(c[0], min(c[1], c[2]))
                val saturation = if (brightest < 1.0) 0.0
                else 255.0 * (brightest - darkest) / brightest
                columnLab[col][0] >= midLightness - 8.0 &&
                        c[2] >= c[1] * 0.90 && c[1] >= c[0] * 0.90 &&
                        saturation < 150.0 && c[2] > 90.0
            }
            val minReference = max(8, (bodyWidth * 0.08).roundToInt())
            if (referenceColumns.size < minReference) {
                Log.d(TAG, "V6_MASK=NO_SUBSTRATE ref=${referenceColumns.size} required=$minReference")
                return emptyList()
            }
            val referenceLab = DoubleArray(3) { c ->
                median(referenceColumns.map { columnLab[it][c] })
            }
            val referenceBgr = DoubleArray(3) { c ->
                median(referenceColumns.map { columnBgr[it][c] })
            }
            val referenceTexture = median(referenceColumns.map { texture[it] })
            Log.d(TAG, "V6_MASK body=$bodyFrom-$bodyUntil width=$bodyWidth " +
                    "height=$height valid=${valid.size} substrate=${referenceColumns.size}")

            val signal = DoubleArray(width)
            for (column in valid) {
                val v = columnLab[column]
                val dl = (v[0] - referenceLab[0]) * 0.70
                val da = v[1] - referenceLab[1]
                val db = v[2] - referenceLab[2]
                val meanDifference = sqrt(dl * dl + da * da + db * db)
                val textureBonus = (texture[column] - referenceTexture - 6.0)
                    .coerceAtLeast(0.0).coerceAtMost(16.0) * 0.65
                signal[column] = meanDifference + textureBonus
            }
            // Do not allow empty/masked-off columns to create imaginary peaks.
            val smooth = DoubleArray(width)
            for (col in bodyFrom until bodyUntil) {
                var total = 0.0
                var weightTotal = 0.0
                for (dx in -2..2) {
                    val xx = col + dx
                    if (xx in bodyFrom until bodyUntil && sampleValid[xx]) {
                        val weight = 3.0 - kotlin.math.abs(dx)
                        total += signal[xx] * weight
                        weightTotal += weight
                    }
                }
                smooth[col] = if (weightTotal > 0.0) total / weightTotal else 0.0
            }
            val threshold = (percentile(valid.map { smooth[it] }.toDoubleArray(), 0.30) + 8.5)
                .coerceIn(17.5, 31.0)
            val active = BooleanArray(width) { col ->
                col >= bodyFrom && col < bodyUntil && sampleValid[col] && smooth[col] >= threshold
            }
            bridgeShortGaps(active, max(2, (bodyWidth * 0.012).roundToInt()))

            val minBandWidth = max(3, (width * 0.009).roundToInt())
            val maxBandWidth = max(minBandWidth + 2, (bodyWidth * 0.24).roundToInt())
            val bands = mutableListOf<Pair<Int, Int>>()
            x = bodyFrom
            while (x < bodyUntil) {
                if (!active[x]) { x++; continue }
                val from = x
                while (x < bodyUntil && active[x]) x++
                val until = x
                val bandWidth = until - from
                if (bandWidth in minBandWidth..maxBandWidth &&
                    from >= bodyFrom + 2 && until <= bodyUntil - 2 &&
                    smooth.slice(from until until).average() > threshold + 0.8
                ) bands += from to until
            }
            Log.d(TAG, "V6_PROFILE threshold=$threshold bands=" +
                    bands.joinToString { "${it.first}-${it.second}" })
            onSurface(ResistorBandSurface.Hint(bodyFrom until bodyUntil, bodyTop, bodyBottom, bands))
            if (bands.size != 4) return emptyList()

            val found = bands.mapIndexed { index, pair ->
                val from = pair.first
                val until = pair.second
                val innerMargin = max(1, ((until - from) * 0.20).roundToInt())
                val innerFrom = (from + innerMargin).coerceAtMost(until - 1)
                val innerUntil = (until - innerMargin).coerceAtLeast(innerFrom + 1)
                val color = DoubleArray(3) { c ->
                    median((innerFrom until innerUntil).filter { sampleValid[it] }
                        .map { columnBgr[it][c] })
                }
                val stripTexture = median((innerFrom until innerUntil)
                    .filter { sampleValid[it] }.map { texture[it] })
                val classification = classifier.classifyBandBgr(
                    color[0], color[1], color[2], referenceBgr, stripTexture
                )
                val darkWarm = conservativeDarkWarmCandidates(color, referenceBgr)
                val candidates = if (darkWarm.isNotEmpty() &&
                    (classification.candidates.isEmpty() ||
                            classification.candidates == setOf(ResistorColor.BLACK))
                ) darkWarm else classification.candidates
                BandObservation(
                    candidateId = "res_body_mask_${index}_x$from",
                    xStart = from,
                    xEndExclusive = until,
                    colorCandidates = candidates,
                    ruleScore = if (candidates.isEmpty()) 0.0 else classification.ruleScore.coerceIn(0.0, 1.0)
                )
            }
            return found
        } finally {
            lab.release()
            bgr.release()
            rgba.release()
        }
    }

    private fun detectByCenterLabProfile(roi: NormalizedRoi): List<BandObservation> {
        val width = roi.bitmap.width
        val height = roi.bitmap.height
        val rgba = Mat()
        val bgr = Mat()
        val lab = Mat()
        try {
            Utils.bitmapToMat(roi.bitmap, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)

            // K1 ROI disindaki ahsap / gokyuzu / masa yerine, yalnizca
            // direncin merkezinden istatistik al. Egik ROI icin K1 hizalamasi sart.
            val top = (height * 0.37).roundToInt().coerceIn(0, height - 1)
            val bottom = (height * 0.63).roundToInt().coerceIn(top + 1, height)
            val rows = (top until bottom step 2).toList()
            if (rows.size < 3) return emptyList()
            val rowBgr = Array(rows.size) { ByteArray(width * 3) }
            val rowLab = Array(rows.size) { ByteArray(width * 3) }
            for (i in rows.indices) {
                bgr.get(rows[i], 0, rowBgr[i])
                lab.get(rows[i], 0, rowLab[i])
            }

            val columnLab = Array(width) { DoubleArray(3) }
            val columnBgr = Array(width) { DoubleArray(3) }
            for (x in 0 until width) {
                for (channel in 0..2) {
                    val idx = 3 * x + channel
                    columnLab[x][channel] = medianByte(rowLab, idx)
                    columnBgr[x][channel] = medianByte(rowBgr, idx)
                }
            }

            // Yuksek parlaklikli, az/orta doygun krem yuzey piksellerinden
            // substrat medyani; renk bantlari, siyah bolgeler ve
            // yansimadan etkilenme olasiligi azaltildi.
            val referenceIndices = (0 until width).filter { x ->
                val c = columnBgr[x]
                val maxRgb = max(c[0], max(c[1], c[2]))
                val minRgb = min(c[0], min(c[1], c[2]))
                val saturation = if (maxRgb <= 0.0) 0.0
                else (maxRgb - minRgb) * 255.0 / maxRgb
                c[2] > 95.0 && maxRgb > 110.0 && saturation < 135.0
            }
            // Kucuk gercek direnc ROI'lerinde az sayida krem govde sutunu
            // bulunabilir. Ornegin 190 px ROI'de 11 referans sutunu,
            // deneysel olarak en az 10 sutunla sinanmaya uygundur.
            val minimumReferenceCount =
                if (width <= 220) 10 else max(12, width / 16)

            Log.d(
                TAG,
                "V5_REFERENCE_COUNT=${referenceIndices.size} required=$minimumReferenceCount " +
                        "roiWidth=$width"
            )

            if (referenceIndices.size < minimumReferenceCount) {
                Log.d(
                    TAG,
                    "V5_REFERENCE=INSUFFICIENT count=${referenceIndices.size} " +
                            "required=$minimumReferenceCount"
                )
                return emptyList()
            }
            val referenceLab = DoubleArray(3) { channel ->
                median(referenceIndices.map { columnLab[it][channel] })
            }
            val referenceBgr = DoubleArray(3) { channel ->
                median(referenceIndices.map { columnBgr[it][channel] })
            }

            val signal = DoubleArray(width) { x ->
                val d = columnLab[x]
                val dl = (d[0] - referenceLab[0]) * 0.65
                val da = d[1] - referenceLab[1]
                val db = d[2] - referenceLab[2]
                sqrt(dl * dl + da * da + db * db)
            }
            val smooth = DoubleArray(width) { x ->
                // Sabit, kucuk 5 elemanli 1D filtre; sinir tahminini bozmaz.
                val weights = intArrayOf(1, 2, 3, 2, 1)
                var total = 0.0
                for (k in -2..2) {
                    val n = (x + k).coerceIn(0, width - 1)
                    total += signal[n] * weights[k + 2]
                }
                total / 9.0
            }
            val threshold = (percentile(smooth, 0.30) + 9.0).coerceIn(18.0, 26.0)
            val active = BooleanArray(width) { smooth[it] >= threshold }
            bridgeShortGaps(active, max(2, (width * 0.012).roundToInt()))

            val minBandWidth = max(4, (width * 0.022).roundToInt())
            val maxBandWidth = max(minBandWidth + 1, (width * 0.18).roundToInt())
            val edge = max(2, (width * 0.010).roundToInt())
            val intervals = mutableListOf<Pair<Int, Int>>()
            var x = 0
            while (x < width) {
                if (!active[x]) { x++; continue }
                val from = x
                while (x < width && active[x]) x++
                val until = x
                val bandWidth = until - from
                // Tam kenar: fon / govde dis siniri. Genis leke: golge,
                // dar cizgi: yansima veya kontur. Bunlari bant yapmayiz.
                if (bandWidth in minBandWidth..maxBandWidth &&
                    from > edge && until < width - edge &&
                    smooth.slice(from until until).average() >= threshold + 1.0
                ) intervals += from to until
            }
            // Ayni govdede 4 gercek bant genellikle yakin genisliktedir.
            // 5/6 aday varsa, yalnizca medyan bant genisliginden cok daha
            // genis VE ROI'nin %11'ini asan omuz/fon lekesini ayikla.
            // Burada dort bant zorlamasi yok; boyle bir leke bulunmazsa reddet.
            val widthMedian = median(intervals.map { (a, b) -> (b - a).toDouble() })
            val refined = if (intervals.size > 4) {
                intervals.filter { (a, b) ->
                    val bandW = b - a
                    bandW <= widthMedian * 1.65 || bandW <= width * 0.11
                }
            } else intervals
            Log.d(TAG, "V5_PROFILE width=$width threshold=$threshold " +
                    "raw=${intervals.joinToString { "${it.first}-${it.second}" }} " +
                    "filtered=${refined.joinToString { "${it.first}-${it.second}" }}")
            if (refined.size != 4) return emptyList()

            return refined.mapIndexed { index, (from, until) ->
                val inset = max(1, ((until - from) * 0.20).roundToInt())
                val innerFrom = min(until - 1, from + inset)
                val innerUntil = max(innerFrom + 1, until - inset)
                val sample = DoubleArray(3) { c ->
                    median((innerFrom until innerUntil).map { columnBgr[it][c] })
                }
                val texture = estimateTexture(rowBgr, innerFrom, innerUntil)
                val original = classifier.classifyBandBgr(
                    sample[0], sample[1], sample[2], referenceBgr, texture
                )
                val warmCandidates = conservativeDarkWarmCandidates(sample, referenceBgr)
                val candidates = when {
                    // Koyu ama bariz sicak-kirmizimsi bir kahverengiyi "siyah"
                    // diye kesinlestirmiyoruz; gorunen iki rengi secime aciyoruz.
                    warmCandidates.isNotEmpty() &&
                            (original.candidates.isEmpty() ||
                                    original.candidates == setOf(ResistorColor.BLACK)) -> warmCandidates
                    // Koyu altin/kahverengi gorunumunde gercek karar icin
                    // kullanicinin manuel secim hakkini koru.
                    original.candidates == setOf(ResistorColor.BROWN) &&
                            (index == 0 || index == 3) &&
                            isGoldLike(sample, texture) ->
                        setOf(ResistorColor.BROWN, ResistorColor.GOLD)
                    else -> original.candidates
                }
                BandObservation(
                    candidateId = "res_v5_${index}_x$from",
                    xStart = from,
                    xEndExclusive = until,
                    colorCandidates = candidates,
                    ruleScore = if (candidates.isEmpty()) 0.0 else
                        original.ruleScore.coerceIn(0.0, 1.0).coerceAtLeast(0.48)
                )
            }
        } finally {
            lab.release()
            bgr.release()
            rgba.release()
        }
    }

    // Dusuk isikta koyu kahverengi bazen HSV'nin genel esiklerine uymaz.
    // Dogru rengi dayatmak yerine iki aday sunar; kullanici onaylayabilir.
    private fun conservativeDarkWarmCandidates(
        bgr: DoubleArray,
        substrate: DoubleArray
    ): Set<ResistorColor> {
        val b = bgr[0]
        val g = bgr[1]
        val r = bgr[2]
        val maxChannel = max(r, max(g, b))
        val minChannel = min(r, min(g, b))
        if (maxChannel < 35.0 || maxChannel > 170.0 ||
            r < g * 1.35 || g < b * 1.15 ||
            (maxChannel - minChannel) < 28.0 ||
            substrate[2] - r < 22.0
        ) return emptySet()
        return setOf(ResistorColor.BROWN, ResistorColor.ORANGE)
    }

    private fun isGoldLike(bgr: DoubleArray, texture: Double): Boolean {
        val b = bgr[0]
        val g = bgr[1]
        val r = bgr[2]
        if (r < 85.0 || r > 220.0 || texture < 12.0 ||
            r <= g || g <= b || g <= 0.0
        ) return false
        val delta = r - b
        if (delta < 20.0) return false
        val hue = 30.0 * (g - b) / delta // R baskin ise OpenCV H degeri.
        return hue in 15.0..30.0
    }

    private fun isStableFour(bands: List<BandObservation>, width: Int): Boolean {
        if (!isGeometricallyPlausible(bands, width)) return false
        return bands.all { it.colorCandidates.isNotEmpty() }
    }

    private fun isGeometricallyPlausible(bands: List<BandObservation>, width: Int): Boolean {
        if (bands.size != 4 || width < 60) return false
        val ordered = bands.sortedBy { it.xStart }
        val edge = max(2, (width * 0.010).roundToInt())
        for (band in ordered) {
            val w = band.xEndExclusive - band.xStart
            if (w < max(3, (width * 0.009).roundToInt()) || w > width * 0.18 ||
                band.xStart <= edge || band.xEndExclusive >= width - edge
            ) return false
        }
        for (i in 0 until 3) {
            val gap = ordered[i + 1].xStart - ordered[i].xEndExclusive
            if (gap < -width * 0.005) return false
        }
        return true
    }

    private fun bridgeShortGaps(mask: BooleanArray, maxGap: Int) {
        var i = 0
        while (i < mask.size) {
            if (mask[i]) { i++; continue }
            val start = i
            while (i < mask.size && !mask[i]) i++
            if (start > 0 && i < mask.size && i - start <= maxGap) {
                for (x in start until i) mask[x] = true
            }
        }
    }

    private fun medianByte(rows: Array<ByteArray>, offset: Int): Double {
        val values = IntArray(rows.size) { i -> rows[i][offset].toInt() and 0xFF }
        values.sort()
        return if (values.size % 2 == 1) values[values.size / 2].toDouble()
        else (values[values.size / 2 - 1] + values[values.size / 2]) / 2.0
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        return if (sorted.size % 2 == 1) sorted[sorted.size / 2]
        else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) * 0.5
    }

    private fun percentile(values: DoubleArray, fraction: Double): Double {
        if (values.isEmpty()) return 0.0
        val copy = values.copyOf()
        copy.sort()
        val idx = ((copy.size - 1) * fraction).roundToInt().coerceIn(0, copy.lastIndex)
        return copy[idx]
    }

    // Her kanalin uzamsal standart sapmasinin ortalamasi. RGB kanallari
    // arasindaki farki (doygunluk) metalik doku sanmamak icin ayri hesaplanir.
    private fun estimateTexture(rows: Array<ByteArray>, start: Int, end: Int): Double {
        val sums = DoubleArray(3)
        val squares = DoubleArray(3)
        var n = 0
        for (row in rows) {
            for (x in start until end step 2) {
                val offset = x * 3
                for (c in 0..2) {
                    val value = (row[offset + c].toInt() and 0xFF).toDouble()
                    sums[c] += value
                    squares[c] += value * value
                }
                n++
            }
        }
        if (n < 3) return 0.0
        return (0..2).sumOf { c ->
            sqrt(max(0.0, squares[c] / n - (sums[c] / n) * (sums[c] / n)))
        } / 3.0
    }

    private fun positions(bands: List<BandObservation>): String =
        bands.joinToString(prefix = "[", postfix = "]") {
            "${it.xStart}-${it.xEndExclusive}:${it.colorCandidates}"
        }

    private companion object { const val TAG = "ResFiResistorK2" }
}

/**
 * Yalnizca GERCEK DIRENC icin renk kaniti yeniden degerlendirme.
 * Bant konumunu, sayisini ve candidateId'yi DEGISTIRMEZ.
 * Yuksek kanit yoksa eski aday korunur veya kullanici secimi icin belirsiz birakilir.
 * ML / DL / OCR kullanilmaz.
 */
private class ResistorColorEvidenceVerifier(
    private val colorMethod: ColorMethod
) {
    private val classifier = ColorClassifier(method = colorMethod)

    private data class Sample(
        val r: Double,
        val g: Double,
        val b: Double,
        val texture: Double,
        val n: Int
    )

    /**
     * V7.1: aynı renk bandının üç dikey kesitini kontrol eder. Tek bir RGB
     * sezgisi eski sınıflandırmanın üstüne kesin sonuç olarak yazılamaz.
     * Silindirik gövdenin parlama/gölge farklarında manuel seçimi korur.
     * Bant konumları ve sayıları DEĞİŞTİRİLMEZ.
     */
    fun verify(roi: NormalizedRoi, bands: List<BandObservation>): List<BandObservation> {
        val image = roi.bitmap
        if (bands.isEmpty() || image.width < 60 || image.height < 30) return bands
        val substrate = estimateSubstrate(roi, bands)
        val substrateBgr = substrate?.let { doubleArrayOf(it.b, it.g, it.r) }
        return bands.mapIndexed { index, band ->
            val mainSample = measureBand(roi, band) ?: return@mapIndexed band
            val mainClassifier = classifier.classifyBandBgr(
                mainSample.b, mainSample.g, mainSample.r,
                substrateBgr, mainSample.texture
            )
            val mainRule = interpret(mainSample, band, image.width, mainClassifier.candidates)
            val previous = band.colorCandidates

            // Üst/orta/alt şeritlerden ayrı piksel kanıtı. Aynı RGB'den
            // türetilen iki farklı kuralı iki bağımsız ölçüm gibi saymayız.
            val parts = listOf(0.28 to 0.40, 0.43 to 0.56, 0.59 to 0.71)
            val stripSamples = parts.mapNotNull { (from, until) ->
                measureBandAt(roi, band, from, until)
            }
            val stripOpinions = stripSamples.map { sample ->
                val c = classifier.classifyBandBgr(
                    sample.b, sample.g, sample.r, substrateBgr, sample.texture
                ).candidates
                val rule = interpret(sample, band, image.width, c)
                when {
                    // Aynı pigment rengi en az iki FARKLI dikey örnekleme
                    // bölgesinde gözleniyorsa fiziksel süreklilik kanıtıdır.
                    // Sınıflandırıcıyla uyuşmasa bile oy kaydedilir; iki
                    // şerit uzlaşmazsa kesin renk kararı verilmez.
                    rule?.size == 1 -> rule.first()
                    // Metalik sınıf tek örnekte kesin sayılmaz;
                    // ancak birkaç dikey kesitte tekrar görülürse
                    // manuel seçim adayı olarak kullanılabilir.
                    rule == null && c.size == 1 && c.first() in METALLIC -> c.first()
                    else -> null
                }
            }
            val votes = stripOpinions.filterNotNull()
                .groupingBy { it }.eachCount()
            val winner = votes.maxByOrNull { it.value }
            val consensus = if (winner != null && winner.value >= 2)
                winner.key else null
            val sampleChroma = maxOf(mainSample.r, mainSample.g, mainSample.b) -
                    minOf(mainSample.r, mainSample.g, mainSample.b)
            // Referans gövde rengi yoksa yalnız belirgin pigment kromasıyla
            // otomatik yeniden etiketleme yapılabilir; gri/metal daha temkinli.
            val strongPigmentEvidence = substrate != null || sampleChroma >= 25.0

            val finalCandidates = when {
                // Üst/orta/alt kesitler açıkça farklı renk diyorsa tek
                // etiket yazma; uyuşmayan renkleri kullanıcıya göster.
                consensus == null && votes.keys.size >= 2 ->
                    (previous + votes.keys).take(3).toSet()

                // Metalik altın/gümüş yalnızca RGB medyanından doğrulanamaz.
                // Mevcut metalik adayları otomatik olarak başka renge çevirmeyiz.
                previous.size == 1 && previous.first() in METALLIC &&
                        consensus != null && consensus !in previous -> previous + consensus

                // En az 2 ayrı yükseklik şeridinin tutarlı pigment kanıtı.
                consensus != null && consensus !in METALLIC && strongPigmentEvidence ->
                    setOf(consensus)

                consensus != null && consensus !in METALLIC && !strongPigmentEvidence ->
                    (previous + consensus).take(3).toSet()

                // Metalik renkler: yalnızca aday olarak eklenir.
                consensus != null && consensus in METALLIC ->
                    (previous + consensus).take(3).toSet()

                // İki yorum çelişiyorsa kesin kabul yerine manuel seçime aç.
                mainRule?.size == 1 && mainClassifier.candidates.size == 1 &&
                        mainRule != mainClassifier.candidates ->
                    (previous + mainRule + mainClassifier.candidates)
                        .take(3).toSet()

                // Eski renk ve yeni iki yorum tekil ama farklı: düşük güven.
                mainRule?.size == 1 && previous.size == 1 &&
                        mainRule != previous -> (previous + mainRule).take(3).toSet()

                // Altın gibi metalik aday, görünür doku/renk kanıtıyla
                // listede ama kesin değilse kullanıcı seçimine sunulur.
                mainRule != null && mainRule.size > 1 &&
                        mainRule.any { it in METALLIC } && previous.size == 1 &&
                        previous.first() in mainRule ->
                    (previous + mainRule).take(3).toSet()

                // Önceden belirsiz adaylar varsa tek bir ölçümle kesinleştirme.
                else -> previous
            }
            val updated = if (finalCandidates == previous) band else band.copy(
                colorCandidates = finalCandidates,
                ruleScore = minOf(band.ruleScore, if (finalCandidates.size == 1) 0.78 else 0.55)
            )
            Log.d(
                "ResFiResistorColor",
                "V71_BAND_${index + 1} x=${band.xStart}-${band.xEndExclusive} " +
                        "RGB=${mainSample.r.toInt()},${mainSample.g.toInt()},${mainSample.b.toInt()} " +
                        "n=${mainSample.n} texture=${"%.1f".format(mainSample.texture)} " +
                        "chroma=${"%.1f".format(sampleChroma)} substrate=${substrate != null} " +
                        "old=$previous classifier=${mainClassifier.candidates} rule=$mainRule " +
                        "strips=$stripOpinions consensus=$consensus result=${updated.colorCandidates}"
            )
            updated
        }
    }

    private companion object {
        val METALLIC = setOf(ResistorColor.GOLD, ResistorColor.SILVER)
    }

    // Bant genisliginin orta ~%50'si, ROI yuksekliginin orta ~%30'u.
    // Kenar/golge ve metalik yansimayi azaltmak icin kanal medyanlari kullanilir.
    private fun measureBand(roi: NormalizedRoi, band: BandObservation): Sample? =
        measureBandAt(roi, band, 0.36, 0.65)

    private fun measureBandAt(
        roi: NormalizedRoi,
        band: BandObservation,
        topFraction: Double,
        bottomFraction: Double
    ): Sample? {
        val bmp = roi.bitmap
        val a = band.xStart.coerceIn(0, bmp.width - 1)
        val z = band.xEndExclusive.coerceIn(a + 1, bmp.width)
        val width = z - a
        val inset = if (width >= 7) maxOf(1, (width * 0.24).toInt()) else 0
        val x0 = (a + inset).coerceAtMost(z - 1)
        val x1 = (z - inset).coerceAtLeast(x0 + 1)
        val y0 = (bmp.height * topFraction).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (bmp.height * bottomFraction).toInt().coerceIn(y0 + 1, bmp.height)
        val reds = ArrayList<Int>()
        val greens = ArrayList<Int>()
        val blues = ArrayList<Int>()
        val lum = ArrayList<Double>()
        for (y in y0 until y1 step 2) {
            for (x in x0 until x1) {
                val pixel = bmp.getPixel(x, y)
                val r = pixel ushr 16 and 255
                val g = pixel ushr 8 and 255
                val b = pixel and 255
                // Tam beyaz parlama o banttaki pigmente dair bilgi tasimaz.
                if (minOf(r, g, b) >= 238) continue
                reds.add(r); greens.add(g); blues.add(b)
                lum.add(0.299 * r + 0.587 * g + 0.114 * b)
            }
        }
        if (reds.size < 4) return null
        val mr = median(reds); val mg = median(greens); val mb = median(blues)
        val mean = lum.average()
        val std = kotlin.math.sqrt(lum.sumOf { (it - mean) * (it - mean) } / lum.size)
        return Sample(mr, mg, mb, std, reds.size)
    }

    // Zemin ornegi yalniz bantlarin arasindaki orta Y seridinden alinir;
    // guvenilir bej govde pikselleri yeterli degilse referans kullanilmaz.
    private fun estimateSubstrate(roi: NormalizedRoi, bands: List<BandObservation>): Sample? {
        val bmp = roi.bitmap
        val ordered = bands.sortedBy { it.xStart }
        val xFrom = (ordered.first().xStart).coerceIn(0, bmp.width - 1)
        val xUntil = (ordered.last().xEndExclusive).coerceIn(xFrom + 1, bmp.width)
        val blocked = BooleanArray(bmp.width)
        for (b in bands) {
            val pad = maxOf(2, (b.xEndExclusive - b.xStart) / 3)
            for (x in (b.xStart - pad).coerceAtLeast(0) until
                    (b.xEndExclusive + pad).coerceAtMost(bmp.width)) blocked[x] = true
        }
        val reds = ArrayList<Int>(); val greens = ArrayList<Int>(); val blues = ArrayList<Int>()
        for (x in xFrom until xUntil step 2) {
            if (blocked[x]) continue
            for (y in (bmp.height * 0.44).toInt() until (bmp.height * 0.57).toInt() step 3) {
                val p = bmp.getPixel(x, y)
                val r = p ushr 16 and 255
                val g = p ushr 8 and 255
                val b = p and 255
                // Yalniz sicak tonlu, orta aydinlikta GOVDE pikselleri.
                if (r in 80..245 && g in 65..230 && b in 35..210 &&
                    r >= g - 8 && g >= b - 5 && r - b >= 12) {
                    reds.add(r); greens.add(g); blues.add(b)
                }
            }
        }
        if (reds.size < 15) return null
        return Sample(median(reds), median(greens), median(blues), 0.0, reds.size)
    }

    /** OpenCV H olcegi (0..180) ile acikca renk kaniti. */
    private fun interpret(
        s: Sample, band: BandObservation, imageWidth: Int,
        classifierCandidates: Set<ResistorColor>
    ): Set<ResistorColor>? {
        val r = s.r; val g = s.g; val b = s.b
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
        val chroma = mx - mn
        val saturation = if (mx > 0) 255.0 * chroma / mx else 0.0
        val h = hueOpenCv(r, g, b)
        val bandWidth = band.xEndExclusive - band.xStart
        // Karanlik ama yesil pigment: kesin siyah degil.
        if (mx >= 43 && g >= r * 1.42 && g >= b * 1.35 &&
            g - r >= 20 && g - b >= 18 && h in 34.0..93.0) {
            return setOf(com.resfi.android.contracts.ResistorColor.GREEN)
        }
        // Karanlik ama kirmizimsi-kahverengi pigment: V dusuk diye siyah sayma.
        if (mx in 30.0..145.0 && r - g >= 17 && g - b >= 7 &&
            r - b >= 28 && h in 5.0..23.0) {
            return setOf(com.resfi.android.contracts.ResistorColor.BROWN)
        }
        // Doygun kirmizi ve turuncuyu parlaklikla birlikte ayir.
        if (r >= 85 && r - g >= 43 && r - b >= 42 &&
            (h <= 6.0 || h >= 174.0) && saturation >= 125) {
            return setOf(com.resfi.android.contracts.ResistorColor.RED)
        }
        if (r >= 137 && r - g >= 48 && g - b >= 13 &&
            h in 7.0..22.0 && saturation >= 130) {
            return setOf(com.resfi.android.contracts.ResistorColor.ORANGE)
        }
        // Metalik altin tek renk ortalamasiyla guvenilir taninmaz.
        // Dar bant + sicak spektrum + gorunur doku birlikteyse belirsizligi koru.
        val goldLike = bandWidth <= maxOf(12.0, imageWidth * 0.060) &&
                r >= 85 && r >= g * 0.82 && g - b >= 12 && h in 14.0..39.0 &&
                (s.texture >= 9.0 || bandWidth <= maxOf(7.0, imageWidth * 0.022))
        if (goldLike) {
            return setOf(
                com.resfi.android.contracts.ResistorColor.GOLD,
                com.resfi.android.contracts.ResistorColor.BROWN
            )
        }
        // Merkezde cok koyu + dusuk kromali piksel gercek siyaha isaret eder.
        if (mx <= 67 && chroma <= 21) {
            return setOf(com.resfi.android.contracts.ResistorColor.BLACK)
        }
        return null
    }

    private fun hueOpenCv(r: Double, g: Double, b: Double): Double {
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
        if (mx == mn) return 0.0
        val d = mx - mn
        val hDeg = when (mx) {
            r -> ((g - b) / d) * 60.0
            g -> (2.0 + (b - r) / d) * 60.0
            else -> (4.0 + (r - g) / d) * 60.0
        }
        return (((hDeg + 360.0) % 360.0) / 2.0)
    }

    private fun median(values: List<Int>): Double {
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2].toDouble()
        else (sorted[n / 2 - 1] + sorted[n / 2]) * 0.5
    }
}


// Recheck a four-band result with repeated dark-warm labels against the local surface.
private class LocalBandCheck(private val image: Bitmap) {
    private val width = image.width
    private val height = image.height
    private val profiles by lazy {
        Array(3) { row ->
            val y = (height * (0.35 + 0.15 * row)).toInt().coerceIn(1, height - 2)
            val pixels = IntArray(width * 3)
            image.getPixels(pixels, 0, width, 0, y - 1, width, 3)
            Array(width) { x ->
                DoubleArray(3) { c ->
                    val shift = 16 - 8 * c
                    mid((pixels[x] ushr shift and 255).toDouble(),
                        (pixels[width + x] ushr shift and 255).toDouble(),
                        (pixels[2 * width + x] ushr shift and 255).toDouble())
                }
            }
        }
    }

    private fun mid(a: Double, b: Double, c: Double) =
        a + b + c - minOf(a, b, c) - maxOf(a, b, c)

    private fun luminance(v: DoubleArray) = 0.299*v[0] + 0.587*v[1] + 0.114*v[2]

    private fun sample(row: Int, x: Int): DoubleArray {
        val p = profiles[row]
        return DoubleArray(3) { c -> mid(p[x-1][c], p[x][c], p[x+1][c]) }
    }

    // A stripe has a color difference of the same sign on both flanks.
    private fun contrast(m: DoubleArray, l: DoubleArray, r: DoubleArray): Double {
        var dot = 0.0
        var left = 0.0
        var right = 0.0
        for (i in 0..2) {
            val a = m[i] - l[i]
            val b = m[i] - r[i]
            dot += a*b
            left += a*a
            right += b*b
        }
        return dot / maxOf(1.0, sqrt(left), sqrt(right))
    }

    fun review(bands: List<BandObservation>): List<BandObservation> {
        if (bands.size == 5 && width >= 64 && height >= 12) return reviewFive(bands)
        val brown = setOf(ResistorColor.BROWN)
        if (height < 12 || width < 64 || bands.size != 4 ||
            bands.count { it.colorCandidates == brown } < 2) return bands
        val ordered = bands.sortedBy { it.xStart }
        if (ordered.any { it.xStart < 0 || it.xEndExclusive > width || it.xEndExclusive <= it.xStart } ||
            ordered.zipWithNext().any { (a,b) -> a.xEndExclusive > b.xStart }) return bands
        val disputed = mutableListOf<Int>()
        val checked = ordered.mapIndexed { index, band ->
            if (band.colorCandidates != brown) return@mapIndexed band
            val span = band.xEndExclusive - band.xStart
            val x = (band.xStart + band.xEndExclusive - 1) / 2
            val radius = max(3, (span * 0.72).roundToInt())
            if (x-radius < 1 || x+radius >= width-1) return@mapIndexed band
            var flat = 0
            var black = 0
            for (row in 0..2) {
                val m = sample(row, x)
                val l = sample(row, x-radius)
                val r = sample(row, x+radius)
                val evidence = contrast(m,l,r)
                if (evidence < 16) flat++
                val rel = DoubleArray(3) { c -> (m[c]+4) / ((l[c]+r[c])*0.5+4) }
                val hi = rel.maxOrNull()!!
                val lo = rel.minOrNull()!!
                if (evidence > 19 && hi < 0.83 && hi-lo < 0.15 &&
                    rel[0]-rel[1] < 0.06 && rel[0]-rel[2] < 0.06 &&
                    m.maxOrNull()!! < 131) black++
            }
            if (flat >= 2) disputed.add(index)
            if (black >= 2) band.copy(colorCandidates = setOf(ResistorColor.BLACK),
                ruleScore = min(band.ruleScore, 0.74)) else band
        }
        if (disputed.size > 1) return checked.filterIndexed { i, _ -> i !in disputed }
        val weak = disputed.singleOrNull()
        if (weak == null || weak !in 1..2) return checked
        val widths = ordered.map { it.xEndExclusive - it.xStart }.sorted()
        val typical = (widths[1]+widths[2])*0.5
        val radius = max(4, (typical*0.72).roundToInt())
        val supported = checked.filterIndexed { i, _ -> i != weak }
        if (supported.any { ResistorColor.GOLD in it.colorCandidates ||
                    ResistorColor.SILVER in it.colorCandidates }) return supported
        val metal = findEndStripe(ordered.first().xStart, ordered.last().xEndExclusive, radius)
        Log.d("ResFiResistorK2", "LOCAL_BANDS weak=${ordered[weak].candidateId} " +
                "end=${metal?.candidateId} retained=${supported.map { it.colorCandidates }}")
        return if (metal == null) supported else (supported + metal).sortedBy { it.xStart }
    }

    private fun reviewFive(input: List<BandObservation>): List<BandObservation> {
        val bands = input.sortedBy { it.xStart }
        if (bands.any { it.xStart < 0 || it.xEndExclusive > width || it.xEndExclusive <= it.xStart } ||
            bands.zipWithNext().any { (a, b) -> a.xEndExclusive > b.xStart }) return input

        data class Evidence(
            val widthPx: Int, val strength: Double, val weakestRow: Double,
            val warmHighlight: Boolean, val darkNeutral: Boolean, val redOrange: Boolean
        )

        val measurements = bands.mapIndexed { i, band ->
            val start = band.xStart
            val end = band.xEndExclusive
            val span = end - start
            val x = (start + end - 1) / 2
            val pad = max(2, (span * 0.15).roundToInt())
            // The three-pixel samples on either side must exclude neighboring stripes.
            val left = max(bands.getOrNull(i - 1)?.xEndExclusive?.plus(1) ?: 1, start - pad)
            val right = min(bands.getOrNull(i + 1)?.xStart?.minus(2) ?: (width - 2), end + pad - 1)
            if (left >= start - 1 || right <= end || x !in 1 until width - 1) return input

            val strengths = DoubleArray(3)
            val levels = DoubleArray(3)
            var warm = 0
            var dark = 0
            var orange = 0
            for (row in 0..2) {
                val m = sample(row, x)
                val l = sample(row, left)
                val r = sample(row, right)
                val edge = contrast(m, l, r)
                strengths[row] = edge
                levels[row] = luminance(m)
                val relative = DoubleArray(3) { c ->
                    (m[c] + 4.0) / ((l[c] + r[c]) * 0.5 + 4.0)
                }
                val hi = relative.maxOrNull()!!
                val lo = relative.minOrNull()!!
                if (levels[row] - max(luminance(l), luminance(r)) > 12 &&
                    m[0] - m[1] > 9 && m[1] - m[2] > 10 && edge > 24) warm++
                if (hi < 0.82 && hi - lo < 0.20 && m.maxOrNull()!! < 130 && edge > 22) dark++
                val hue = (m[1] - m[2]) * 30 / max(1.0, m[0] - m[2])
                if (m[0] > 130 && m[0] - m[1] > 55 && hue in 3.0..12.0 && edge > 24) orange++
            }
            Evidence(span, mid(strengths[0], strengths[1], strengths[2]), strengths.minOrNull()!!,
                warm >= 2 && levels.maxOrNull()!! - levels.minOrNull()!! > 12,
                dark >= 2, orange >= 2)
        }

        val suspect = (1..3).filter { i ->
            val rest = measurements.filterIndexed { j, _ -> j != i }
            val typical = rest.map { it.widthPx }.sorted().let { (it[1] + it[2]) * 0.5 }
            val floor = rest.minOf { it.strength }
            val e = measurements[i]
            e.widthPx <= typical * 0.70 && floor >= 30 &&
                    e.strength < min(38.0, floor * 0.55) && e.weakestRow < 20
        }.singleOrNull()
        Log.d("ResFiResistorK2", "FIVE_REVIEW x=${bands.map { it.xStart to it.xEndExclusive }} " +
                "contrast=${measurements.map { it.strength.roundToInt() }} removed=${suspect?.plus(1)}")
        if (suspect == null) return input

        return bands.mapIndexedNotNull { i, band ->
            if (i == suspect) return@mapIndexedNotNull null
            val e = measurements[i]
            val old = band.colorCandidates
            val extra = when {
                (i == 0 || i == bands.lastIndex) && e.warmHighlight &&
                        old.any { it == ResistorColor.ORANGE || it == ResistorColor.BROWN ||
                                it == ResistorColor.YELLOW } -> ResistorColor.GOLD
                old == setOf(ResistorColor.BROWN) && e.darkNeutral -> ResistorColor.BLACK
                old == setOf(ResistorColor.RED) && e.redOrange -> ResistorColor.ORANGE
                else -> null
            }
            if (extra == null || extra in old) band
            else band.copy(colorCandidates = old + extra, ruleScore = min(band.ruleScore, 0.55))
        }
    }

    private fun findEndStripe(first: Int, last: Int, radius: Int): BandObservation? {
        val scores = DoubleArray(width)
        for (x in 2*radius until width-2*radius) {
            if (!(x+radius < first || x-radius >= last)) continue
            val levels = DoubleArray(3)
            val contrasts = DoubleArray(3)
            var votes = 0
            for (row in 0..2) {
                val m = sample(row,x)
                val l = sample(row,x-radius)
                val r = sample(row,x+radius)
                val yl = luminance(l)
                val yr = luminance(r)
                levels[row] = luminance(m)
                contrasts[row] = contrast(m,l,r)
                val outerLeft = profiles[row][x-2*radius]
                val outerRight = profiles[row][x+2*radius]
                val onBody = outerLeft[0]-outerLeft[2] > 25 && luminance(outerLeft)>70 &&
                        outerRight[0]-outerRight[2]>25 && luminance(outerRight)>70
                val warm = m[0]-m[1]>=9 && m[1]-m[2]>=10
                if (onBody && warm && min(yl,yr)/maxOf(1.0,yl,yr)>=0.75 &&
                    levels[row]-max(yl,yr)>12 && contrasts[row]>24) votes++
            }
            if (votes>=2 && levels.maxOrNull()!!-levels.minOrNull()!!>13)
                scores[x] = mid(contrasts[0],contrasts[1],contrasts[2])
        }
        val runs = mutableListOf<IntRange>()
        var x = 0
        while (x < width) {
            if (scores[x]<=0) { x++; continue }
            val start = x
            while (x<width && scores[x]>0) x++
            if (x-start in max(3,radius/3)..2*radius) runs.add(start until x)
        }
        val run = runs.singleOrNull() ?: return null
        return BandObservation(candidateId = "res_metal_local_${run.first}",
            xStart = run.first, xEndExclusive = run.last + 1,
            colorCandidates = setOf(ResistorColor.GOLD), ruleScore = 0.70)
    }
}

/** Independent check on aligned images with a locally uniform neutral background. */
private class ResistorSurfaceCheck(private val classifier: ColorClassifier) {
    private data class Column(val height: Int, val rows: List<IntArray>, val top: Int = 0)
    private fun middle(a: Int, b: Int, c: Int) = a+b+c-minOf(a,b,c)-maxOf(a,b,c)
    private fun rgb3(a: Int, b: Int, c: Int) = IntArray(3) { ch ->
        val s = 16-8*ch
        middle(a ushr s and 255, b ushr s and 255, c ushr s and 255)
    }

    private fun column(p: IntArray, w: Int, h: Int, x: Int): Column {
        fun pixel(y: Int) = p[y*w+x]
        val t = max(1,h/24)
        val u = max(1,h/12)
        val top = rgb3(pixel(1),pixel(t),pixel(u))
        val bottom = rgb3(pixel(h-2),pixel(h-1-t),pixel(h-1-u))
        if (listOf(top,bottom).any { it.maxOrNull()!!-it.minOrNull()!!>40 } ||
            (0..2).any { abs(top[it]-bottom[it])>52 }) return Column(0,emptyList())
        var best = 0
        var first = 0
        var run = 0
        for (y in 0 until h) {
            val v = pixel(y)
            var dt = 0
            var db = 0
            for (i in 0..2) {
                val c = v ushr (16-8*i) and 255
                dt = max(dt,abs(c-top[i]))
                db = max(db,abs(c-bottom[i]))
            }
            run = if (min(dt,db)>26) run+1 else 0
            if (run>best) { best=run; first=y+1-run }
        }
        val rows = List(3) { j ->
            val y=(first+(best*(0.32+0.18*j)).toInt()).coerceIn(1,h-2)
            rgb3(pixel(y-1),pixel(y),pixel(y+1))
        }
        return Column(best,rows,first)
    }

    private fun median(v: List<Int>): Int {
        val s=v.sorted()
        return (s[(s.size-1)/2]+s[s.size/2])/2
    }

    fun review(roi: NormalizedRoi, bands: List<BandObservation>): List<BandObservation> {
        val image=roi.bitmap
        val w=image.width
        val h=image.height
        if (w<64 || h<20 || bands.isEmpty()) return bands
        val pixels=IntArray(w*h)
        image.getPixels(pixels,0,w,0,0,w,h)
        val columns=Array(w) { column(pixels,w,h,it) }
        val typicalHeight=columns.map { it.height }.sorted()[(w*0.90).toInt()]
        if (typicalHeight<10) return bands
        val minimum=max(8,(typicalHeight*0.46).toInt())
        fun warm(p:IntArray)=p[0]>1.65*p[1] && p[0]>1.65*p[2] && p[0]-p[1]>47
        val base=bands.map { band ->
            val a=band.xStart.coerceIn(0,w-1)
            val b=band.xEndExclusive.coerceIn(a+1,w)
            val pad=(b-a)/4
            val central = a+pad until b-pad
            val usable = central.filter { columns[it].height >= minimum }
            // Narrow black or shiny stripes can interrupt the foreground mask.
            // Borrow only the surface coordinates from both flanks, then read
            // the RGB of the actual stripe, never the neighboring paint.
            val samples = if (usable.size >= max(2, central.count()/2)) {
                usable.flatMap { columns[it].rows }
            } else {
                val reach = max(4, b-a)
                val left = (max(0,a-reach) until a).lastOrNull { columns[it].height >= minimum }
                val right = (b until min(w,b+reach)).firstOrNull { columns[it].height >= minimum }
                if (left == null || right == null) return@map band
                val low = max(columns[left].top,columns[right].top)
                val high = min(columns[left].top+columns[left].height,columns[right].top+columns[right].height)
                if (high-low < minimum) return@map band
                central.flatMap { pos -> List(3) { j ->
                    val y = (low+(high-low)*(0.32+0.18*j)).toInt().coerceIn(1,h-2)
                    rgb3(pixels[(y-1)*w+pos],pixels[y*w+pos],pixels[(y+1)*w+pos])
                } }
            }
            if (samples.size<6) return@map band
            val r=median(samples.map { it[0] })
            val g=median(samples.map { it[1] })
            val blue=median(samples.map { it[2] })
            val old=band.colorCandidates
            // Underexposed but visibly reddish samples cannot securely exclude brown.
            val darkWarm=old==setOf(ResistorColor.BLACK) && r in 27..105 &&
                    r-g>=12 && r-blue>=10 && r>1.30*g
            // A bright warm highlight may be lacquer or metal. Keep both interpretations.
            val atEnd=band.xStart==bands.minOf { it.xStart } || band.xEndExclusive==bands.maxOf { it.xEndExclusive }
            val ys=samples.map { (3*it[0]+6*it[1]+it[2])/10 }.sorted()
            val highlight=atEnd && r>g && g-blue>=8 && ys[ys.size*9/10]-ys[ys.size/10]>=25 &&
                    old.any { it==ResistorColor.BROWN || it==ResistorColor.WHITE || it==ResistorColor.ORANGE }
            val extra=when { darkWarm -> ResistorColor.BROWN; highlight -> ResistorColor.GOLD; else -> null }
            val surfaceChoice = classifier.classifyBandBgr(blue.toDouble(),g.toDouble(),r.toDouble()).candidates
            val colors = old.toMutableSet()
            if (surfaceChoice.size == 1) colors.addAll(surfaceChoice)
            if (extra != null) colors.add(extra)
            if (colors == old) band else band.copy(colorCandidates=colors,ruleScore=min(0.55,band.ruleScore))
        }.toMutableList()
        val previousSize=base.size
        val active=BooleanArray(w) { columns[it].height>=minimum && columns[it].rows.count(::warm)>=2 }
        var x=0
        while (x<w) {
            if (!active[x]) { x++; continue }
            val a=x
            while (x<w && active[x]) x++
            val n=x-a
            if (n<max(3,(w*0.009).toInt()) || n>w*0.17) continue
            val pad=max(2,(n*0.24).toInt())
            val l=a-pad
            val r=x-1+pad
            if (l<0 || r>=w || columns[l].height<minimum || columns[r].height<minimum) continue
            val center=(a+n/4 until x-n/4)
            val rows=List(3) { j -> IntArray(3) { ch -> median(center.map { columns[it].rows[j][ch] }) } }
            fun excess(p:IntArray)=p[0]-p[1]
            if ((0..2).count { j -> excess(rows[j])-max(excess(columns[l].rows[j]),excess(columns[r].rows[j]))>16 }<2) continue
            val covered=base.any { min(x,it.xEndExclusive)-max(a,it.xStart)>=0.4*min(n,it.xEndExclusive-it.xStart) }
            if (covered) continue
            val rgb=IntArray(3) { c -> median(rows.map { it[c] }) }
            val result=classifier.classifyBandBgr(rgb[2].toDouble(),rgb[1].toDouble(),rgb[0].toDouble())
            val pigments=setOf(ResistorColor.RED,ResistorColor.ORANGE,ResistorColor.BROWN,ResistorColor.VIOLET)
            val choices=result.candidates.filter { it in pigments }.toSet()
            base+=BandObservation(candidateId="surface_x$a",xStart=a,xEndExclusive=x,colorCandidates=choices,
                ruleScore=if (choices.isEmpty()) 0.0 else min(result.ruleScore,0.75))
        }
        if (base.size > previousSize) {
            // Re-examine older boxes only if an independently supported stripe was missed.
            val weak = bands.filter { band ->
                val a = band.xStart
                val b = band.xEndExclusive
                val n = b - a
                val pad = max(2, (n * 0.30).roundToInt())
                val left = a - pad
                val right = b + pad
                if (n < 3 || left < 0 || right >= w ||
                    columns[left].height < minimum || columns[right].height < minimum) return@filter false
                val inside = (a+n/4 until b-n/4).filter { columns[it].height >= minimum }
                if (inside.size < max(2, n/3)) return@filter false
                val weakRows = (0..2).count { j ->
                    val m = IntArray(3) { c -> median(inside.map { columns[it].rows[j][c] }) }
                    val l = columns[left].rows[j]
                    val r = columns[right].rows[j]
                    var dot = 0.0
                    var ll = 0.0
                    var rr = 0.0
                    for (c in 0..2) {
                        val dl = (m[c]-l[c]).toDouble()
                        val dr = (m[c]-r[c]).toDouble()
                        dot += dl*dr
                        ll += dl*dl
                        rr += dr*dr
                    }
                    dot / maxOf(1.0, sqrt(ll), sqrt(rr)) < 12
                }
                weakRows >= 2
            }
            val unsupported = weak.singleOrNull()
            if (unsupported != null) base.removeAll { it.candidateId == unsupported.candidateId }
        }
        Log.d("ResFiResistorK2","SURFACE_REVIEW in=${bands.size} out=${base.size} " +
                "bands=${base.map { Triple(it.xStart,it.xEndExclusive,it.colorCandidates) }}")
        return base.sortedBy { it.xStart }
    }
}
