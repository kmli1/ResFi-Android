package com.resfi.android.bands

import android.util.Log
import com.resfi.android.colors.ColorClassifier
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.BandAnalyzer
import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.ResistorColor
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Yalnizca gercek direnc modu icin: mevcut K2 sonucunu koruyan, ancak
 * fotograf kenari adaylarini ve kacmis zayif metalik bandi kontrol eden ek analiz.
 * V3: govde bulunamadiginda eski 5-band sonucuna koru-korune geri donmez;
 * yalnizca goruntu sinirina yapisik adaylari ayirir, metalik kanit arar.
 * Kart modu bu sinifi kullanmaz.
 *
 * Not: Dort bant uydurulmaz. Eksik bant, goruntude gercek renk/doku kaniti varsa
 * aday olarak eklenir; renk belirsizligi oldugunda manuel secim korunur.
 */
class ResistorBandAnalyzer(
    private val colorMethod: ColorMethod = ColorMethod.HSV_RULE_BASED
) : BandAnalyzer {

    private data class Span(val from: Int, val until: Int)
    private val classifier = ColorClassifier(method = colorMethod)

    override fun analyze(roi: NormalizedRoi): List<BandObservation> {
        // K2'nin mevcut ve calisan renk / bant akisina dokunmuyoruz.
        val original = ProjectionBandAnalyzer(colorMethod = colorMethod).analyze(roi)
        val width = roi.bitmap.width
        val height = roi.bitmap.height

        // Olcumun tamamini goruntu kenarindan baslatan adaylar, ozellikle
        // buyuk K1 ROI'sinde arka plan / govde ucu olabilir. Bunlari sadece
        // 5 veya daha fazla bant varken (fazla aday durumunda) dislariz.
        // Bant uzunluguna ve renk skoruna bakip 4'e zorla indirme YOK.
        val touch = max(2, (width * 0.008).toInt())
        val baseline = if (original.size > 4) original.filterNot { band ->
            band.xStart <= touch || band.xEndExclusive >= width - touch
        } else original

        Log.d("ResFiResistorK2", "V3_ACTIVE width=$width height=$height " +
                "original=${original.map { it.xStart to it.xEndExclusive }} " +
                "edgeFiltered=${baseline.map { it.xStart to it.xEndExclusive }}")
        if (width < 100 || height < 30) return baseline

        // Baslangicta 4 bant ve kenar supheleri yoksa eski sonucu koru.
        val outerPad = max(3, (width * 0.015).toInt())
        if (original.size == 4 && baseline.size == 4 && baseline.all {
                it.xStart >= outerPad && it.xEndExclusive <= width - outerPad
            }) {
            Log.d("ResFiResistorK2", "V3_DECISION=BASELINE_4")
            return baseline
        }

        val rgba = Mat()
        val bgr = Mat()
        val hsv = Mat()
        val lab = Mat()
        try {
            Utils.bitmapToMat(roi.bitmap, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV)
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)

            // Sicak renkli govdeyi ara; siyah/metal bantlar ve farkli
            // isik kosullarinda ikinci 2D parlaklik-kontrast yolunu dene.
            val warmBody = detectWarmBody(hsv, width, height)
            val contrastBody = detectContrastBody(bgr, width, height)
            val detectedBody = chooseBody(warmBody, contrastBody, width)
            Log.d("ResFiResistorK2", "V3_BODY warm=$warmBody " +
                    "contrast=$contrastBody selected=$detectedBody")

            // Guvenli govde siniri varsa onun icini denetle. Sinir yoksa
            // kenardan baslayan adaylar zaten ayrildi; 3 adaya dusulurse
            // sadece kuvvetli metalik doku kanitiyla 4. bant aranir.
            val inside: List<BandObservation> = if (detectedBody != null) {
                val edgePad = max(8, (width * 0.040).toInt())
                val insideStart = detectedBody.from + edgePad
                val insideEnd = detectedBody.until - edgePad
                baseline.filter { band ->
                    val bandWidth = band.xEndExclusive - band.xStart
                    val overlap = max(0, min(band.xEndExclusive, insideEnd) -
                            max(band.xStart, insideStart))
                    val center = (band.xStart + band.xEndExclusive) / 2
                    bandWidth > 0 && overlap >= bandWidth * 0.65 &&
                            center in insideStart until insideEnd
                }
            } else baseline

            Log.d("ResFiResistorK2", "V3_INSIDE body=$detectedBody " +
                    "original=${original.map { it.xStart to it.xEndExclusive }} " +
                    "inside=${inside.map { it.xStart to it.xEndExclusive }}")
            if (inside.size != 3) {
                Log.d("ResFiResistorK2", "V3_DECISION=NO_RECOVERY count=${inside.size}")
                return inside.sortedBy { it.xStart }
            }

            // Bu yaklasik aralik tespit basarisiz oldugunda bile goruntunun
            // yalnizca ic bolgesinde zayif metalik bandi arar. Aranan renk
            // koddan tahmin edilmez: piksel dokusu ve renk delili sarttir.
            val searchBody = detectedBody ?: Span(0, width)
            Log.d("ResFiResistorK2", "V3_RECOVERY_SEARCH body=$searchBody")
            val recovered = findWeakEndBand(bgr, lab, searchBody, inside, width, height)
            if (recovered == null) {
                Log.d("ResFiResistorK2", "V3_DECISION=THREE_BANDS evidence=missing")
                return inside.sortedBy { it.xStart }
            }
            Log.d("ResFiResistorK2", "V3_DECISION=FOUR_BANDS_FROM_EVIDENCE " +
                    "weak=[${recovered.xStart},${recovered.xEndExclusive}) " +
                    "color=${recovered.colorCandidates}")
            return (inside + recovered).sortedBy { it.xStart }
        } finally {
            lab.release()
            hsv.release()
            bgr.release()
            rgba.release()
        }
    }

    /** Ortadaki krem govdeyi HSV ile ara, siyah/renkli bant bosluklarini kapat. */
    private fun detectWarmBody(hsv: Mat, width: Int, height: Int): Span? {
        val y0 = (height * 0.34).toInt()
        val y1 = max(y0 + 1, (height * 0.66).toInt())
        val warm = BooleanArray(width) { x ->
            var count = 0
            var total = 0
            for (y in y0 until y1 step 2) {
                val px = hsv.get(y, x) ?: continue
                if (px.size < 3) continue
                total++
                // Direncin krem/bej govdesi; kirmizi/siyah bantlar bosluk birakabilir.
                if (px[0] in 12.0..45.0 &&
                    px[1] in 10.0..180.0 && px[2] >= 65.0) count++
            }
            total > 0 && count * 2 >= total
        }

        closeShortGaps(warm, max(5, (width * 0.12).toInt()))
        var best = Span(0, 0)
        var x = 0
        while (x < width) {
            if (!warm[x]) { x++; continue }
            val start = x
            while (x < width && warm[x]) x++
            if (x - start > best.until - best.from) best = Span(start, x)
        }
        val len = best.until - best.from
        // Koyu dis arka plan iki ucta da gorunmeli; sadece sicak masayla
        // tum goruntunun krem sanilmasini engeller.
        if (len < width * 0.53 || len > width * 0.97 ||
            best.from < width * 0.012 || width - best.until < width * 0.012 ||
            width / 2 !in best.from until best.until
        ) return null
        return best
    }

    /** Govde ile dis yuzeyin ust-alt parlaklik farkina dayali ikinci tespit. */
    private fun detectContrastBody(bgr: Mat, width: Int, height: Int): Span? {
        if (height < 30) return null
        val y0 = (height * 0.34).toInt()
        val y1 = max(y0 + 1, (height * 0.66).toInt())
        val yTop = (height * 0.10).toInt().coerceIn(0, height - 1)
        val yBottom = (height * 0.90).toInt().coerceIn(0, height - 1)
        val mask = BooleanArray(width) { x ->
            var n = 0
            var sum = 0.0
            for (y in y0 until y1 step 2) {
                val p = bgr.get(y, x) ?: continue
                if (p.size < 3) continue
                sum += max(p[0], max(p[1], p[2]))
                n++
            }
            val top = bgr.get(yTop, x)
            val bottom = bgr.get(yBottom, x)
            if (n == 0 || top == null || bottom == null ||
                top.size < 3 || bottom.size < 3) false
            else {
                val center = sum / n
                val ref = (max(top[0], max(top[1], top[2])) +
                        max(bottom[0], max(bottom[1], bottom[2]))) * 0.5
                center >= 85.0 && center - ref >= 23.0
            }
        }
        closeShortGaps(mask, max(6, (width * 0.12).toInt()))
        return longestPlausibleSpan(mask, width)
    }

    private fun chooseBody(warm: Span?, contrast: Span?, width: Int): Span? {
        if (warm == null) return contrast
        if (contrast == null) return warm
        val common = min(warm.until, contrast.until) - max(warm.from, contrast.from)
        if (common <= 0) return warm
        // Iki bagimsiz sinir cakisiyorsa dar olana gorukleri kesmemek icin
        // ihtiyatli birlesik dis siniri sec; ic pay daha sonra uygulanir.
        return Span(max(0, min(warm.from, contrast.from)),
            min(width, max(warm.until, contrast.until)))
    }

    private fun longestPlausibleSpan(mask: BooleanArray, width: Int): Span? {
        var best = Span(0, 0)
        var x = 0
        while (x < width) {
            if (!mask[x]) { x++; continue }
            val start = x
            while (x < width && mask[x]) x++
            if (x - start > best.until - best.from) best = Span(start, x)
        }
        val len = best.until - best.from
        if (len < width * 0.53 || len > width * 0.985 ||
            best.from < width * 0.005 || width - best.until < width * 0.005 ||
            width / 2 !in best.from until best.until) return null
        return best
    }

    private fun closeShortGaps(mask: BooleanArray, maxGap: Int) {
        var x = 0
        while (x < mask.size) {
            if (mask[x]) { x++; continue }
            val start = x
            while (x < mask.size && !mask[x]) x++
            if (start > 0 && x < mask.size && x - start <= maxGap) {
                for (i in start until x) mask[i] = true
            }
        }
    }

    /**
     * Var olan 3 renkli banda ilave olarak goruntude gercek bir zayif uc bandi
     * bulunuyorsa kurtar. Sadece metalik/metaligi andiran tol. bandinda kullan.
     */
    private fun findWeakEndBand(
        bgr: Mat,
        lab: Mat,
        span: Span,
        known: List<BandObservation>,
        width: Int,
        height: Int
    ): BandObservation? {
        val y0 = (height * 0.30).toInt()
        val y1 = max(y0 + 1, (height * 0.70).toInt())
        val labs = Array(width) { DoubleArray(3) }
        val bgrs = Array(width) { DoubleArray(3) }
        val textureL = DoubleArray(width)
        for (x in span.from until span.until) {
            val sl = DoubleArray(3)
            val sb = DoubleArray(3)
            var n = 0
            var sumL2 = 0.0
            for (y in y0 until y1 step 2) {
                val lv = lab.get(y, x) ?: continue
                val bv = bgr.get(y, x) ?: continue
                if (lv.size < 3 || bv.size < 3) continue
                for (k in 0..2) { sl[k] += lv[k]; sb[k] += bv[k] }
                sumL2 += lv[0] * lv[0]
                n++
            }
            if (n > 0) {
                for (k in 0..2) {
                    labs[x][k] = sl[k] / n
                    bgrs[x][k] = sb[k] / n
                }
                val meanL = sl[0] / n
                textureL[x] = sqrt(max(0.0, sumL2 / n - meanL * meanL))
            }
        }

        val exclusion = max(5, (width * 0.015).toInt())
        fun isKnown(x: Int): Boolean = known.any { band ->
            x >= band.xStart - exclusion && x < band.xEndExclusive + exclusion
        }
        val good = (span.from until span.until).filter { !isKnown(it) }
        if (good.size < (span.until - span.from) * 0.25) return null
        fun med(channel: Int, source: Array<DoubleArray>): Double {
            val a = good.map { source[it][channel] }.sorted()
            return a[a.size / 2]
        }
        val substrateLab = DoubleArray(3) { med(it, labs) }
        val substrateBgr = DoubleArray(3) { med(it, bgrs) }
        val quietTexture = good.map { textureL[it] }.sorted()
        val substrateTexture = quietTexture[quietTexture.size / 2]
        val score = DoubleArray(width)
        for (x in span.from until span.until) {
            val dl = (labs[x][0] - substrateLab[0]) * 0.6
            val da = (labs[x][1] - substrateLab[1]) * 1.2
            val db = (labs[x][2] - substrateLab[2]) * 1.2
            val colorDifference = sqrt(dl * dl + da * da + db * db)
            // Altin/metalik bant ortalama Lab olarak krem govdeye
            // benzeyebilir; ortalama fark yerine dusey L varyansini da kullan.
            val textureDifference = max(0.0, textureL[x] - substrateTexture)
            score[x] = max(colorDifference, textureDifference * 1.15)
        }
        val smoothed = DoubleArray(width) { x ->
            var s = 0.0
            var n = 0
            for (i in max(0, x - 2)..min(width - 1, x + 2)) {
                s += score[i]; n++
            }
            s / n
        }
        val quiet = good.map { smoothed[it] }.sorted()
        val low = quiet[(quiet.size * 0.55).toInt().coerceIn(0, quiet.lastIndex)]
        val threshold = max(16.0, low + 7.0)
        Log.d("ResFiResistorK2", "V2_WEAK span=$span " +
                "substrateTexture=$substrateTexture threshold=$threshold")
        val mask = BooleanArray(width) { x ->
            x in (span.from + exclusion) until (span.until - exclusion) &&
                    !isKnown(x) && smoothed[x] >= threshold
        }
        closeShortGaps(mask, max(4, (width * 0.025).toInt()))

        val minBandWidth = max(5, (width * 0.018).toInt())
        val maxBandWidth = max(minBandWidth + 1, (width * 0.16).toInt())
        val sortedKnown = known.sortedBy { it.xStart }
        val potential = mutableListOf<BandObservation>()
        var x = 0
        while (x < width) {
            if (!mask[x]) { x++; continue }
            val from = x
            while (x < width && mask[x]) x++
            val until = x
            if (until - from !in minBandWidth..maxBandWidth) continue
            val innerMargin = max(8, (width * 0.04).toInt())
            if (from < span.from + innerMargin ||
                until > span.until - innerMargin) continue
            // Dort bantli direncin tolerans bandi genellikle bir uctadir.
            // Ic taraftaki yansima ve gomlek dokusunu 4. bant saymayalim.
            val endBand = until < sortedKnown.first().xStart - exclusion ||
                    from > sortedKnown.last().xEndExclusive + exclusion
            if (!endBand) continue

            val bx = DoubleArray(3)
            var n = 0
            for (i in from + (until - from) / 5 until until - (until - from) / 5) {
                for (k in 0..2) bx[k] += bgrs[i][k]
                n++
            }
            if (n < 2) continue
            for (k in 0..2) bx[k] = bx[k] / n.toDouble()
            // Bandin ozellikle metalik yansimasindan kaynaklanan goruntu degisimi.
            val texture = textureBgr(bgr, from, until, y0, y1)
            val result = classifier.classifyBandBgr(
                bx[0], bx[1], bx[2], substrateBgr, texture
            )
            val localTextureL = (from until until)
                .map { textureL[it] }.average()
            val textureContrast = localTextureL - substrateTexture
            val metalFromClassifier = result.candidates.filter {
                it == ResistorColor.GOLD || it == ResistorColor.SILVER
            }.toSet()
            val resolvedMetals = if (metalFromClassifier.isNotEmpty()) {
                metalFromClassifier
            } else if (textureContrast >= 12.0 && texture >= 16.0) {
                // Fotojenik metal parlamasi: doku + kanal oranlari birlikte.
                // Yalnizca ek bant adayi; zayif kanitta renk uydurulmaz.
                val r = bx[2]; val g = bx[1]; val b = bx[0]
                when {
                    r > g + 12.0 && g > b + 12.0 -> setOf(ResistorColor.GOLD)
                    abs(r - g) < 24.0 && abs(g - b) < 24.0 ->
                        setOf(ResistorColor.SILVER)
                    else -> emptySet()
                }
            } else emptySet()
            if (resolvedMetals.isNotEmpty() &&
                textureContrast >= 9.0 && texture >= 14.0) {
                Log.d("ResFiResistorK2", "V2_WEAK_CANDIDATE [$from,$until) " +
                        "textureL=$localTextureL contrast=$textureContrast " +
                        "textureBgr=$texture color=$resolvedMetals")
                potential.add(BandObservation(
                    candidateId = "resistor_weak_x$from",
                    xStart = from,
                    xEndExclusive = until,
                    colorCandidates = resolvedMetals,
                    ruleScore = if (metalFromClassifier.isNotEmpty())
                        result.ruleScore else 0.62
                ))
            }
        }
        // Birden fazla olasi zayif bant varsa secim uydurma; K3 reddetsin.
        return potential.singleOrNull()
    }

    private fun textureBgr(bgr: Mat, from: Int, until: Int, y0: Int, y1: Int): Double {
        val samples = Array(3) { mutableListOf<Double>() }
        for (x in from until until step 2) {
            for (y in y0 until y1 step 2) {
                val v = bgr.get(y, x) ?: continue
                if (v.size < 3) continue
                for (k in 0..2) samples[k].add(v[k])
            }
        }
        return (0..2).map { k ->
            val a = samples[k]
            if (a.isEmpty()) 0.0 else {
                val m = a.average()
                sqrt(a.sumOf { (it - m) * (it - m) } / a.size)
            }
        }.average()
    }
}
