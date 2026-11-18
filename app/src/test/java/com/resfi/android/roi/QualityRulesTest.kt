
package com.resfi.android.roi

import com.resfi.android.contracts.RejectReason
import org.junit.Assert.*
import org.junit.Test

class QualityRulesTest {

    private val rules = QualityRules()

    @Test
    fun goodImageShouldPass() {
        val metrics = QualityMetrics(
            blurVariance = 150.0,
            darkFraction = 0.10,
            glareFraction = 0.02
        )

        val result = rules.evaluate(metrics)

        assertTrue(result.isEmpty())
    }

    @Test
    fun blurryImageShouldBeRejected() {
        val metrics = QualityMetrics(
            blurVariance = 20.0,
            darkFraction = 0.10,
            glareFraction = 0.02
        )

        val result = rules.evaluate(metrics)

        assertTrue(RejectReason.BLUR in result)
    }

    @Test
    fun darkImageShouldBeRejected() {
        val metrics = QualityMetrics(
            blurVariance = 150.0,
            darkFraction = 0.75,
            glareFraction = 0.02
        )

        val result = rules.evaluate(metrics)

        assertTrue(
            RejectReason.UNDEREXPOSED in result
        )
    }

    @Test
    fun glareImageShouldBeRejected() {
        val metrics = QualityMetrics(
            blurVariance = 150.0,
            darkFraction = 0.10,
            glareFraction = 0.35
        )

        val result = rules.evaluate(metrics)

        assertTrue(RejectReason.GLARE in result)
    }

    @Test
    fun multipleProblemsShouldBeDetected() {
        val metrics = QualityMetrics(
            blurVariance = 15.0,
            darkFraction = 0.70,
            glareFraction = 0.30
        )

        val result = rules.evaluate(metrics)

        assertEquals(3, result.size)
    }
}
