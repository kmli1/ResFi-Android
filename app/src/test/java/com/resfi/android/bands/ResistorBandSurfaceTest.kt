package com.resfi.android.bands

import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.ReadDirection
import com.resfi.android.contracts.ReadResult
import com.resfi.android.contracts.ResistorColor
import com.resfi.android.decoder.ResistorDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResistorBandSurfaceTest {
    private val width = 300
    private val height = 100
    private val brown = Stripe(60, 74, 135, 73, 53)
    private val black = Stripe(94, 106, 42, 36, 30)
    private val gold = Stripe(156, 169, 165, 139, 78)
    private val orange = Stripe(232, 246, 236, 118, 26)

    @Test
    fun `four old boxes do not hide a terminal stripe`() {
        val physical = listOf(brown, black, gold, orange)
        val old = listOf(brown, black, gold, Stripe(186, 198, 0, 0, 0))
            .map { BandObservation("legacy_${it.from}", it.from, it.until, setOf(ResistorColor.BROWN), 1.0) }

        for (method in ColorMethod.entries) {
            val result = analyze(physical, method, proposals = old)
            assertEquals(30..269, result.body)
            assertEquals(physical.map { it.from to it.until }, result.bands.map { it.xStart to it.xEndExclusive })
            assertEquals(setOf(ResistorColor.ORANGE), result.bands.last().colorCandidates)
        }
    }

    @Test
    fun `an independently supported two pixel fifth stripe is retained`() {
        val physical = listOf(brown, black, gold, Stripe(194, 196, 43, 96, 185), orange)
        val result = analyze(physical, ColorMethod.HSV_RULE_BASED)
        assertEquals(physical.map { it.from to it.until }, result.bands.map { it.xStart to it.xEndExclusive })
    }

    @Test
    fun `synthetic ten kiloohm positions mirror and metal remains selectable`() {
        val physical = listOf(brown, black, orange.copy(from = 135, until = 149), gold.copy(from = 217, until = 231))
        for (method in ColorMethod.entries) {
            for (mirrored in listOf(false, true)) {
                val result = analyze(physical, method, mirrored)
                val ordered = if (mirrored) result.bands.reversed() else result.bands
                val expectedPositions = physical.map {
                    if (mirrored) (width - it.until) to (width - it.from) else it.from to it.until
                }
                assertEquals(expectedPositions, ordered.map { it.xStart to it.xEndExclusive })
                assertEquals(setOf(ResistorColor.BROWN), ordered[0].colorCandidates)
                assertEquals(setOf(ResistorColor.BLACK), ordered[1].colorCandidates)
                assertEquals(setOf(ResistorColor.ORANGE), ordered[2].colorCandidates)
                assertTrue(ordered[3].colorCandidates.toString(),
                    ResistorColor.GOLD in ordered[3].colorCandidates && ordered[3].colorCandidates.size > 1)
                val selected = result.bands.map { band ->
                    band.colorCandidates.singleOrNull() ?: ResistorColor.GOLD
                }
                val decoded = ResistorDecoder().decodeWithDirection(selected) as ReadResult.Accepted
                assertEquals(10_000.0, decoded.resistanceOhm, 0.0)
                assertEquals(5.0, decoded.tolerancePercent, 0.0)
                assertEquals(if (mirrored) ReadDirection.RIGHT_TO_LEFT else ReadDirection.LEFT_TO_RIGHT,
                    decoded.direction)
            }
        }
    }

    @Test
    fun `a clipped body cannot produce automatic colors`() {
        val pixels = image(listOf(brown, black, gold, orange), bodyStart = 0)
        val result = ResistorBandSurface(ColorMethod.HSV_RULE_BASED)
            .analyze(pixels, width, height, emptyList())
        assertEquals(0, result.body?.first)
        assertEquals(4, result.bands.size)
        assertTrue(result.bands.all { it.colorCandidates.isEmpty() })
    }

    @Test
    fun `saturation in a coherent stripe prevents color inference but preserves count`() {
        val white = Stripe(194, 204, 255, 255, 255)
        val physical = listOf(brown, black, gold, white, orange)
        val result = analyze(physical, ColorMethod.HSV_RULE_BASED)
        assertEquals(physical.map { it.from to it.until }, result.bands.map { it.xStart to it.xEndExclusive })
        assertTrue(result.bands.single { it.xStart == white.from }.colorCandidates.isEmpty())
    }

    @Test
    fun `soft focus preserves the centers of physical stripes`() {
        val physical = listOf(brown, black, gold, orange)
        val sharp = image(physical)
        val blurred = IntArray(sharp.size) { index ->
            val x = index % width
            val y = index / width
            val samples = (maxOf(0, x - 4)..minOf(width - 1, x + 4)).map { sharp[y * width + it] }
            fun channel(shift: Int) = samples.sumOf { it ushr shift and 255 } / samples.size
            rgb(channel(16), channel(8), channel(0))
        }
        val result = ResistorBandSurface(ColorMethod.HSV_RULE_BASED)
            .analyze(blurred, width, height, emptyList())
        val expectedCenters = physical.map { (it.from + it.until) / 2 }
        val actualCenters = result.bands.map { (it.xStart + it.xEndExclusive) / 2 }
        assertEquals(actualCenters.toString(), expectedCenters.size, actualCenters.size)
        assertTrue(actualCenters.toString(), expectedCenters.zip(actualCenters).all { (a, b) ->
            kotlin.math.abs(a - b) <= 3
        })
    }

    @Test
    fun `a step within a monotone shadow is not a stripe`() {
        val physical = listOf(brown, black, gold, orange.copy(from = 182, until = 196))
        val pixels = image(physical)
        for (y in 17 until 62) {
            for (x in 208 until 270) {
                val index = y * width + x
                val p = pixels[index]
                val shade = if (x < 224) 0.80 else 0.57
                fun channel(shift: Int) = ((p ushr shift and 255) * shade).toInt()
                pixels[index] = rgb(channel(16), channel(8), channel(0))
            }
        }
        val result = ResistorBandSurface(ColorMethod.HSV_RULE_BASED)
            .analyze(pixels, width, height, emptyList())
        assertEquals(physical.map { it.from to it.until }, result.bands.map { it.xStart to it.xEndExclusive })
    }

    @Test
    fun `a tight vertical crop with visible background preserves the stripes`() {
        val physical = listOf(brown, black, gold, orange)
        val pixels = image(physical).copyOfRange(16 * width, 63 * width)
        val result = ResistorBandSurface(ColorMethod.HSV_RULE_BASED)
            .analyze(pixels, width, 47, emptyList())
        assertEquals(physical.map { it.from to it.until }, result.bands.map { it.xStart to it.xEndExclusive })
    }

    @Test
    fun `visible leads recover different codes on a tilted body against a textured backdrop`() {
        val palette = listOf(
            Stripe(152, 166, 75, 170, 60) to ResistorColor.GREEN,
            Stripe(187, 203, 118, 60, 144) to ResistorColor.VIOLET,
            Stripe(226, 242, 229, 116, 27) to ResistorColor.ORANGE,
            Stripe(280, 293, 135, 73, 42) to ResistorColor.BROWN
        )
        val metal = listOf(
            Stripe(152, 165, 37, 115, 206) to ResistorColor.BLUE,
            Stripe(188, 201, 140, 135, 126) to ResistorColor.GRAY,
            Stripe(228, 243, 224, 54, 45) to ResistorColor.RED,
            Stripe(277, 292, 178, 135, 63) to ResistorColor.GOLD
        )
        for ((case, bands) in listOf(palette, metal).withIndex()) {
            for (method in ColorMethod.entries) for (mirror in listOf(false, true)) {
                val w = if (case == 0) 438 else 488
                val h = if (case == 0) 116 else 144
                val tilt = if (case == 0) 0.14 else -0.11
                val image = tiltedFixture(w, h, tilt, bands, mirror)
                val result = ResistorBandSurface(method).analyze(image, w, h, emptyList())
                val ordered = if (mirror) result.bands.asReversed() else result.bands
                val message = "$case $method mirror=$mirror body=${result.body} bands=$ordered"
                assertEquals(message, bands.size, ordered.size)
                for ((index, expected) in bands.withIndex()) {
                    val (stripe, pigment) = expected
                    val found = ordered[index]
                    val center = (found.xStart + found.xEndExclusive - 1) / 2.0
                    val expectedCenter = (stripe.from + stripe.until - 1) / 2.0
                    assertTrue(message, kotlin.math.abs((if (mirror) w - 1 - center else center) - expectedCenter) <= 3)
                    assertEquals(message, setOf(pigment), found.colorCandidates)
                }
            }
        }
    }

    @Test
    fun `a bright lead by itself is not a resistor body`() {
        val w = 438
        val h = 116
        val image = tiltedFixture(w, h, 0.12, emptyList(), mirror = false)
        assertTrue(ResistorBandSurface(ColorMethod.HSV_RULE_BASED)
            .analyze(image, w, h, emptyList()).bands.isEmpty())
    }

    private fun tiltedFixture(
        width: Int, height: Int, slope: Double,
        bands: List<Pair<Stripe, ResistorColor>>, mirror: Boolean
    ): IntArray {
        val intercept = height * (if (slope > 0) 0.24 else 0.75)
        return IntArray(width * height) { index ->
            val x = if (mirror) width - 1 - index % width else index % width
            val y = index / width
            val along = (x + slope * (y - intercept)) / (1 + slope * slope)
            val perpendicular = y - intercept - slope * along
            val endDistance = minOf(along - 129, 317 - along)
            val radius = 15 + minOf(8.0, endDistance.coerceAtLeast(0.0) * 0.7)
            val stripe = bands.firstOrNull { along >= it.first.from && along < it.first.until }
            when {
                bands.isNotEmpty() && endDistance >= 0 && kotlin.math.abs(perpendicular) <= radius -> {
                    val scale = 0.93 - kotlin.math.abs(perpendicular) * 0.007 +
                            (x / width.toDouble()) * 0.1
                    val glint = if (stripe?.second == ResistorColor.GOLD)
                        ((x * 23 + y * 37 + x * y * 7) % 43) - 21 else 0
                    fun lit(value: Int) = (value * scale + glint).toInt().coerceIn(0, 255)
                    rgb(lit(stripe?.first?.r ?: 224), lit(stripe?.first?.g ?: 181),
                        lit(stripe?.first?.b ?: 130))
                }
                kotlin.math.abs(perpendicular) <= 2.5 -> rgb(216, 211, 203)
                else -> {
                    val grain = (x * 13 + y * 17 + x * y * 3) % 28
                    rgb(133 + grain, 89 + grain, 58 + grain)
                }
            }
        }
    }

    private fun analyze(
        stripes: List<Stripe>,
        method: ColorMethod,
        mirrored: Boolean = false,
        proposals: List<BandObservation> = emptyList()
    ): ResistorBandSurface.Result {
        val original = image(stripes)
        val pixels = if (mirrored) IntArray(original.size) { i ->
            original[i / width * width + width - 1 - i % width]
        } else original
        return ResistorBandSurface(method).analyze(pixels, width, height, proposals)
    }

    private fun image(stripes: List<Stripe>, bodyStart: Int = 30) = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        val stripe = stripes.firstOrNull { x in it.from until it.until }
        when {
            x in bodyStart until 270 && y in 17 until 62 -> {
                val shade = if (stripe?.r == 255) 1.0 else 1.0 - kotlin.math.abs(y - 39) * 0.006
                // Metallic strip varies in brightness relative to the surrounding ceramic.
                val sheen = if (stripe?.r == gold.r) (y - 27) * 2 else 0
                rgb(
                    ((stripe?.r ?: 198) * shade).toInt() + sheen,
                    ((stripe?.g ?: 171) * shade).toInt() + sheen,
                    ((stripe?.b ?: 134) * shade).toInt() + sheen
                )
            }
            y in 38..41 -> rgb(142, 144, 148)
            else -> if (y < 39) rgb(231, 235, 239) else rgb(242, 239, 236)
        }
    }

    private fun rgb(r: Int, g: Int, b: Int) = (r shl 16) or (g shl 8) or b

    private data class Stripe(val from: Int, val until: Int, val r: Int, val g: Int, val b: Int)
}
