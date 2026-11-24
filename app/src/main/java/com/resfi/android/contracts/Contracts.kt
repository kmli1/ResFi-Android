package com.resfi.android.contracts

import android.graphics.Bitmap
import android.graphics.Rect

/** Shared vocabulary: use English machine names; translate only in UI. */
enum class ResistorColor {
    BLACK, BROWN, RED, ORANGE, YELLOW, GREEN,
    BLUE, VIOLET, GRAY, WHITE, GOLD, SILVER
}

enum class InputMode { CARD, RESISTOR }
enum class BandSource { PROJECTION, PHYSICAL_SURFACE }
enum class ReadDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT }
enum class RejectReason {
    NO_OBJECT, MULTIPLE_OBJECTS, BLUR, UNDEREXPOSED, GLARE,
    BAND_COUNT, COLOR_AMBIGUOUS, DIRECTION_AMBIGUOUS,
    INVALID_CODE, UNSUPPORTED_CODE
}

/** Original bitmap before ROI extraction. Timestamp is monotonic within a scan session. */
data class FrameInput(
    val bitmap: Bitmap,
    val frameId: Long,
    val timestampMs: Long,
    val mode: InputMode = InputMode.CARD
) {
    init { require(frameId >= 0 && timestampMs >= 0) }
}

/**
 * ROI has a horizontally aligned long axis. Pixel coordinate origin is top-left.
 * `sourceBounds` is in original-frame coordinates, right/bottom exclusive.
 * Bitmap ownership and release strategy will be agreed before streaming support.
 */
data class NormalizedRoi(
    val bitmap: Bitmap,
    val sourceBounds: Rect,
    val rotationDegrees: Float,
    val frameId: Long
) {
    init { require(frameId >= 0 && rotationDegrees.isFinite()) }
}

/**
 * Band x range is [xStart, xEndExclusive) in NormalizedRoi coordinates.
 * Zero/multiple candidates represent ambiguity; never force a fourth band.
 * score is a rule score, NOT a model probability.
 */
data class BandObservation(
    val candidateId: String,
    val xStart: Int,
    val xEndExclusive: Int,
    val colorCandidates: Set<ResistorColor>,
    val ruleScore: Double,
    val source: BandSource = BandSource.PROJECTION
) {
    init {
        require(candidateId.isNotBlank())
        require(xStart >= 0 && xEndExclusive > xStart)
        require(ruleScore.isFinite() && ruleScore in 0.0..1.0)
    }
}

sealed interface ReadResult {
    data class Accepted(
        val orderedColors: List<ResistorColor>,
        val direction: ReadDirection,
        val resistanceOhm: Double,
        val tolerancePercent: Double
    ) : ReadResult {
        init {
            require(orderedColors.size == 4)
            require(resistanceOhm.isFinite() && resistanceOhm >= 0)
            require(tolerancePercent.isFinite() && tolerancePercent >= 0)
        }
    }
    data class Rejected(val reason: RejectReason) : ReadResult
}

sealed interface RoiOutcome {
    data class Found(val roi: NormalizedRoi) : RoiOutcome
    data class Rejected(val reason: RejectReason) : RoiOutcome
}

/** K1: ROI extractor; K2: band analyzer; K3: geometric validation and decoding. */
fun interface RoiExtractor {
    fun extract(frame: FrameInput): RoiOutcome
}
fun interface BandAnalyzer {
    fun analyze(roi: NormalizedRoi): List<BandObservation>
}
fun interface GeometryDecoder {
    fun decode(roi: NormalizedRoi, bands: List<BandObservation>): ReadResult
}
