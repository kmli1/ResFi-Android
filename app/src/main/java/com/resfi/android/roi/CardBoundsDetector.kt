
package com.resfi.android.roi

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * ResFi - K1 Kart Siniri Tespiti
 *
 * Yontem A: Canny kenar tespiti
 * Yontem B: Arka plan renk farki
 * Yontem C: HSV beyaz kart maskesi
 *
 * Beyaz kart icin gercek dortgen koseleri onceliklidir.
 * Guvenilir dortgen yoksa mevcut genel yontemler
 * yedek olarak kullanilir.
 *
 * K1, MainActivity ve CardRoiExtractor ile uyumludur.
 */
class CardBoundsDetector {

    private data class Candidate(
        val corners: Array<Point>,
        val score: Double,
        val geometry: String
    )

    /**
     * Mevcut MainActivity ile uyumlu
     * dikdortgen ROI sinirlari.
     */
    fun detect(bitmap: Bitmap): Rect? {

        val corners = detectCorners(bitmap)
            ?: return null

        val left = floor(
            corners.minOf { it.x }
        ).toInt().coerceIn(
            0,
            bitmap.width - 1
        )

        val top = floor(
            corners.minOf { it.y }
        ).toInt().coerceIn(
            0,
            bitmap.height - 1
        )

        val right = ceil(
            corners.maxOf { it.x }
        ).toInt().coerceIn(
            left + 1,
            bitmap.width
        )

        val bottom = ceil(
            corners.maxOf { it.y }
        ).toInt().coerceIn(
            top + 1,
            bitmap.height
        )

        return Rect(
            left,
            top,
            right,
            bottom
        )
    }

    /**
     * Kartin dort kosesini bulur.
     *
     * Donen koseler CardPerspectiveNormalizer
     * tarafindan siralanir.
     */
    fun detectCorners(
        bitmap: Bitmap
    ): Array<Point>? {

        if (
            bitmap.width < 32 ||
            bitmap.height < 32
        ) {
            Log.w(
                "ResFiK1",
                "Goruntu kart tespiti icin cok kucuk"
            )
            return null
        }

        val safe = bitmap.copy(
            Bitmap.Config.ARGB_8888,
            false
        ) ?: return null

        val rgba = Mat()
        val rgb = Mat()
        val gray = Mat()
        val blurred = Mat()
        val edges = Mat()
        val background = Mat()
        val difference = Mat()
        val foreground = Mat()
        val hsv = Mat()
        val whiteMask = Mat()

        try {

            // ----------------------------------
            // 1. Bitmap -> OpenCV
            // ----------------------------------

            Utils.bitmapToMat(
                safe,
                rgba
            )

            Imgproc.cvtColor(
                rgba,
                rgb,
                Imgproc.COLOR_RGBA2RGB
            )

            Imgproc.cvtColor(
                rgba,
                gray,
                Imgproc.COLOR_RGBA2GRAY
            )

            val w = gray.cols()
            val h = gray.rows()

            val imageArea = w.toDouble() * h

            // ----------------------------------
            // 2. Gurultu azaltma
            // ----------------------------------

            Imgproc.GaussianBlur(
                gray,
                blurred,
                Size(5.0, 5.0),
                0.0
            )

            // ----------------------------------
            // 3. YONTEM A: Canny
            // ----------------------------------

            Imgproc.Canny(
                blurred,
                edges,
                50.0,
                140.0
            )

            val edgeKernel =
                Imgproc.getStructuringElement(
                    Imgproc.MORPH_RECT,
                    Size(3.0, 3.0)
                )

            try {

                Imgproc.morphologyEx(
                    edges,
                    edges,
                    Imgproc.MORPH_CLOSE,
                    edgeKernel
                )

            } finally {
                edgeKernel.release()
            }

            // ----------------------------------
            // 4. YONTEM B: Arka plan farki
            // ----------------------------------

            val samples = listOf(
                gray.get(0, 0)[0],
                gray.get(0, w - 1)[0],
                gray.get(h - 1, 0)[0],
                gray.get(h - 1, w - 1)[0]
            ).sorted()

            val backgroundLevel =
                (samples[1] + samples[2]) / 2.0

            background.create(
                gray.size(),
                gray.type()
            )

            background.setTo(
                Scalar(backgroundLevel)
            )

            Core.absdiff(
                gray,
                background,
                difference
            )

            Imgproc.threshold(
                difference,
                foreground,
                35.0,
                255.0,
                Imgproc.THRESH_BINARY
            )

            val generalKernelSize = (
                    minOf(w, h) * 0.08
                    ).roundToInt().coerceIn(3, 61)

            val generalOddSize =
                if (generalKernelSize % 2 == 0) {
                    generalKernelSize + 1
                } else {
                    generalKernelSize
                }

            val generalKernel =
                Imgproc.getStructuringElement(
                    Imgproc.MORPH_ELLIPSE,
                    Size(
                        generalOddSize.toDouble(),
                        generalOddSize.toDouble()
                    )
                )

            try {

                Imgproc.morphologyEx(
                    foreground,
                    foreground,
                    Imgproc.MORPH_CLOSE,
                    generalKernel
                )

            } finally {
                generalKernel.release()
            }

            // ----------------------------------
            // 5. YONTEM C: Beyaz kart tespiti
            // ----------------------------------

            Imgproc.cvtColor(
                rgb,
                hsv,
                Imgproc.COLOR_RGB2HSV
            )

            // OpenCV HSV:
            // H: 0..180
            // S: 0..255
            // V: 0..255
            //
            // Beyaz / acik gri kart:
            // Dusuk doygunluk ve yuksek parlaklik.

            Core.inRange(
                hsv,
                Scalar(0.0, 0.0, 145.0),
                Scalar(180.0, 75.0, 255.0),
                whiteMask
            )

            // Kart uzerindeki renk bantlari
            // beyaz maskede bosluk olusturur.
            //
            // Yatay kapama bu bosluklari
            // birlestirmeye yardimci olur.

            val closeWidth = (
                    w * 0.12
                    ).roundToInt().coerceIn(9, 151)

            val closeHeight = (
                    h * 0.045
                    ).roundToInt().coerceIn(3, 41)

            val paperWidth =
                if (closeWidth % 2 == 0) {
                    closeWidth + 1
                } else {
                    closeWidth
                }

            val paperHeight =
                if (closeHeight % 2 == 0) {
                    closeHeight + 1
                } else {
                    closeHeight
                }

            val paperKernel =
                Imgproc.getStructuringElement(
                    Imgproc.MORPH_RECT,
                    Size(
                        paperWidth.toDouble(),
                        paperHeight.toDouble()
                    )
                )

            try {

                Imgproc.morphologyEx(
                    whiteMask,
                    whiteMask,
                    Imgproc.MORPH_CLOSE,
                    paperKernel
                )

            } finally {
                paperKernel.release()
            }

            // ----------------------------------
            // 6. Adaylari bul
            // ----------------------------------

            // Beyaz kart icin gercek dortgen
            // olmasini zorunlu tutuyoruz.
            //
            // Boylece beyaz arka plan parcasi
            // kolayca kart sayilmasin.

            val paperCandidate = findCandidate(
                binary = whiteMask,
                imageArea = imageArea,
                requireQuadrilateral = true
            )

            val edgeCandidate = findCandidate(
                binary = edges,
                imageArea = imageArea
            )

            val foregroundCandidate = findCandidate(
                binary = foreground,
                imageArea = imageArea
            )

            // Beyaz kart icin uygun dortgen
            // varsa once onu kullan.
            //
            // Yoksa genel yontemlere don.

            val fallbackCandidate = listOfNotNull(
                edgeCandidate,
                foregroundCandidate
            ).maxByOrNull {
                it.score
            }

            val selected =
                paperCandidate ?: fallbackCandidate

            val selectedSource =
                if (paperCandidate != null) {
                    "WHITE_CARD"
                } else if (selected != null) {
                    "GENERAL_FALLBACK"
                } else {
                    "NONE"
                }

            // ----------------------------------
            // 7. Logcat tani kayitlari
            // ----------------------------------

            Log.d(
                "ResFiK1",
                "Card detection: " +
                        "paper=${paperCandidate?.geometry}, " +
                        "edge=${edgeCandidate?.geometry}, " +
                        "foreground=${foregroundCandidate?.geometry}, " +
                        "source=$selectedSource, " +
                        "selected=${selected?.geometry}"
            )

            Log.d(
                "ResFiK1",
                "White mask pixels=" +
                        Core.countNonZero(whiteMask)
            )

            if (selected != null) {

                Log.d(
                    "ResFiK1",
                    "Selected score=${selected.score}, " +
                            "corners=" +
                            selected.corners.joinToString {
                                "(${it.x.toInt()},${it.y.toInt()})"
                            }
                )

            } else {

                Log.w(
                    "ResFiK1",
                    "Kart icin uygun dortgen bulunamadi"
                )
            }

            return selected?.corners

        } finally {

            rgba.release()
            rgb.release()
            gray.release()
            blurred.release()
            edges.release()
            background.release()
            difference.release()
            foreground.release()
            hsv.release()
            whiteMask.release()

            safe.recycle()
        }
    }

    /**
     * Binary goruntudeki kart adaylarini arar.
     *
     * requireQuadrilateral = true:
     * Gercek dortgen bulunamazsa null doner.
     *
     * false:
     * minAreaRect yedegi kullanilabilir.
     */
    private fun findCandidate(
        binary: Mat,
        imageArea: Double,
        requireQuadrilateral: Boolean = false
    ): Candidate? {

        val working = binary.clone()
        val hierarchy = Mat()

        val contours =
            mutableListOf<MatOfPoint>()

        try {

            Imgproc.findContours(
                working,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            var best: Candidate? = null

            val imageWidth =
                binary.cols().toDouble()

            val imageHeight =
                binary.rows().toDouble()

            // ----------------------------------
            // Kontur adaylarini incele
            // ----------------------------------

            for (contour in contours) {

                val area =
                    Imgproc.contourArea(contour)

                if (
                    area < imageArea * 0.04 ||
                    area > imageArea * 0.90
                ) {
                    continue
                }

                val contour2f = MatOfPoint2f(
                    *contour.toArray()
                )

                val approx = MatOfPoint2f()

                try {

                    // ----------------------------------
                    // Dondurulmus dikdortgen
                    // ----------------------------------

                    val rect =
                        Imgproc.minAreaRect(contour2f)

                    val rectWidth =
                        rect.size.width

                    val rectHeight =
                        rect.size.height

                    if (
                        rectWidth <= 0.0 ||
                        rectHeight <= 0.0
                    ) {
                        continue
                    }

                    val aspectRatio =
                        maxOf(
                            rectWidth,
                            rectHeight
                        ) / minOf(
                            rectWidth,
                            rectHeight
                        )

                    if (
                        aspectRatio !in 1.4..8.0
                    ) {
                        continue
                    }

                    val rectangularity =
                        area / (rectWidth * rectHeight)

                    if (
                        rectangularity !in 0.45..1.10
                    ) {
                        continue
                    }

                    // ----------------------------------
                    // Gercek dort koseyi ara
                    // ----------------------------------

                    val perimeter =
                        Imgproc.arcLength(
                            contour2f,
                            true
                        )

                    if (perimeter <= 0.0) {
                        continue
                    }

                    Imgproc.approxPolyDP(
                        contour2f,
                        approx,
                        perimeter * 0.025,
                        true
                    )

                    val polygonPoints =
                        approx.toArray()

                    var validQuadrilateral = false

                    if (polygonPoints.size == 4) {

                        val polygon = MatOfPoint(
                            *polygonPoints
                        )

                        try {

                            val polygonArea =
                                Imgproc.contourArea(
                                    polygon
                                )

                            validQuadrilateral =
                                Imgproc.isContourConvex(
                                    polygon
                                ) &&
                                        polygonArea >= area * 0.75 &&
                                        polygonArea <= area * 1.20

                        } finally {
                            polygon.release()
                        }
                    }

                    // Beyaz kart modunda yalnizca
                    // gercek dortgen kabul edilir.

                    if (
                        requireQuadrilateral &&
                        !validQuadrilateral
                    ) {
                        continue
                    }

                    // ----------------------------------
                    // Kullanilacak koseleri belirle
                    // ----------------------------------

                    val detectedCorners: Array<Point>
                    val geometry: String

                    if (validQuadrilateral) {

                        detectedCorners = polygonPoints
                        geometry = "approxPolyDP"

                    } else {

                        detectedCorners =
                            Array(4) { Point() }

                        rect.points(
                            detectedCorners
                        )

                        geometry = "minAreaRect"
                    }

                    // ----------------------------------
                    // Sinir kontrolu
                    // ----------------------------------

                    val outsideImage =
                        detectedCorners.any {

                            it.x < -2.0 ||
                                    it.y < -2.0 ||
                                    it.x > imageWidth + 2.0 ||
                                    it.y > imageHeight + 2.0
                        }

                    if (outsideImage) {
                        continue
                    }

                    // ----------------------------------
                    // Kartin merkezini hesapla
                    // ----------------------------------

                    val centerX =
                        detectedCorners
                            .map { it.x }
                            .average()

                    val centerY =
                        detectedCorners
                            .map { it.y }
                            .average()

                    val dx = (
                            centerX - imageWidth / 2.0
                            ) / imageWidth

                    val dy = (
                            centerY - imageHeight / 2.0
                            ) / imageHeight

                    val centerPenalty = sqrt(
                        dx * dx + dy * dy
                    )

                    val centerWeight = (
                            1.0 - 0.45 * centerPenalty
                            ).coerceIn(0.60, 1.0)

                    // ----------------------------------
                    // Geometri puani
                    // ----------------------------------

                    val geometryWeight =
                        if (validQuadrilateral) {
                            1.5
                        } else {
                            0.75
                        }

                    val score =
                        area *
                                rectangularity *
                                centerWeight *
                                geometryWeight

                    if (
                        best == null ||
                        score > best.score
                    ) {

                        best = Candidate(
                            corners = detectedCorners,
                            score = score,
                            geometry = geometry
                        )
                    }

                } finally {

                    contour2f.release()
                    approx.release()
                }
            }

            return best

        } finally {

            contours.forEach {
                it.release()
            }

            hierarchy.release()
            working.release()
        }
    }
}
