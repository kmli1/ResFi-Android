
package com.resfi.android.roi

import android.graphics.Rect

import com.resfi.android.contracts.FrameInput
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.RoiExtractor
import com.resfi.android.contracts.RoiOutcome

class CardRoiExtractor : RoiExtractor {

    private val detector = CardBoundsDetector()
    private val normalizer = CardPerspectiveNormalizer()

    override fun extract(frame: FrameInput): RoiOutcome {

        val bitmap = frame.bitmap

        if (bitmap.isRecycled ||
            bitmap.width < 32 ||
            bitmap.height < 32
        ) {
            return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )
        }

        // 1. Kartin orijinal koordinatlarini bul.
        val bounds = detector.detect(bitmap)
            ?: return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )

        val left = bounds.left.coerceIn(
            0, bitmap.width - 1
        )

        val top = bounds.top.coerceIn(
            0, bitmap.height - 1
        )

        val right = bounds.right.coerceIn(
            left + 1, bitmap.width
        )

        val bottom = bounds.bottom.coerceIn(
            top + 1, bitmap.height
        )

        // 2. Perspektif duzeltmeyi
        // orijinal fotoğraf uzerinde uygula.
        val aligned = normalizer.normalize(bitmap)
            ?: return RoiOutcome.Rejected(
                RejectReason.NO_OBJECT
            )

        // 3. K2 icin ortak cikti olustur.
        return RoiOutcome.Found(
            NormalizedRoi(
                bitmap = aligned.bitmap,
                sourceBounds = Rect(
                    left,
                    top,
                    right,
                    bottom
                ),
                rotationDegrees =
                    aligned.angleDegrees.toFloat(),
                frameId = frame.frameId
            )
        )
    }
}
