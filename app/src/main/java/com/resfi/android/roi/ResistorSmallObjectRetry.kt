package com.resfi.android.roi

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import com.resfi.android.contracts.FrameInput
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.RoiExtractor
import com.resfi.android.contracts.RoiOutcome
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.RotatedRect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Önce mevcut çıkarıcı tam karede çalışır.
 * NO_OBJECT dönerse mevcut iki merkez kırpması denenir.
 * Bu denemeler de gövde bulamazsa tam karede küçük direnç aranır.
 */
class ResistorSmallObjectRetry(
    private val baseExtractor: RoiExtractor = ResistorRoiExtractor()
) : RoiExtractor {

    companion object {
        private const val TAG = "ResFiSmallROI"
        private val CROP_FRACTIONS = doubleArrayOf(0.72, 0.56)
    }

    override fun extract(frame: FrameInput): RoiOutcome {
        val original = baseExtractor.extract(frame)

        if (
            original !is RoiOutcome.Rejected ||
            original.reason != RejectReason.NO_OBJECT
        ) {
            Log.d(TAG, "KEEP_BASE result=${original.javaClass.simpleName}")
            return original
        }

        val bitmap = frame.bitmap
        if (bitmap.width < 128 || bitmap.height < 128) return original

        for (fraction in CROP_FRACTIONS) {
            val cropWidth = (bitmap.width * fraction)
                .roundToInt()
                .coerceIn(64, bitmap.width)

            val cropHeight = (bitmap.height * fraction)
                .roundToInt()
                .coerceIn(64, bitmap.height)

            val left = (bitmap.width - cropWidth) / 2
            val top = (bitmap.height - cropHeight) / 2

            val cropped = Bitmap.createBitmap(
                bitmap, left, top, cropWidth, cropHeight
            )

            Log.d(
                TAG,
                "RETRY fraction=$fraction crop=${cropWidth}x${cropHeight} " +
                        "offset=$left,$top"
            )

            val retry = try {
                baseExtractor.extract(frame.copy(bitmap = cropped))
            } catch (e: Exception) {
                Log.w(TAG, "Retry failed fraction=$fraction", e)
                null
            }

            if (retry is RoiOutcome.Found) {
                val local = retry.roi.sourceBounds
                val mapped = Rect(
                    (local.left + left).coerceIn(0, bitmap.width - 1),
                    (local.top + top).coerceIn(0, bitmap.height - 1),
                    (local.right + left).coerceIn(1, bitmap.width),
                    (local.bottom + top).coerceIn(1, bitmap.height)
                )

                Log.d(TAG, "FOUND fraction=$fraction sourceBounds=$mapped")
                return RoiOutcome.Found(retry.roi.copy(sourceBounds = mapped))
            }
        }

        Log.d(
            TAG,
            "NO_OBJECT: base and center retries failed; checking full-frame recovery"
        )

        return try {
            SmallBodyRecoveryExtractor().extract(frame)
        } catch (error: Exception) {
            Log.w(TAG, "Full-frame recovery failed", error)
            original
        }
    }
}

private class SmallBodyRecoveryExtractor : RoiExtractor {

    private val detector = SmallBodyRecoveryDetector()

    override fun extract(frame: FrameInput): RoiOutcome {
        val source = frame.bitmap
        val candidates = detector.candidates(source)

        if (candidates.size != 1) {
            val reason = if (candidates.isEmpty()) {
                RejectReason.NO_OBJECT
            } else {
                RejectReason.MULTIPLE_OBJECTS
            }

            Log.d(
                "ResFiROI",
                "candidates=${candidates.size} reason=$reason frame=${frame.frameId}"
            )
            return RoiOutcome.Rejected(reason)
        }

        val body = candidates.single()

        // Tolerans bandı dahil gövde uçlarını korumak için pay bırak.
        val width = ceil(
            body.length + 1 + 2 * max(2.0, body.length * 0.04)
        ).toInt()

        val height = ceil(
            body.thickness + 1 + 2 * max(2.0, body.thickness * 0.12)
        ).toInt()

        val cx = body.rect.center.x.toFloat()
        val cy = body.rect.center.y.toFloat()
        val angle = ((body.angle + 270.0) % 180.0 - 90.0).toFloat()

        // Gövde eksenini yataya çevir. Elektriksel okuma yönünü K3 belirler.
        val sourceToRoi = Matrix().apply {
            setRotate(-angle, cx, cy)
            postTranslate(width / 2f - cx, height / 2f - cy)
        }

        val roiToSource = Matrix()
        check(sourceToRoi.invert(roiToSource))

        val box = RectF(0f, 0f, width.toFloat(), height.toFloat())
        roiToSource.mapRect(box)

        val bounds = Rect()
        box.roundOut(bounds)
        check(bounds.intersect(0, 0, source.width, source.height))

        val samplingShader = BitmapShader(
            source,
            Shader.TileMode.CLAMP,
            Shader.TileMode.CLAMP
        )
        samplingShader.setLocalMatrix(sourceToRoi)

        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            shader = samplingShader
        }

        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(output).drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        Log.d(
            "ResFiROI",
            "body=$bounds axis=$angle normalized=${width}x$height"
        )

        return RoiOutcome.Found(
            NormalizedRoi(
                bitmap = output,
                sourceBounds = bounds,
                rotationDegrees = -angle,
                frameId = frame.frameId
            )
        )
    }
}

private class SmallBodyRecoveryDetector {

    internal data class Body(
        val rect: RotatedRect,
        val angle: Double,
        val length: Double,
        val thickness: Double,
        val score: Double
    )

    internal fun candidates(bitmap: Bitmap): List<Body> {
        val w = bitmap.width
        val h = bitmap.height
        if (min(w, h) < 16) return emptyList()

        val rgba = Mat()
        val rgb = Mat()
        val lab = Mat()
        val mask = Mat()
        val opened = Mat()
        val closed = Mat()
        val hierarchy = Mat()

        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)

            val pixels = ByteArray(w * h * 3)
            lab.get(0, 0, pixels)

            // Dört köşedeki örneklerden arka plan rengini tahmin et.
            val p = (min(w, h) / 24).coerceIn(2, 32)
            val corners = arrayOf(
                0 to 0,
                (w - p) to 0,
                0 to (h - p),
                (w - p) to (h - p)
            )

            val means = corners.map { (x, y) ->
                val patch = lab.submat(y, y + p, x, x + p)
                try {
                    Core.mean(patch).`val`
                } finally {
                    patch.release()
                }
            }

            val bg = IntArray(3) { c ->
                val values = means.map { it[c] }.sorted()
                ((values[1] + values[2]) / 2).roundToInt()
            }

            val threshold = if (bg[0] > 185) 20 else 30
            val binary = ByteArray(w * h)

            for (i in binary.indices) {
                val j = i * 3
                val diff = maxOf(
                    abs((pixels[j].toInt() and 255) - bg[0]),
                    abs((pixels[j + 1].toInt() and 255) - bg[1]),
                    abs((pixels[j + 2].toInt() and 255) - bg[2])
                )
                if (diff > threshold) binary[i] = 255.toByte()
            }

            mask.create(h, w, CvType.CV_8UC1)
            mask.put(0, 0, binary)

            val proposals = mutableListOf<Body>()

            // Her ölçek ilk maskeden başlar. Bir ölçekte kaybolan ince
            // gövde diğer ölçekte hâlâ değerlendirilebilir.
            for (size in intArrayOf(3, 7, 13)) {
                val kernel = Imgproc.getStructuringElement(
                    Imgproc.MORPH_ELLIPSE,
                    Size(size.toDouble(), size.toDouble())
                )
                val contours = mutableListOf<MatOfPoint>()

                try {
                    Imgproc.morphologyEx(mask, opened, Imgproc.MORPH_OPEN, kernel)
                    Imgproc.morphologyEx(opened, closed, Imgproc.MORPH_CLOSE, kernel)
                    Imgproc.findContours(
                        closed,
                        contours,
                        hierarchy,
                        Imgproc.RETR_EXTERNAL,
                        Imgproc.CHAIN_APPROX_SIMPLE
                    )

                    for (contour in contours) {
                        val area = Imgproc.contourArea(contour)
                        if (area < 90 || area > w.toDouble() * h * 0.80) continue

                        val points = MatOfPoint2f(*contour.toArray())
                        val rect = try {
                            Imgproc.minAreaRect(points)
                        } finally {
                            points.release()
                        }

                        val length = max(rect.size.width, rect.size.height)
                        val thickness = min(rect.size.width, rect.size.height)

                        if (length < 24 || thickness < 5) continue
                        if (length / thickness !in 1.6..12.0) continue

                        val fill = area / (length * thickness)
                        if (fill < 0.52) continue

                        val angle = rect.angle +
                                if (rect.size.width < rect.size.height) 90.0 else 0.0

                        val changes = transverseChanges(
                            pixels, w, h, rect.center, angle, length, thickness
                        )
                        if (changes < 2) continue

                        proposals.add(
                            Body(rect, angle, length, thickness, fill * min(changes, 8))
                        )
                    }
                } finally {
                    contours.forEach { it.release() }
                    kernel.release()
                }
            }

            // Farklı ölçeklerde aynı gövdeyi bulan konturları birleştir.
            val distinct = mutableListOf<Body>()
            for (body in proposals.sortedByDescending { it.score }) {
                if (distinct.none { sameBody(it, body) }) {
                    distinct.add(body)
                }
            }

            return distinct
        } finally {
            listOf(rgba, rgb, lab, mask, opened, closed, hierarchy).forEach {
                it.release()
            }
        }
    }

    private fun sameBody(a: Body, b: Body): Boolean {
        val radians = Math.toRadians(a.angle)
        val dx = a.rect.center.x - b.rect.center.x
        val dy = a.rect.center.y - b.rect.center.y

        val along = abs(dx * cos(radians) + dy * sin(radians))
        val across = abs(-dx * sin(radians) + dy * cos(radians))
        val axisSimilarity = abs(cos(Math.toRadians(a.angle - b.angle)))

        return along <= 0.25 * min(a.length, b.length) &&
                across <= 0.45 * min(a.thickness, b.thickness) &&
                axisSimilarity > 0.94
    }

    // Gövde boyunca üç paralel çizgi tara. En az iki çizgide birlikte
    // görülen geçişler gövde adayını destekler. Bant rengini K2 belirler.
    private fun transverseChanges(
        lab: ByteArray,
        w: Int,
        h: Int,
        center: Point,
        angle: Double,
        length: Double,
        thickness: Double
    ): Int {
        val radians = Math.toRadians(angle)
        val ux = cos(radians)
        val uy = sin(radians)
        val steps = (length * 0.84).roundToInt().coerceIn(12, 160)
        val last = IntArray(3)

        var changes = 0
        var wasEdge = false

        for (i in 0..steps) {
            val along = length * 0.84 * (i.toDouble() / steps - 0.5)
            var votes = 0

            for (row in 0..2) {
                val across = (row - 1) * thickness * 0.18
                val x = (center.x + along * ux - across * uy).roundToInt()
                val y = (center.y + along * uy + across * ux).roundToInt()

                if (x !in 0 until w || y !in 0 until h) return 0

                val k = (y * w + x) * 3
                if (i > 0) {
                    val j = last[row]
                    var delta = 0

                    for (c in 0..2) {
                        delta += abs(
                            (lab[k + c].toInt() and 255) -
                                    (lab[j + c].toInt() and 255)
                        )
                    }

                    if (delta >= 18) votes++
                }

                last[row] = k
            }

            val edge = votes >= 2
            if (edge && !wasEdge) changes++
            wasEdge = edge
        }

        return changes
    }
}