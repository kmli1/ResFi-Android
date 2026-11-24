package com.resfi.android.bands

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A second silhouette estimate for axial resistors whose leads are visible in the aligned ROI.
 * The fit requires independent support on both sides. A tight crop can use the pixel mask instead.
 */
internal object ResistorLeadSurface {
    data class Geometry(
        val columns: IntRange,
        val slope: Double,
        val intercept: Double,
        val topDistance: Int,
        val bottomDistance: Int
    ) {
        fun center(x: Int): Double = intercept + slope * x
    }

    private data class Ridge(val x: Int, val y: Int, val contrast: Double)
    private data class Axis(val slope: Double, val intercept: Double) {
        fun center(x: Int): Double = intercept + slope * x
    }
    private data class Fit(val left: List<Ridge>, val right: List<Ridge>, val support: Double)
    private data class Edge(val offset: Int, val strength: Double)

    fun estimate(pixels: IntArray, width: Int, height: Int): Geometry? {
        if (width < 64 || height < 22) return null
        val luma = DoubleArray(pixels.size) { index ->
            val p = pixels[index]
            0.299 * (p ushr 16 and 255) + 0.587 * (p ushr 8 and 255) + 0.114 * (p and 255)
        }
        val gap = (height * 0.09).roundToInt().coerceIn(3, 10)
        fun smoothLight(x: Int, y: Int) =
            (luma[(y - 1) * width + x] + luma[y * width + x] + luma[(y + 1) * width + x]) / 3.0

        fun ridge(x: Int, y: Int): Double {
            if (y !in (gap + 1) until (height - gap - 1)) return 0.0
            val p = pixels[y * width + x]
            val r = p ushr 16 and 255
            val g = p ushr 8 and 255
            val b = p and 255
            val peak = maxOf(r, g, b)
            if (peak < 85) return 0.0
            val neutral = minOf(r, g, b) / peak.toDouble()
            if (neutral < 0.64) return 0.0
            val level = smoothLight(x, y)
            val flanks = maxOf(smoothLight(x, y - gap), smoothLight(x, y + gap))
            return (level - flanks).coerceAtLeast(0.0) * (0.5 + neutral / 2)
        }

        val stride = (width / 72.0).roundToInt().coerceAtLeast(1)
        val left = mutableListOf<Ridge>()
        val right = mutableListOf<Ridge>()
        for (x in (width * 0.07).roundToInt()..(width * 0.93).toInt() step stride) {
            if (x > width * 0.33 && x < width * 0.67) continue
            var best = Ridge(x, 0, 0.0)
            for (y in (gap + 1) until (height - gap - 1)) {
                val strength = ridge(x, y)
                if (strength > best.contrast) best = Ridge(x, y, strength)
            }
            if (best.contrast >= 10) (if (x < width / 2) left else right).add(best)
        }
        val tolerance = maxOf(2.5, height * 0.035)
        val fit = fitAxis(left, right, tolerance) ?: return null
        val points = fit.left + fit.right
        val meanX = points.map { it.x }.average()
        val meanY = points.map { it.y }.average()
        val slope = points.sumOf { (it.x - meanX) * (it.y - meanY) } /
                points.sumOf { (it.x - meanX) * (it.x - meanX) }
        val axis = Axis(slope, meanY - slope * meanX)
        val radius = tolerance.roundToInt()
        val ridgeStrength = DoubleArray(width) { x ->
            val y = axis.center(x).roundToInt()
            (y - radius..y + radius).maxOf { ridge(x, it) }
        }
        val lead = BooleanArray(width) { x ->
            (maxOf(0, x - 2)..minOf(width - 1, x + 2)).count { ridgeStrength[it] > 10 } >= 3
        }
        val maxGap = (height * 0.11).roundToInt().coerceAtLeast(4)
        var leftEnd = fit.left[fit.left.size / 2].x
        var rightStart = fit.right[fit.right.size / 2].x
        var x = leftEnd + 1
        while (x < width * 0.8 && x - leftEnd <= maxGap) {
            if (lead[x]) leftEnd = x
            x++
        }
        x = rightStart - 1
        while (x > width * 0.2 && rightStart - x <= maxGap) {
            if (lead[x]) rightStart = x
            x--
        }
        val gapWidth = rightStart - leftEnd
        if (gapWidth < maxOf(18, height / 2) || gapWidth > width * 0.72) return null

        // Across the lead-free interval, the two edges of the ceramic run roughly
        // parallel to the axis. Estimate their offsets from many cross-sections.
        val window = (height * 0.04).roundToInt().coerceIn(2, 6)
        fun gradient(x: Int, y: Int): Double {
            if (y < window || y + window > height) return 0.0
            var light = 0.0
            var rg = 0
            var gb = 0
            for (i in 0 until window) {
                val a = pixels[(y - window + i) * width + x]
                val b = pixels[(y + i) * width + x]
                val dr = (a ushr 16 and 255) - (b ushr 16 and 255)
                val dg = (a ushr 8 and 255) - (b ushr 8 and 255)
                val db = (a and 255) - (b and 255)
                light += 0.299 * dr + 0.587 * dg + 0.114 * db
                rg += dr - dg
                gb += dg - db
            }
            val l = light * 0.75
            val a = rg * 0.65
            val b = gb * 0.55
            return sqrt(l * l + a * a + b * b) / window
        }
        val inset = (gapWidth * 0.12).roundToInt()
        val crossSections = (leftEnd + inset..rightStart - inset step
                (gapWidth / 70.0).roundToInt().coerceAtLeast(1)).toList()
        val maxOffset = (height * 0.52).toInt()
        val minOffset = maxOf(7, (height * 0.095).toInt())
        fun edgeProfile(sign: Int): DoubleArray {
            val strength = DoubleArray(maxOffset + 1)
            for (offset in minOffset..maxOffset) {
                strength[offset] = median(crossSections.map { col ->
                    gradient(col, axis.center(col).roundToInt() + sign * offset)
                })
            }
            return DoubleArray(strength.size) { i ->
                0.5 * strength[i] + 0.25 * (strength.getOrElse(i - 1) { 0.0 } +
                        strength.getOrElse(i + 1) { 0.0 })
            }
        }
        val upper = edgeProfile(-1)
        val lower = edgeProfile(1)
        var top = Edge(0, 0.0)
        var bottom = Edge(0, 0.0)
        var bestPair = 0.0
        for (a in minOffset..maxOffset) for (b in minOffset..maxOffset) {
            if (abs(a - b) > (a + b) * 0.23 || (a + b) > gapWidth * 0.78) continue
            val strength = upper[a] + lower[b]
            if (strength > bestPair) {
                top = Edge(a, upper[a])
                bottom = Edge(b, lower[b])
                bestPair = strength
            }
        }
        if (minOf(top.strength, bottom.strength) < 10 || bestPair < 26) return null

        val thickness = top.offset + bottom.offset
        val margin = (thickness * 0.42).roundToInt()
        val from = maxOf(0, leftEnd - margin)
        val until = minOf(width, rightStart + margin + 1)
        val search = (thickness * 0.14).roundToInt().coerceAtLeast(2)
        fun supportsShoulder(col: Int): Boolean {
            return listOf(-1 to top, 1 to bottom).all { (sign, edge) ->
                val strength = median((maxOf(0, col - 3)..minOf(width - 1, col + 3)).map { c ->
                    val normal = axis.center(c).roundToInt() + sign * edge.offset
                    (normal - search..normal + search).maxOf { gradient(c, it) }
                })
                strength > maxOf(13.0, edge.strength * 0.47)
            }
        }
        val strong = top.strength >= 24 && bottom.strength >= 24
        val first = if (strong) (from..leftEnd + margin).firstOrNull(::supportsShoulder) else null
        val last = if (strong) (until - 1 downTo rightStart - margin).firstOrNull(::supportsShoulder) else null
        val body = (first ?: leftEnd)..(last ?: rightStart)
        if (body.count() < thickness || body.count() > width * 0.80) return null
        return Geometry(body, axis.slope, axis.intercept, top.offset, bottom.offset)
    }

    private fun fitAxis(left: List<Ridge>, right: List<Ridge>, tolerance: Double): Fit? {
        if (left.size < 4 || right.size < 4) return null
        var best: Fit? = null
        for (leftRidge in left) for (rightRidge in right) {
            val slope = (rightRidge.y - leftRidge.y).toDouble() / (rightRidge.x - leftRidge.x)
            if (abs(slope) > 0.31) continue
            val axis = Axis(slope, leftRidge.y - slope * leftRidge.x)
            val l = left.filter { abs(it.y - axis.center(it.x)) <= tolerance }
            val r = right.filter { abs(it.y - axis.center(it.x)) <= tolerance }
            if (l.size < maxOf(4.0, left.size * 0.42) || r.size < maxOf(4.0, right.size * 0.42)) continue
            val support = l.sumOf { minOf(45.0, it.contrast) } + r.sumOf { minOf(45.0, it.contrast) }
            if (support > (best?.support ?: 0.0)) best = Fit(l, r, support)
        }
        return best
    }

    private fun median(values: List<Double>): Double {
        val ordered = values.sorted()
        return (ordered[(ordered.size - 1) / 2] + ordered[ordered.size / 2]) * 0.5
    }
}
