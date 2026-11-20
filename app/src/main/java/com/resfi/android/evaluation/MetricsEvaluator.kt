package com.resfi.android.evaluation

import com.resfi.android.contracts.ReadResult
import com.resfi.android.contracts.ResistorColor
import kotlin.math.abs

data class EvaluationSample(
    val imageId: String,
    val isPositive: Boolean,
    val expectedColors: List<ResistorColor>? = null,
    val expectedOhm: Double? = null,
    val expectedTolerance: Double? = null,
    val predicted: ReadResult?,
    val hadProcessingError: Boolean = false
)

data class EvaluationSummary(
    val totalPositive: Int,
    val correctCount: Int,          // C
    val wrongCount: Int,            // W
    val rejectedCount: Int,         // R
    val errorCount: Int,            // E
    val exactCodeAccuracy: Double?, // C / N
    val wrongAcceptRate: Double?,   // W / N
    val rejectionRate: Double?,     // R / N
    val coverage: Double?,          // (C + W) / N
    val acceptedAccuracy: Double?,  // C / (C + W) - null if no accepts
    val totalNegative: Int,
    val negativeFalseAccepts: Int,
    val negativeFalseAcceptRate: Double?
)

class MetricsEvaluator {

    fun evaluate(samples: List<EvaluationSample>): EvaluationSummary {
        val positives = samples.filter { it.isPositive }
        val negatives = samples.filter { !it.isPositive }

        var c = 0
        var w = 0
        var r = 0
        var e = 0

        for (s in positives) {
            val pred = s.predicted
            if (s.hadProcessingError || pred == null) {
                e++
                continue
            }
            when (pred) {
                is ReadResult.Rejected -> r++
                is ReadResult.Accepted -> {
                    val colorMatch = s.expectedColors != null && pred.orderedColors == s.expectedColors
                    val ohmMatch = s.expectedOhm != null && abs(pred.resistanceOhm - s.expectedOhm) < 1e-3
                    val tolMatch = s.expectedTolerance != null && abs(pred.tolerancePercent - s.expectedTolerance) < 1e-3
                    if (colorMatch && ohmMatch && tolMatch) c++ else w++
                }
            }
        }

        val n = positives.size
        val acceptedTotal = c + w
        val negFalseAccepts = negatives.count { !it.hadProcessingError && it.predicted is ReadResult.Accepted }

        return EvaluationSummary(
            totalPositive = n,
            correctCount = c,
            wrongCount = w,
            rejectedCount = r,
            errorCount = e,
            exactCodeAccuracy = if (n > 0) c.toDouble() / n else null,
            wrongAcceptRate = if (n > 0) w.toDouble() / n else null,
            rejectionRate = if (n > 0) r.toDouble() / n else null,
            coverage = if (n > 0) acceptedTotal.toDouble() / n else null,
            acceptedAccuracy = if (acceptedTotal > 0) c.toDouble() / acceptedTotal else null,
            totalNegative = negatives.size,
            negativeFalseAccepts = negFalseAccepts,
            negativeFalseAcceptRate = if (negatives.isNotEmpty()) negFalseAccepts.toDouble() / negatives.size else null
        )
    }
}