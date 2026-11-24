package com.resfi.android.decoder

import com.resfi.android.contracts.ReadDirection
import com.resfi.android.contracts.ReadResult
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.ResistorColor

/** Rule-based decoder for four-band resistor codes (no learned model). */
class ResistorDecoder {
    private val digitMap = mapOf(
        ResistorColor.BLACK to 0,
        ResistorColor.BROWN to 1,
        ResistorColor.RED to 2,
        ResistorColor.ORANGE to 3,
        ResistorColor.YELLOW to 4,
        ResistorColor.GREEN to 5,
        ResistorColor.BLUE to 6,
        ResistorColor.VIOLET to 7,
        ResistorColor.GRAY to 8,
        ResistorColor.WHITE to 9
    )

    private val multiplierMap = mapOf(
        ResistorColor.SILVER to 0.01,
        ResistorColor.GOLD to 0.1,
        ResistorColor.BLACK to 1.0,
        ResistorColor.BROWN to 10.0,
        ResistorColor.RED to 100.0,
        ResistorColor.ORANGE to 1_000.0,
        ResistorColor.YELLOW to 10_000.0,
        ResistorColor.GREEN to 100_000.0,
        ResistorColor.BLUE to 1_000_000.0,
        ResistorColor.VIOLET to 10_000_000.0,
        ResistorColor.GRAY to 100_000_000.0,
        ResistorColor.WHITE to 1_000_000_000.0
    )

    private val supportedToleranceMap = mapOf(
        ResistorColor.BROWN to 1.0,
        ResistorColor.RED to 2.0,
        ResistorColor.GOLD to 5.0,
        ResistorColor.SILVER to 10.0
    )

    private val validButUnsupportedTolerances = setOf(
        ResistorColor.GREEN,
        ResistorColor.BLUE,
        ResistorColor.VIOLET,
        ResistorColor.GRAY
    )

    fun decodeWithDirection(
        colorsLeftToRight: List<ResistorColor>,
        leftGapRatio: Double = 0.0,
        rightGapRatio: Double = 0.0,
        gapAsymmetryThreshold: Double = 0.02
    ): ReadResult {
        if (colorsLeftToRight.size != 4) {
            return ReadResult.Rejected(RejectReason.BAND_COUNT)
        }

        val forward = evaluateSingleDirection(colorsLeftToRight, ReadDirection.LEFT_TO_RIGHT)
        val reverse = evaluateSingleDirection(colorsLeftToRight.asReversed(), ReadDirection.RIGHT_TO_LEFT)

        return when {
            forward is ReadResult.Accepted && reverse !is ReadResult.Accepted -> forward
            reverse is ReadResult.Accepted && forward !is ReadResult.Accepted -> reverse
            forward is ReadResult.Accepted && reverse is ReadResult.Accepted -> {
                val diff = rightGapRatio - leftGapRatio
                when {
                    diff > gapAsymmetryThreshold -> forward
                    diff < -gapAsymmetryThreshold -> reverse
                    else -> ReadResult.Rejected(RejectReason.DIRECTION_AMBIGUOUS)
                }
            }
            else -> {
                val fReason = (forward as ReadResult.Rejected).reason
                val rReason = (reverse as ReadResult.Rejected).reason
                if (fReason == RejectReason.UNSUPPORTED_CODE || rReason == RejectReason.UNSUPPORTED_CODE) {
                    ReadResult.Rejected(RejectReason.UNSUPPORTED_CODE)
                } else {
                    ReadResult.Rejected(RejectReason.INVALID_CODE)
                }
            }
        }
    }

    internal fun decodePhysical(
        colorsLeftToRight: List<ResistorColor>,
        spacingDirection: ReadDirection?
    ): ReadResult {
        val forward = evaluateSingleDirection(colorsLeftToRight, ReadDirection.LEFT_TO_RIGHT)
        val reverse = evaluateSingleDirection(colorsLeftToRight.asReversed(), ReadDirection.RIGHT_TO_LEFT)
        val viable = listOf(ReadDirection.LEFT_TO_RIGHT to forward, ReadDirection.RIGHT_TO_LEFT to reverse)
            .filter { (_, result) ->
                result is ReadResult.Accepted ||
                        (result is ReadResult.Rejected && result.reason == RejectReason.UNSUPPORTED_CODE)
            }

        if (viable.isEmpty()) return forward
        if (spacingDirection != null) {
            return viable.firstOrNull { it.first == spacingDirection }?.second
                ?: ReadResult.Rejected(RejectReason.DIRECTION_AMBIGUOUS)
        }
        return viable.singleOrNull()?.second ?: ReadResult.Rejected(RejectReason.DIRECTION_AMBIGUOUS)
    }

    fun evaluateSingleDirection(
        orderedColors: List<ResistorColor>,
        direction: ReadDirection
    ): ReadResult {
        if (orderedColors.size != 4) {
            return ReadResult.Rejected(RejectReason.BAND_COUNT)
        }

        val d1 = digitMap[orderedColors[0]]
            ?: return ReadResult.Rejected(RejectReason.INVALID_CODE)

        // Four-band resistor codes use a nonzero first significant digit.
        // Reject BLACK-BLACK-RED-GOLD instead of showing a misleading 0 Ohm result.
        if (d1 == 0) {
            return ReadResult.Rejected(RejectReason.INVALID_CODE)
        }

        val d2 = digitMap[orderedColors[1]]
            ?: return ReadResult.Rejected(RejectReason.INVALID_CODE)
        val mult = multiplierMap[orderedColors[2]]
            ?: return ReadResult.Rejected(RejectReason.INVALID_CODE)

        val tolColor = orderedColors[3]
        val tolerance = supportedToleranceMap[tolColor]
            ?: return if (tolColor in validButUnsupportedTolerances) {
                ReadResult.Rejected(RejectReason.UNSUPPORTED_CODE)
            } else {
                ReadResult.Rejected(RejectReason.INVALID_CODE)
            }

        val ohm = (10 * d1 + d2) * mult
        if (!ohm.isFinite() || ohm <= 0.0) {
            return ReadResult.Rejected(RejectReason.INVALID_CODE)
        }

        return ReadResult.Accepted(
            orderedColors = orderedColors,
            direction = direction,
            resistanceOhm = ohm,
            tolerancePercent = tolerance
        )
    }
}
