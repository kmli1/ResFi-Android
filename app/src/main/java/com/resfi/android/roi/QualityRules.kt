
package com.resfi.android.roi

import com.resfi.android.contracts.RejectReason

data class QualityMetrics(
    val blurVariance: Double,
    val darkFraction: Double,
    val glareFraction: Double
)

class QualityRules(
    private val minSharpness: Double = 80.0,
    private val maxDarkFraction: Double = 0.45,
    private val maxGlareFraction: Double = 0.15
) {
    fun evaluate(
        metrics: QualityMetrics
    ): Set<RejectReason> {

        require(metrics.blurVariance.isFinite() &&
                metrics.blurVariance >= 0.0)

        require(metrics.darkFraction in 0.0..1.0)
        require(metrics.glareFraction in 0.0..1.0)

        val reasons = mutableSetOf<RejectReason>()

        if (metrics.blurVariance < minSharpness) {
            reasons.add(RejectReason.BLUR)
        }

        if (metrics.darkFraction > maxDarkFraction) {
            reasons.add(RejectReason.UNDEREXPOSED)
        }

        if (metrics.glareFraction > maxGlareFraction) {
            reasons.add(RejectReason.GLARE)
        }

        return reasons
    }
}
