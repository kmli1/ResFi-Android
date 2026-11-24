package com.resfi.android.decoder

import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.BandSource
import com.resfi.android.contracts.ReadDirection
import com.resfi.android.contracts.GeometryDecoder
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.ReadResult
import com.resfi.android.geometry.BandGeometryValidator
import com.resfi.android.geometry.GeometryOutcome

/**
 * K3 ana giriş noktası: K2'den gelen BandObservation listesini geometrik olarak
 * doğrular, okuma yönünü çözer ve Ohm + tolerans değerini döndürür.
 */
class ResFiGeometryDecoder(
    private val validator: BandGeometryValidator = BandGeometryValidator(),
    private val decoder: ResistorDecoder = ResistorDecoder()
) : GeometryDecoder {

    override fun decode(roi: NormalizedRoi, bands: List<BandObservation>): ReadResult {
        return when (val geo = validator.validate(roi, bands)) {
            is GeometryOutcome.Invalid -> ReadResult.Rejected(geo.reason)
            is GeometryOutcome.Valid -> {
                if (geo.orderedBands.first().source == BandSource.PHYSICAL_SURFACE) {
                    val middleGap = (geo.orderedBands[2].xStart - geo.orderedBands[1].xEndExclusive) /
                            roi.bitmap.width.toDouble()
                    val left = geo.leftGapRatio
                    val right = geo.rightGapRatio
                    val spacing = when {
                        right - left > 0.02 && right >= 1.5 * maxOf(left, middleGap) ->
                            ReadDirection.LEFT_TO_RIGHT
                        left - right > 0.02 && left >= 1.5 * maxOf(right, middleGap) ->
                            ReadDirection.RIGHT_TO_LEFT
                        else -> null
                    }
                    decoder.decodePhysical(geo.orderedColors, spacing)
                } else {
                    decoder.decodeWithDirection(geo.orderedColors, geo.leftGapRatio, geo.rightGapRatio)
                }
            }
        }
    }
}

