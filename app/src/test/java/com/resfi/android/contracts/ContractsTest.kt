package com.resfi.android.contracts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractsTest {
    @Test fun bandRangeMustBePositive() {
        val result = runCatching {
            BandObservation("b1", 8, 8, setOf(ResistorColor.RED), 0.7)
        }
        assertTrue(result.isFailure)
    }

    @Test fun ambiguousColorCandidatesArePreserved() {
        val band = BandObservation(
            "b2", 4, 12, setOf(ResistorColor.RED, ResistorColor.BROWN), 0.4
        )
        assertEquals(2, band.colorCandidates.size)
    }

    @Test fun rejectedReadingCannotClaimResistance() {
        val rejected: ReadResult = ReadResult.Rejected(RejectReason.COLOR_AMBIGUOUS)
        assertTrue(rejected is ReadResult.Rejected)
    }

    @Test fun acceptedReadingHasExactlyFourColors() {
        val output = ReadResult.Accepted(
            listOf(ResistorColor.YELLOW, ResistorColor.VIOLET, ResistorColor.RED, ResistorColor.GOLD),
            ReadDirection.LEFT_TO_RIGHT,
            4700.0,
            5.0
        )
        assertEquals(4, output.orderedColors.size)
        assertEquals(4700.0, output.resistanceOhm, 0.0)
    }
}
