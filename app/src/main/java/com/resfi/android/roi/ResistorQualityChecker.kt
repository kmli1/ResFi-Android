
package com.resfi.android.roi

import android.graphics.Bitmap
import kotlin.math.roundToInt

class ResistorQualityChecker {

    private val checker = QualityChecker()

    fun measure(bitmap: Bitmap): QualityMetrics {

        require(
            !bitmap.isRecycled &&
                    bitmap.width > 0 &&
                    bitmap.height > 0
        )

        // 1. Mevcut ROI'nin keskinligini olc.
        val fullMetrics = checker.measure(bitmap)

        val w = bitmap.width
        val h = bitmap.height

        // Cok kucuk goruntulerde mevcut
        // kalite olcumune geri don.
        if (w < 80 || h < 32) {
            return fullMetrics
        }

        // 2. Yatay hizalanmis direncin
        // merkez bolgesini belirle.
        val x = (w * 0.15).roundToInt()
        val y = (h * 0.32).roundToInt()

        val cropWidth = (w * 0.70)
            .roundToInt()
            .coerceIn(1, w - x)

        val cropHeight = (h * 0.36)
            .roundToInt()
            .coerceIn(1, h - y)

        // 3. Arka planin buyuk kismini
        // disarida birakan merkezi bolge.
        val centerBitmap = Bitmap.createBitmap(
            bitmap,
            x,
            y,
            cropWidth,
            cropHeight
        )

        // 4. Merkezde karanlik ve cok
        // parlak piksel oranlarini hesapla.
        val centerMetrics = try {
            checker.measure(centerBitmap)
        } finally {
            if (centerBitmap !== bitmap) {
                centerBitmap.recycle()
            }
        }

        // 5. Keskinligi tum ROI'den,
        // pozlamayi merkez bolgeden al.
        return QualityMetrics(
            blurVariance = fullMetrics.blurVariance,
            darkFraction = centerMetrics.darkFraction,
            glareFraction = centerMetrics.glareFraction
        )
    }
}
