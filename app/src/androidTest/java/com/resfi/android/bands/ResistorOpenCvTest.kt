package com.resfi.android.bands

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.util.Log
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.BandSource
import com.resfi.android.contracts.FrameInput
import com.resfi.android.contracts.InputMode
import com.resfi.android.contracts.NormalizedRoi
import com.resfi.android.contracts.ReadDirection
import com.resfi.android.contracts.ReadResult
import com.resfi.android.contracts.RejectReason
import com.resfi.android.contracts.ResistorColor
import com.resfi.android.contracts.RoiOutcome
import com.resfi.android.decoder.ResFiGeometryDecoder
import com.resfi.android.geometry.BandGeometryValidator
import com.resfi.android.geometry.GeometryConfig
import com.resfi.android.roi.ResistorSmallObjectRetry
import com.resfi.android.roi.ResistorSmartRoiRefiner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.android.OpenCVLoader
import kotlin.math.abs

class ResistorOpenCvTest {
    private val decoder = ResFiGeometryDecoder(
        validator = BandGeometryValidator(GeometryConfig(minWidthRatio = 0.009, edgeMarginRatio = 0.0))
    )

    private val brown = Stripe(60, 74, Color.rgb(135, 73, 53))
    private val black = Stripe(94, 106, Color.rgb(42, 36, 30))
    private val orange = Stripe(135, 149, Color.rgb(236, 118, 26))
    private val gold = Stripe(217, 231, Color.rgb(165, 139, 78), metallic = true)
    private val reference = listOf(brown, black, orange, gold)

    @Test
    fun comparesOldAndNewOnSyntheticRois() {
        assertTrue(OpenCVLoader.initLocal())
        val terminal = listOf(brown, black, gold.copy(from = 156, until = 169), orange.copy(from = 232, until = 246))
        val five = reference + Stripe(194, 196, Color.rgb(43, 96, 185))
        val pigmentOnly = reference.dropLast(1) + brown.copy(from = gold.from, until = gold.until)
        for (method in ColorMethod.entries) {
            for (mirror in listOf(false, true)) {
                val (roi, bands) = compare("reference_mirror_$mirror", reference, method, mirror)
                assertEquals(ReadResult.Rejected(RejectReason.COLOR_AMBIGUOUS), decoder.decode(roi, bands))
                val selected = bands.map { band ->
                    if (ResistorColor.GOLD in band.colorCandidates) {
                        band.copy(colorCandidates = setOf(ResistorColor.GOLD))
                    } else band
                }
                val decoded = decoder.decode(roi, selected) as ReadResult.Accepted
                assertEquals(10_000.0, decoded.resistanceOhm, 0.0)
                assertEquals(5.0, decoded.tolerancePercent, 0.0)
                assertEquals(if (mirror) ReadDirection.RIGHT_TO_LEFT else ReadDirection.LEFT_TO_RIGHT,
                    decoded.direction)
                Log.i(TAG, "reference confirmed gold result=$decoded")
                roi.bitmap.recycle()
            }

            val (terminalRoi, _) = compare("right_terminal", terminal, method)
            terminalRoi.bitmap.recycle()

            val (fiveRoi, fiveBands) = compare("thin_fifth", five, method)
            assertEquals(ReadResult.Rejected(RejectReason.BAND_COUNT), decoder.decode(fiveRoi, fiveBands))
            val projection = fiveBands.map { band ->
                val colors = if (ResistorColor.GOLD in band.colorCandidates) setOf(ResistorColor.GOLD)
                    else band.colorCandidates
                band.copy(source = BandSource.PROJECTION, colorCandidates = colors)
            }
            // The default card validator still filters narrow projection noise.
            val cardResult = ResFiGeometryDecoder().decode(fiveRoi, projection) as ReadResult.Accepted
            assertEquals(10_000.0, cardResult.resistanceOhm, 0.0)
            fiveRoi.bitmap.recycle()

            val (pigmentRoi, pigmentBands) = compare("pigment_only", pigmentOnly, method)
            val decoded = decoder.decode(pigmentRoi, pigmentBands) as ReadResult.Accepted
            assertEquals(10_000.0, decoded.resistanceOhm, 0.0)
            assertEquals(1.0, decoded.tolerancePercent, 0.0)
            pigmentRoi.bitmap.recycle()
        }
    }

    @Test
    fun k1KeepsBothEndsOfTheAlignedBody() {
        assertTrue(OpenCVLoader.initLocal())
        val outerStripes = listOf(
            gold.copy(from = 36, until = 50),
            brown.copy(from = 110, until = 124),
            black.copy(from = 176, until = 189),
            orange.copy(from = 252, until = 266)
        )
        for ((name, stripes) in listOf("reference" to reference, "outer_stripes" to outerStripes)) {
            val image = bitmap(stripes, mirror = false)
            val frame = FrameInput(image, frameId = 0, timestampMs = 0, mode = InputMode.RESISTOR)
            val outcome = ResistorSmallObjectRetry().extract(frame)
            assertTrue(outcome.toString(), outcome is RoiOutcome.Found)
            val initial = (outcome as RoiOutcome.Found).roi
            val roi = ResistorSmartRoiRefiner().refine(initial)
            val analyzer = ResistorBandAnalyzerV4()
            val before = analyzer.propose(roi).reviewed
            val after = analyzer.analyze(roi)
            Log.i(TAG, "K1 $name roi=${roi.bitmap.width}x${roi.bitmap.height} " +
                    "old=${describe(before)} ${decoder.decode(roi, before)} " +
                    "new=${describe(after)} ${decoder.decode(roi, after)}")

            assertEquals(4, after.size)
            val offset = stripes.first().from - after.first().xStart
            assertTrue("The K1 ROI must contain both ends of the synthetic body", offset < 30 && offset + roi.bitmap.width > 270)
            assertEquals(stripes.map { (it.from - offset) to (it.until - offset) },
                after.map { it.xStart to it.xEndExclusive })
            assertEquals(ReadResult.Rejected(RejectReason.COLOR_AMBIGUOUS), decoder.decode(roi, after))
            if (roi.bitmap !== initial.bitmap) roi.bitmap.recycle()
            initial.bitmap.recycle()
            image.recycle()
        }
    }

    private fun compare(
        name: String, stripes: List<Stripe>, method: ColorMethod, mirror: Boolean = false
    ): Pair<NormalizedRoi, List<BandObservation>> {
        val image = bitmap(stripes, mirror)
        val roi = NormalizedRoi(image, Rect(0, 0, WIDTH, HEIGHT), 0f, 0)
        val analyzer = ResistorBandAnalyzerV4(method)
        val before = analyzer.propose(roi).reviewed
        val after = analyzer.analyze(roi)
        Log.i(TAG, "$name $method roi=${WIDTH}x$HEIGHT old=${describe(before)} ${decoder.decode(roi, before)} " +
                "new=${describe(after)} ${decoder.decode(roi, after)}")
        val expected = stripes.sortedBy { it.from }.map {
            if (mirror) (WIDTH - it.until) to (WIDTH - it.from) else it.from to it.until
        }.sortedBy { it.first }
        assertEquals(expected, after.map { it.xStart to it.xEndExclusive })
        return roi to after
    }

    private fun describe(bands: List<BandObservation>) =
        bands.joinToString { "[${it.xStart},${it.xEndExclusive})=${it.colorCandidates}" }

    private fun bitmap(stripes: List<Stripe>, mirror: Boolean): Bitmap {
        val pixels = IntArray(WIDTH * HEIGHT) { index ->
            val x = index % WIDTH
            val y = index / WIDTH
            val sourceX = if (mirror) WIDTH - 1 - x else x
            val stripe = stripes.firstOrNull { sourceX in it.from until it.until }
            when {
                sourceX in 30 until 270 && y in 17 until 62 -> {
                    val shade = 1.0 - abs(y - 39) * 0.006
                    val sheen = if (stripe?.metallic == true) (y - 27) * 2 else 0
                    val color = stripe?.color ?: Color.rgb(198, 171, 134)
                    Color.rgb((Color.red(color) * shade).toInt() + sheen,
                        (Color.green(color) * shade).toInt() + sheen,
                        (Color.blue(color) * shade).toInt() + sheen)
                }
                y in 38..41 -> Color.rgb(142, 144, 148)
                y < 39 -> Color.rgb(231, 235, 239)
                else -> Color.rgb(242, 239, 236)
            }
        }
        return Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    }

    private data class Stripe(val from: Int, val until: Int, val color: Int, val metallic: Boolean = false)

    private companion object {
        const val TAG = "ResFiSyntheticTest"
        const val WIDTH = 300
        const val HEIGHT = 100
    }
}
