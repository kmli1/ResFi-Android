package com.resfi.android.decoder

import com.resfi.android.contracts.BandObservation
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
            is GeometryOutcome.Valid -> decoder.decodeWithDirection(
                colorsLeftToRight = geo.orderedColors,
                leftGapRatio = geo.leftGapRatio,
                rightGapRatio = geo.rightGapRatio
            )
        }
    }
}

