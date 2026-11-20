package com.resfi.android

import com.resfi.android.contracts.ReadDirection
import com.resfi.android.contracts.ReadResult
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.ResistorColor
import com.resfi.android.decoder.ResistorDecoder
import com.resfi.android.evaluation.EvaluationSample
import com.resfi.android.evaluation.MetricsEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryDecoderTest {

    private val decoder = ResistorDecoder()
    private val evaluator = MetricsEvaluator()

    @Test
    fun `sari mor kirmizi altin soldan saga 4700 ohm yuzde 5 cozer`() {
        val result = decoder.decodeWithDirection(
            colorsLeftToRight = listOf(
                ResistorColor.YELLOW,
                ResistorColor.VIOLET,
                ResistorColor.RED,
                ResistorColor.GOLD
            )
        )
        assertTrue(result is ReadResult.Accepted)
        val accepted = result as ReadResult.Accepted
        assertEquals(ReadDirection.LEFT_TO_RIGHT, accepted.direction)
        assertEquals(4700.0, accepted.resistanceOhm, 0.01)
        assertEquals(5.0, accepted.tolerancePercent, 0.01)
    }

    @Test
    fun `ters yerlestirilmis direnc sagdan sola dogru cozulur`() {
        // Sağdan sola okunduğunda: Kahverengi - Siyah - Kırmızı - Altın = 1000 Ohm %5
        val result = decoder.decodeWithDirection(
            colorsLeftToRight = listOf(
                ResistorColor.GOLD,
                ResistorColor.RED,
                ResistorColor.BLACK,
                ResistorColor.BROWN
            )
        )
        assertTrue(result is ReadResult.Accepted)
        val accepted = result as ReadResult.Accepted
        assertEquals(ReadDirection.RIGHT_TO_LEFT, accepted.direction)
        assertEquals(1000.0, accepted.resistanceOhm, 0.01)
        assertEquals(5.0, accepted.tolerancePercent, 0.01)
    }

    @Test
    fun `iki yon de gecerli ve bosluklar esitse DIRECTION_AMBIGUOUS doner`() {
        // Kahverengi - Siyah - Kahverengi - Kahverengi her iki yönden de 100 Ohm %1 okunur
        val result = decoder.decodeWithDirection(
            colorsLeftToRight = listOf(
                ResistorColor.BROWN,
                ResistorColor.BLACK,
                ResistorColor.BROWN,
                ResistorColor.BROWN
            ),
            leftGapRatio = 0.05,
            rightGapRatio = 0.05
        )
        assertTrue(result is ReadResult.Rejected)
        assertEquals(RejectReason.DIRECTION_AMBIGUOUS, (result as ReadResult.Rejected).reason)
    }

    @Test
    fun `eksik veya fazla bantta BAND_COUNT doner`() {
        val result = decoder.decodeWithDirection(
            colorsLeftToRight = listOf(
                ResistorColor.RED,
                ResistorColor.RED,
                ResistorColor.BROWN
            )
        )
        assertEquals(ReadResult.Rejected(RejectReason.BAND_COUNT), result)
    }

    @Test
    fun `hic kabul edilmeyen ornekte acceptedAccuracy sifira bolunmez null doner`() {
        val samples = listOf(
            EvaluationSample(
                imageId = "C01_S01_L1",
                isPositive = true,
                expectedColors = listOf(ResistorColor.YELLOW, ResistorColor.VIOLET, ResistorColor.RED, ResistorColor.GOLD),
                expectedOhm = 4700.0,
                expectedTolerance = 5.0,
                predicted = ReadResult.Rejected(RejectReason.BLUR)
            )
        )
        val summary = evaluator.evaluate(samples)
        assertEquals(1, summary.rejectedCount)
        assertNull(summary.acceptedAccuracy)
    }
}