package com.resfi.android.bands

import com.resfi.android.colors.ColorClassifier
import com.resfi.android.colors.ColorMethod
import com.resfi.android.contracts.BandObservation
import com.resfi.android.contracts.BandSource
import com.resfi.android.contracts.ResistorColor
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Verifies physical stripes after axis alignment. All x coordinates are in the original K2 ROI.
 * Geometry is derived before color classification, and the search has no target band count.
 */
internal class ResistorBandSurface(method: ColorMethod) {
    private val classifier = ColorClassifier(method = method)

    data class Result(val body: IntRange?, val bands: List<BandObservation>)
    class Hint(val body: IntRange, val top: IntArray, val bottom: IntArray, val intervals: List<Pair<Int, Int>>)

    private data class Surface(val top: Int, val bottom: Int) {
        val height get() = bottom - top
        val center get() = (top + bottom) / 2
    }

    private data class Stripe(val from: Int, val until: Int, val strength: Double)

    private data class Rgb(val r: Double, val g: Double, val b: Double) {
        val peak get() = maxOf(r, g, b)
        val chroma get() = peak - minOf(r, g, b)
        val light get() = 0.299 * r + 0.587 * g + 0.114 * b
        val clipped get() = peak >= 247 && chroma < 22

        fun distance(other: Rgb): Double {
            val l = 0.75 * (light - other.light)
            val rg = 0.65 * ((r - g) - (other.r - other.g))
            val gb = 0.55 * ((g - b) - (other.g - other.b))
            return sqrt(l * l + rg * rg + gb * gb)
        }
    }

    fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        proposals: List<BandObservation>,
        hint: Hint? = null
    ): Result {
        if (width < 24 || height < 12) return Result(null, emptyList())

        val leadGeometry = ResistorLeadSurface.estimate(pixels, width, height)
        val surface = if (leadGeometry == null) {
            outlinedSurface(pixels, width, height, hint)
        } else Array<Surface?>(width) { x ->
            if (x !in leadGeometry.columns) null else {
                val center = leadGeometry.center(x).roundToInt()
                val top = (center - leadGeometry.topDistance).coerceIn(0, height)
                val bottom = (center + leadGeometry.bottomDistance).coerceIn(0, height)
                if (bottom - top < 7) null else Surface(top, bottom)
            }
        }
        val body = surface.indices.filter { surface[it] != null }
            .let { columns ->
                if (columns.isEmpty()) return Result(null, emptyList())
                columns.first()..columns.last()
            }
        val bodyWidth = body.count()
        fun pixelOnAxis(x: Int, y: Int): Rgb {
            val sampleX = if (leadGeometry == null) x else
                (x - leadGeometry.slope * (y - leadGeometry.center(x))).roundToInt()
                    .coerceIn(0, width - 1)
            return rgb(pixels[y * width + sampleX])
        }
        fun sampleY(x: Int, fraction: Double): Int? {
            val column = surface[x] ?: return null
            if (leadGeometry == null) return column.top + (column.height * fraction).roundToInt()
            val center = leadGeometry.center(x)
            val radius = minOf(center - column.top, column.bottom - center) * 0.68
            return (center + radius * (fraction - 0.5) / 0.28).roundToInt().coerceIn(1, height - 2)
        }
        val rows = List(5) { row ->
            Array(width) { x ->
                sampleY(x, 0.22 + 0.14 * row)?.let { y ->
                    medianColor((-1..1).map { dy -> pixelOnAxis(x, y + dy) })
                }
            }
        }

        val step = (bodyWidth * 0.008).roundToInt().coerceIn(1, 4)
        val edges = findEdges(rows, body, step)
        val substrate = rows.map { dominantColor(it, body) }
        val maxWidth = (bodyWidth * 0.24).roundToInt()

        fun verify(from: Int, until: Int, soft: Boolean = false): Stripe? {
            if (until - from !in 2..maxWidth) return null
            val boundaryPairs = listOf(from - 1 to from, until - 1 to until)
            if (boundaryPairs.any { (a, b) ->
                    val left = surface.getOrNull(a) ?: return@any true
                    val right = surface.getOrNull(b) ?: return@any true
                    abs(left.height - right.height) > maxOf(left.height, right.height) * 0.35
                }
            ) return null
            val pad = (until - from) / 4
            val flank = minOf(step, (until - from) / 2)
            val offset = if (soft) minOf(step + 1, pad) else 0
            val evidence = rows.mapIndexedNotNull { row, profile ->
                val left = colorAt(profile, from - offset - flank, from - offset)
                val right = colorAt(profile, until + offset, until + offset + flank)
                val mid = colorAt(profile, from + pad, until - pad)
                val leading = colorAt(profile, from, from + flank)
                val trailing = colorAt(profile, until - flank, until)
                if (left == null || right == null || mid == null ||
                    leading == null || trailing == null
                ) return@mapIndexedNotNull null

                val leftContrast = mid.distance(left)
                val rightContrast = mid.distance(right)
                val contrast = minOf(leftContrast, rightContrast)
                // A stripe departs from the local surface on both sides. A
                // midpoint on a monotone shadow transition has little departure.
                val departure = leftContrast + rightContrast - left.distance(right)
                if (contrast < 11 || mid.distance(substrate[row]) < 10 ||
                    departure < minOf(8.0, contrast * 0.55)
                ) return@mapIndexedNotNull null
                if (!soft && (leading.distance(left) < 9 || trailing.distance(right) < 9 ||
                    maxOf(mid.distance(leading), mid.distance(trailing)) > maxOf(11.0, contrast * 0.65))
                ) return@mapIndexedNotNull null
                contrast
            }
            if (evidence.size < 3) return null
            return Stripe(from, until, evidence.sorted()[evidence.size / 2])
        }

        // Every neighboring edge pair, including pairs outside the legacy boxes.
        val candidates = edges.zipWithNext().mapNotNull { (left, right) -> verify(left, right) }
        val stripes = candidates.toMutableList()

        // A diffuse stripe can have a stable core without a single strong edge peak.
        // Scan the ceramic contrast over the whole measured body, then verify both flanks.
        val active = BooleanArray(width) { x ->
            x in body && rows.indices.count { index ->
                rows[index][x]?.distance(substrate[index])?.let { it >= 15 } == true
            } >= 3
        }
        var column = body.first
        while (column <= body.last) {
            if (!active[column]) {
                column++
                continue
            }
            val left = column
            while (column <= body.last && active[column]) column++
            val right = column
            val overlapping = stripes.filter { it.from < right && left < it.until }
            // A short false peak inside a single continuous stripe must not block it.
            if (overlapping.any {
                    it.from < left - step || it.until > right + step ||
                            it.until - it.from >= (right - left) * 0.65
                }
            ) continue
            val full = verify(left, right, soft = true) ?: continue
            stripes.removeAll(overlapping.toSet())
            stripes += full
        }

        // Projection and Lab fallbacks can recover intervals across a weak internal edge.
        // Snap to measured edges and apply the same surface tests before accepting.
        for (proposal in proposals) {
            val tolerance = maxOf(step, (proposal.xEndExclusive - proposal.xStart) / 4)
            val left = edges.minByOrNull { abs(it - proposal.xStart) } ?: continue
            val right = edges.minByOrNull { abs(it - proposal.xEndExclusive) } ?: continue
            if (abs(left - proposal.xStart) > tolerance ||
                abs(right - proposal.xEndExclusive) > tolerance ||
                stripes.any { it.from < right && left < it.until }
            ) continue
            verify(left, right)?.let(stripes::add)
        }

        // Defocus spreads a real transition over several columns. Search again
        // at a wider scale, without replacing resolved sharp stripes.
        val softEdges = findEdges(rows, body, step * 2 + 3, soft = true)
        for ((left, right) in softEdges.zipWithNext()) {
            if (stripes.any { it.from < right && left < it.until }) continue
            verify(left, right, soft = true)?.let(stripes::add)
        }

        // Independent Lab profile intervals can locate diffuse metallic transitions
        // whose boundaries lack a sharp peak. Verify both flanks in the surface rows.
        for ((left, right) in hint?.intervals.orEmpty()) {
            if (stripes.any { it.from < right && left < it.until }) continue
            verify(left, right, soft = true)?.let(stripes::add)
        }

        // A short, incoherent break within the same pigment can split the projection.
        // Keep adjacent bands with distinct core colors or a visible substrate gap.
        val merged = mutableListOf<Stripe>()
        for (stripe in stripes.sortedBy { it.from }) {
            val previous = merged.lastOrNull()
            if (previous != null && stripe.from - previous.until in 1..step &&
                rows.indices.count { index ->
                    val profile = rows[index]
                    val a = profile[(previous.from + previous.until) / 2]
                    val b = profile[(stripe.from + stripe.until) / 2]
                    val gap = colorAt(profile, previous.until, stripe.from)
                    a != null && b != null && gap != null &&
                            a.distance(b) < 7 && gap.distance(substrate[index]) > 10
                } >= 4
            ) {
                val combined = verify(previous.from, stripe.until)
                if (combined != null) {
                    merged[merged.lastIndex] = combined
                    continue
                }
            }
            merged += stripe
        }

        // A body running into the ROI boundary can hide an entire terminal stripe.
        val completeBody = body.first > 0 && body.last < width - 1
        val bands = merged.mapIndexedNotNull { index, stripe ->
            val before = merged.getOrNull(index - 1)?.until ?: body.first
            val after = merged.getOrNull(index + 1)?.from ?: (body.last + 1)
            val colors = if (completeBody) {
                val texture = measureTexture(stripe, before, after, ::sampleY, ::pixelOnAxis)
                classify(rows, substrate, stripe, step, before until after, texture)
            } else emptySet()
            val thickness = surface[(body.first + body.last) / 2]?.height ?: 0
            val nearShoulder = minOf(stripe.from - body.first, body.last + 1 - stripe.until) <=
                    maxOf(step * 2, (thickness * 0.46).roundToInt())
            if (completeBody && nearShoulder && colors.isEmpty() && rows.indices.count { index ->
                    val margin = (stripe.until - stripe.from) / 4
                    val core = colorAt(rows[index], stripe.from + margin, stripe.until - margin)
                        ?: return@count false
                    val ceramic = substrate[index]
                    val shade = core.light / maxOf(1.0, ceramic.light)
                    // A rounded shoulder can shade or brighten the same ceramic.
                    shade in 0.65..1.35 && core.distance(
                        Rgb(ceramic.r * shade, ceramic.g * shade, ceramic.b * shade)
                    ) < 10
                } >= 3
            ) return@mapIndexedNotNull null
            BandObservation(
                candidateId = "res_surface_${stripe.from}_${stripe.until}",
                xStart = stripe.from,
                xEndExclusive = stripe.until,
                colorCandidates = colors,
                ruleScore = if (colors.isEmpty()) 0.0 else
                    (stripe.strength / 45.0).coerceIn(0.0, if (colors.size == 1) 0.85 else 0.55),
                source = BandSource.PHYSICAL_SURFACE
            )
        }
        return Result(body, bands)
    }

    private fun outlinedSurface(
        pixels: IntArray, width: Int, height: Int, hint: Hint?
    ): Array<Surface?> {
        val primary = findSurface(pixels, width, height)
        val primaryWidth = primary.count { it != null }
        return if (hint != null && hint.body.count() > primaryWidth * 1.35 &&
            hint.body.count { primary[it] != null } >= primaryWidth * 0.7
        ) {
            // Use the independent Lab silhouette for geometry only.
            Array(width) { x ->
                if (x !in hint.body) null else {
                    val anchors = (maxOf(x - 14, hint.body.first)..minOf(x + 14, hint.body.last))
                        .filter { hint.top[it] >= 0 }
                    if (anchors.isEmpty()) primary[x] else {
                        val top = anchors.map { hint.top[it] }.sorted()[anchors.size / 2]
                        val bottom = anchors.map { hint.bottom[it] }.sorted()[anchors.size / 2]
                        Surface(top, bottom)
                    }
                }
            }
        } else primary
    }

    private fun findSurface(pixels: IntArray, width: Int, height: Int): Array<Surface?> {
        val rim = (height / 25).coerceIn(1, 12)
        fun background(x: Int, edge: Int, inward: Int): Rgb {
            val outer = medianColor((-1..1).map { dx ->
                rgb(pixels[edge * width + (x + dx).coerceIn(0, width - 1)])
            })
            val near = rgb(pixels[(edge + inward * rim) * width + x])
            val inner = rgb(pixels[(edge + inward * 2 * rim) * width + x])
            // A tight ROI can have only one visible background row. The
            // two inside samples may then both lie on the resistor.
            return if (outer.distance(near) > 12 && near.distance(inner) < 8) outer
            else medianColor(listOf(outer, near, inner))
        }

        val columns = Array(width) { x ->
            val top = background(x, 0, 1)
            val bottom = background(x, height - 1, -1)
            fun longestRun(isForeground: (Rgb) -> Boolean): Surface {
                var best = Surface(0, 0)
                var start = 0
                for (y in 0..height) {
                    if (y < height && isForeground(rgb(pixels[y * width + x]))) continue
                    if (y - start > best.height) best = Surface(start, y)
                    start = y + 1
                }
                return best
            }

            val strict = longestRun { it.distance(top) > 12 && it.distance(bottom) > 12 }
            // On textured backdrops one rim sample can resemble the paint.
            // Pool samples from both outer strips before judging that column.
            val outerRows = (1..(height / 8).coerceAtLeast(2) step 2)
                .flatMap { listOf(it - 1, height - it) }
            val pooled = medianColor(outerRows.flatMap { y ->
                (-2..2).map { dx -> rgb(pixels[y * width + (x + dx).coerceIn(0, width - 1)]) }
            })
            val relaxed = longestRun { it.distance(pooled) > 16 }
            if (strict.height < relaxed.height * 0.72 &&
                relaxed.top < height * 0.56 && relaxed.bottom > height * 0.44 &&
                relaxed.height < height * 0.90
            ) relaxed else strict
        }
        val typical = columns.map { it.height }.sorted()[(width * 0.85).toInt()]
        val minHeight = maxOf(7, (typical * 0.53).roundToInt())
        val surface = arrayOfNulls<Surface>(width)
        val maxHole = maxOf(3, (width * 0.11).roundToInt())
        var previous = -1
        for (x in columns.indices) {
            val next = columns[x]
            if (next.height < minHeight) continue
            surface[x] = next
            if (previous >= 0 && x - previous in 2..maxHole &&
                abs(columns[previous].center - next.center) <= typical * 0.20 &&
                abs(columns[previous].height - next.height) <= typical * 0.35
            ) {
                val left = columns[previous]
                for (i in previous + 1 until x) {
                    val t = (i - previous).toDouble() / (x - previous)
                    surface[i] = Surface(
                        (left.top + (next.top - left.top) * t).roundToInt(),
                        (left.bottom + (next.bottom - left.bottom) * t).roundToInt()
                    )
                }
            }
            previous = x
        }

        // Use the most substantial contiguous silhouette. Thin leads do not set its height.
        var best = IntRange.EMPTY
        var bestArea = 0
        var start = 0
        var area = 0
        for (x in 0..width) {
            val column = surface.getOrNull(x)
            if (column != null) {
                area += column.height
                continue
            }
            if (area > bestArea) {
                best = start until x
                bestArea = area
            }
            start = x + 1
            area = 0
        }
        if (best.count() < maxOf(18, width / 7)) return arrayOfNulls(width)
        return Array(width) { x -> if (x in best) surface[x] else null }
    }

    private fun findEdges(
        rows: List<Array<Rgb?>>, body: IntRange, step: Int, soft: Boolean = false
    ): List<Int> {
        val strength = DoubleArray(rows.first().size)
        for (x in body.first + 1..body.last) {
            for (window in 1..step) {
                val contrasts = rows.mapNotNull { row ->
                    val left = colorAt(row, x - window, x)
                    val right = colorAt(row, x, x + window)
                    if (left == null || right == null) null else left.distance(right)
                }
                if (contrasts.size != rows.size) continue
                val scale = sqrt(window.toDouble())
                val response = contrasts.sorted()[rows.size / 2] / if (soft) sqrt(scale) else scale
                strength[x] = maxOf(strength[x], response)
            }
        }

        // Keep separate peaks on either side of a thin stripe even when
        // their wider measurement windows overlap.
        val edges = mutableListOf<Int>()
        var x = body.first + 1
        while (x <= body.last) {
            val first = x
            val response = strength[x]
            while (x < body.last && strength[x + 1] == response) x++
            if (response >= 9 && response > strength[first - 1] &&
                response > strength.getOrElse(x + 1) { 0.0 }
            ) edges += (first + x) / 2
            x++
        }
        return edges
    }

    private fun dominantColor(row: Array<Rgb?>, body: IntRange): Rgb {
        val samples = body.step(maxOf(1, body.count() / 80)).mapNotNull { row[it] }
        val mode = samples.maxBy { center -> samples.count { center.distance(it) < 10 } }
        return medianColor(samples.filter { mode.distance(it) < 10 })
    }

    private data class Texture(val core: Double, val adjacent: Double)

    private fun measureTexture(
        stripe: Stripe,
        before: Int,
        after: Int,
        sampleY: (Int, Double) -> Int?,
        pixelOnAxis: (Int, Int) -> Rgb
    ): Texture? {
        val span = stripe.until - stripe.from
        if (span < 6) return null
        fun residuals(from: Int, until: Int): Double? {
            val values = mutableListOf<Double>()
            for (x in from until until) {
                val top = sampleY(x, 0.22) ?: continue
                val bottom = sampleY(x, 0.78) ?: continue
                for (y in top..bottom) {
                    val light = pixelOnAxis(x, y)
                    if (light.clipped) continue
                    val adjacent = (pixelOnAxis(x - 1, y).light + pixelOnAxis(x + 1, y).light +
                            pixelOnAxis(x, y - 1).light + pixelOnAxis(x, y + 1).light) * 0.25
                    values.add(abs(light.light - adjacent))
                }
            }
            if (values.size < 16) return null
            values.sort()
            return values[((values.size - 1) * 0.85).roundToInt()]
        }
        val trim = maxOf(2, (span * 0.25).roundToInt())
        val core = residuals(stripe.from + trim, stripe.until - trim) ?: return null
        val left = residuals(maxOf(before + 1, stripe.from - span / 2 - 2), stripe.from - 2) ?: return null
        val right = residuals(stripe.until + 2, minOf(after - 1, stripe.until + span / 2 + 2)) ?: return null
        return Texture(core, maxOf(left, right))
    }

    private fun classify(
        rows: List<Array<Rgb?>>, substrate: List<Rgb>, stripe: Stripe, step: Int,
        flanks: IntRange, texture: Texture?
    ): Set<ResistorColor> {
        val margin = (stripe.until - stripe.from) / 4
        val readings = rows.mapIndexedNotNull { index, row ->
            val color = colorAt(row, stripe.from + margin, stripe.until - margin, excludeGlare = true)
                ?: return@mapIndexedNotNull null
            val reference = substrate[index]
            fun ceramic(signedStep: Int, boundary: Int): Rgb? {
                return (0..2).mapNotNull { offset ->
                    val a = boundary + signedStep * offset
                    val b = a + signedStep
                    val from = minOf(a, b)
                    val until = maxOf(a, b)
                    if (from < flanks.first || until - 1 > flanks.last) return@mapNotNull null
                    colorAt(row, from, until, excludeGlare = true)?.let { candidate ->
                        candidate to candidate.distance(reference) + offset * 2.0
                    }
                }.minByOrNull { it.second }?.first
            }
            val left = ceramic(-step, stripe.from)
            val right = ceramic(step, stripe.until)
            if (left == null || right == null) {
                val bare = left ?: right ?: return@mapIndexedNotNull null
                return@mapIndexedNotNull if (bare.distance(reference) < 16) color to bare else null
            }
            // With touching stripes, one flank can be paint. Use the other flank
            // as the substrate if it matches the bare ceramic measured on this row.
            val background = when {
                left.distance(right) < 18 -> medianColor(listOf(left, right))
                left.distance(reference) < 16 -> left
                right.distance(reference) < 16 -> right
                // The aligned ceramic can shade across x. The shape check already
                // established departure on both sides, so a small flank mismatch is usable.
                left.distance(right) < 26 && minOf(left.distance(reference), right.distance(reference)) < 30 ->
                    medianColor(listOf(left, right))
                else -> return@mapIndexedNotNull null
            }
            color to background
        }
        if (readings.size < 3) return emptySet()
        val warm = readings.count { (c, _) ->
            val yellowHue = (c.g - c.b) / maxOf(1.0, c.r - c.b)
            c.r >= 80 && c.r >= c.g - 8 && c.g - c.b >= 20 && yellowHue in 0.43..1.06
        }
        // Gold paint can have an ordinary yellow RGB value. Require repeated
        // warm pigment evidence and fine local texture above both ceramic flanks.
        if (warm >= 3 && texture != null && texture.core >= 5.0 &&
            texture.core >= 2.0 * texture.adjacent + 1.0
        ) return setOf(ResistorColor.GOLD)

        val pigment = readings.mapNotNull { (color, background) -> pigmentEvidence(color, background) }
        val agreement = pigment.distinct().singleOrNull()
        if (agreement != null && pigment.size >= 3 && pigment.size * 4 >= readings.size * 3) {
            return setOf(agreement)
        }
        val neutral = readings.filter { (color, background) ->
            color.peak in 65.0..200.0 && color.chroma <= color.peak * 0.20 &&
                    color.light < background.light * 0.84 && background.chroma - color.chroma >= 22.0
        }
        if (neutral.size >= 4) {
            val relativeLights = neutral.map { (c, bg) -> c.light / maxOf(1.0, bg.light) }
            return if (texture != null && texture.core < 4.0 &&
                relativeLights.max() < 0.89 &&
                relativeLights.max() - relativeLights.min() < 0.20
            ) setOf(ResistorColor.GRAY)
            else setOf(ResistorColor.GRAY, ResistorColor.SILVER)
        }

        val opinions = readings.map { (color, background) ->
            val substrate = doubleArrayOf(background.b, background.g, background.r)
            val choices = classifier.classifyBandBgr(color.b, color.g, color.r, substrate)
                .candidates.toMutableSet()
            val relativeR = (color.r + 4) / (background.r + 4)
            val relativeG = (color.g + 4) / (background.g + 4)
            val relativeB = (color.b + 4) / (background.b + 4)

            val highestRatio = maxOf(relativeR, relativeG, relativeB)
            val ratioSpread = highestRatio - minOf(relativeR, relativeG, relativeB)
            val hue = (color.g - color.b) / maxOf(1.0, color.r - color.b)
            // A moderate proportional drop in every channel is also consistent with a cast shadow.
            if (highestRatio in 0.50..0.86 && ratioSpread < 0.08) return@map emptySet()
            if (choices.any { it == ResistorColor.BLACK || it == ResistorColor.BROWN }) {
                val neutralDrop = highestRatio < 0.50 && ratioSpread < 0.10 && color.peak < 120
                val warmDrop = relativeR > relativeG + 0.12 && relativeR > relativeB + 0.12 &&
                        color.r - color.g > 15 && color.r in 55.0..178.0 && hue in 0.13..0.58
                val pair = setOf(ResistorColor.BLACK, ResistorColor.BROWN)
                when {
                    neutralDrop && choices.all { it in pair } -> return@map setOf(ResistorColor.BLACK)
                    warmDrop && choices.all { it in pair } -> return@map setOf(ResistorColor.BROWN)
                    ResistorColor.BLACK in choices || (color.peak < 135 && highestRatio < 0.70) ->
                        choices.addAll(pair)
                }
            }
            if (choices.any { it == ResistorColor.RED || it == ResistorColor.ORANGE }) {
                // Compare the green component both within the stripe and against the
                // local substrate's channel ratios. Borderline hues stay selectable.
                val relativeHue = (relativeG - relativeB) / maxOf(0.01, relativeR - relativeB)
                if (color.r - color.b < 45 || relativeR - relativeB < 0.12 ||
                    (ResistorColor.RED in choices && (hue > 0.16 || relativeHue > 0.21)) ||
                    (ResistorColor.ORANGE in choices && (hue < 0.24 || relativeHue < 0.20))
                ) {
                    choices += ResistorColor.RED
                    choices += ResistorColor.ORANGE
                }
            }
            choices
        }
        val colors = opinions.flatten().toMutableSet()
        val warmUneven = readings.count { (c, _) -> c.r > c.g + 8 && c.g > c.b + 9 }
        val lightChanges = readings.map { (c, bg) -> c.light - bg.light }
        if (warmUneven >= 3 && lightChanges.max() - lightChanges.min() > 28 &&
            readings.count { (c, bg) -> c.distance(bg) > 15 } >= 3
        ) colors += ResistorColor.GOLD

        // A single RGB photo provides candidates for metal, not a definitive finish.
        if (ResistorColor.GOLD in colors && colors.size == 1) colors += ResistorColor.YELLOW
        if (ResistorColor.SILVER in colors && colors.size == 1) colors += ResistorColor.GRAY
        if (colors.size == 1 && opinions.count { it == colors } < 4) return emptySet()
        return colors
    }

    private fun pigmentEvidence(color: Rgb, ceramic: Rgb): ResistorColor? {
        val r = (color.r + 4) / (ceramic.r + 4)
        val g = (color.g + 4) / (ceramic.g + 4)
        val b = (color.b + 4) / (ceramic.b + 4)
        val hue = (color.g - color.b) / maxOf(1.0, color.r - color.b)
        val brightest = maxOf(r, g, b)
        val spread = brightest - minOf(r, g, b)
        return when {
            color.peak <= 75 && brightest < 0.40 && spread < 0.13 -> ResistorColor.BLACK
            color.g > color.r * 1.10 && color.g > color.b * 1.24 &&
                    g > r + 0.16 && g > b + 0.13 -> ResistorColor.GREEN
            minOf(color.r, color.b) - color.g > maxOf(10.0, color.peak * 0.16) &&
                    r > g + 0.08 && b > g + 0.14 -> ResistorColor.VIOLET
            color.b > color.g * 1.15 && color.r <= color.g + (color.b - color.g) * 0.20 &&
                    b > r + 0.20 && b > g + 0.14 -> ResistorColor.BLUE
            color.r - color.b > 90 && color.g - color.b > 45 && color.r >= color.g - 8 &&
                    hue in 0.74..1.04 && g > b + 0.25 -> ResistorColor.YELLOW
            color.r - color.g > 70 && hue in 0.0..0.16 &&
                    r > g + 0.25 && r > b + 0.25 -> ResistorColor.RED
            color.r in 55.0..178.0 && color.r - color.g > 19 && hue in 0.13..0.55 &&
                    r in 0.37..0.80 && r > g + 0.09 && r > b + 0.055 -> ResistorColor.BROWN
            else -> null
        }
    }

    private fun colorAt(
        row: Array<Rgb?>, from: Int, until: Int, excludeGlare: Boolean = false
    ): Rgb? {
        if (from < 0 || until > row.size || from >= until) return null
        val samples = (from until until).mapNotNull { row[it] }
            .filterNot { excludeGlare && it.clipped }
        if (samples.size * 2 <= until - from) return null
        return medianColor(samples)
    }

    private fun rgb(pixel: Int) = Rgb(
        (pixel ushr 16 and 255).toDouble(),
        (pixel ushr 8 and 255).toDouble(),
        (pixel and 255).toDouble()
    )

    private fun medianColor(samples: List<Rgb>): Rgb {
        if (samples.size == 1) return samples[0]
        fun median(values: List<Double>): Double {
            val sorted = values.sorted()
            return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) * 0.5
        }
        return Rgb(median(samples.map { it.r }), median(samples.map { it.g }), median(samples.map { it.b }))
    }
}
