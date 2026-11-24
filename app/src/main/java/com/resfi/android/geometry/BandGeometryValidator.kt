package com.resfi.android.geometry

import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.BandSource
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.ResistorColor

data class GeometryConfig(
    val minWidthRatio: Double = 0.015,
    val maxWidthRatio: Double = 0.25,
    val maxOverlapRatio: Double = 0.20,
    val minGapRatio: Double = 0.005,
    val edgeMarginRatio: Double = 0.01
)

sealed interface GeometryOutcome {
    data class Valid(
        val orderedBands: List<BandObservation>,
        val orderedColors: List<ResistorColor>,
        val leftGapRatio: Double,
        val rightGapRatio: Double
    ) : GeometryOutcome

    data class Invalid(val reason: RejectReason) : GeometryOutcome
}

class BandGeometryValidator(
    private val config: GeometryConfig = GeometryConfig()
) {
    fun validate(roi: NormalizedRoi, rawBands: List<BandObservation>): GeometryOutcome {
        val roiWidth = roi.bitmap.width.toDouble()
        if (roiWidth <= 0.0 || rawBands.isEmpty()) {
            return GeometryOutcome.Invalid(RejectReason.BAND_COUNT)
        }

        // Surface-verified stripes include narrow physical bands. Filtering a fifth
        // stripe by the projection width rule could turn it into a different code.
        val physical = rawBands.any { it.source == BandSource.PHYSICAL_SURFACE }
        if (physical && (rawBands.size != 4 || rawBands.any { it.source != BandSource.PHYSICAL_SURFACE })) {
            return GeometryOutcome.Invalid(RejectReason.BAND_COUNT)
        }

        // 1. Konuma göre soldan sağa sırala
        val sorted = rawBands.sortedBy { it.xStart }

        // 2. Genişlik ve kenar oranına göre gürültü / uç işareti filtreleme
        val filtered = mutableListOf<BandObservation>()
        for (band in sorted) {
            val width = (band.xEndExclusive - band.xStart).toDouble()
            val widthRatio = width / roiWidth
            val startRatio = band.xStart / roiWidth
            val endRatio = band.xEndExclusive / roiWidth

            if (widthRatio < config.minWidthRatio || widthRatio > config.maxWidthRatio) {
                continue
            }
            if (startRatio < config.edgeMarginRatio || endRatio > (1.0 - config.edgeMarginRatio)) {
                continue
            }

            // Önceki kabul edilen bantla aşırı örtüşme kontrolü
            val prev = filtered.lastOrNull()
            if (prev != null) {
                val overlap = (prev.xEndExclusive - band.xStart).coerceAtLeast(0).toDouble()
                val minWidth = minOf(prev.xEndExclusive - prev.xStart, band.xEndExclusive - band.xStart).toDouble()
                if (minWidth > 0.0 && (overlap / minWidth) > config.maxOverlapRatio) {
                    // Daha yüksek kural skoruna sahip olanı koru
                    if (band.ruleScore > prev.ruleScore) {
                        filtered[filtered.lastIndex] = band
                    }
                    continue
                }
            }
            filtered.add(band)
        }

        // 3. Kesin 4 bant kuralı (eksik bandı tamamlama yok)
        if (filtered.size != 4 || (physical && sorted.zipWithNext().any { (a, b) ->
                a.xEndExclusive > b.xStart
            })
        ) {
            return GeometryOutcome.Invalid(RejectReason.BAND_COUNT)
        }

        // 4. Bantlar arası boşluk tutarlılığı
        for (i in 0 until filtered.size - 1) {
            val gapRatio = (filtered[i + 1].xStart - filtered[i].xEndExclusive) / roiWidth
            if (gapRatio < -config.maxOverlapRatio) {
                return GeometryOutcome.Invalid(RejectReason.BAND_COUNT)
            }
        }

        // 5. Renk belirsizliği kontrolü (0 veya >1 renk adayı varsa zorla etiketleme yok)
        val resolvedColors = mutableListOf<ResistorColor>()
        for (band in filtered) {
            if (band.colorCandidates.size != 1) {
                return GeometryOutcome.Invalid(RejectReason.COLOR_AMBIGUOUS)
            }
            resolvedColors.add(band.colorCandidates.first())
        }

        val leftGapRatio = (filtered[1].xStart - filtered[0].xEndExclusive) / roiWidth
        val rightGapRatio = (filtered[3].xStart - filtered[2].xEndExclusive) / roiWidth

        return GeometryOutcome.Valid(
            orderedBands = filtered,
            orderedColors = resolvedColors,
            leftGapRatio = leftGapRatio,
            rightGapRatio = rightGapRatio
        )
    }
}