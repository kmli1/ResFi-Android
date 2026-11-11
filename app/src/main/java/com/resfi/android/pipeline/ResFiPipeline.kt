package com.resfi.android.pipeline

import com.resfi.android.contracts.*

/**
 * Shared integration point, owned by K1 after reviews.
 * Never duplicate color logic or resistance math here.
 */
class ResFiPipeline(
    private val roiExtractor: RoiExtractor,
    private val bandAnalyzer: BandAnalyzer,
    private val geometryDecoder: GeometryDecoder
) {
    fun analyze(frame: FrameInput): ReadResult = when (val roiResult = roiExtractor.extract(frame)) {
        is RoiOutcome.Rejected -> ReadResult.Rejected(roiResult.reason)
        is RoiOutcome.Found -> {
            val bands = bandAnalyzer.analyze(roiResult.roi)
            geometryDecoder.decode(roiResult.roi, bands)
        }
    }
}
