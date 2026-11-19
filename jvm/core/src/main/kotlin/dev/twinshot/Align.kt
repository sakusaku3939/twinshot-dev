package dev.twinshot

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Vertical alignment by rows.
 *
 * Text heights can differ by a fraction of a pixel between platforms (e.g. a
 * fractional font size), and the difference adds up down a long screen. The
 * target is aligned to the base row by row: a row may be skipped, on either
 * side, only when it repeats the row above it. Such rows are plain space (a
 * background, the inside of a card), so absorbing one more or one less of them
 * never hides content; rows with content always have to match.
 *
 * The banded dynamic program finds, for each base row, the target row it
 * corresponds to. Rows are compared with their text (the same test font draws
 * it on both sides) so text anchors the alignment; only platform controls are
 * left out. Both sides start aligned at the top, the offset changes by at most
 * one pixel per row, and each change costs more than the mismatch of a row
 * that is a fraction off, so the alignment does not bend around real
 * differences. Columns that differ in height independently (two columns side
 * by side) cannot be aligned this way.
 *
 * The arithmetic is single precision with numpy's pairwise summation, as in
 * the reference implementation, so ties in the alignment resolve the same way.
 */
/** A place where the target's content shifts: y in base dp and the shift in dp. */
data class Stretch(val y: Double, val shift: Double)

/** Drift built up from small shifts: where it starts, where it is largest (base dp) and how large (dp). */
data class Drift(val first: Double, val worst: Double, val shift: Double)

object Align {
    /** Largest vertical offset absorbed, in dp/pt. */
    const val BAND = 20
    /** Cost of absorbing one row of space, in mean ΔE. */
    const val SKIP_COST = 1.0f
    /** A row repeats the row above when no pixel differs by more than this ΔE. */
    const val REPEAT_DELTA_E = 2.0
    /** Per-pixel ΔE cap, so one very different pixel does not dominate a row. */
    const val CAP = 20.0f

    /** For each base row, the index of the matching target row. Masked pixels are ignored when rows are compared. */
    fun alignRows(base: Lab, target: Lab, baseMasked: Mask, targetMasked: Mask, scale: Int): IntArray {
        val narrowBase = narrow(base, baseMasked, scale)
        val narrowTarget = narrow(target, targetMasked, scale)
        val a = narrowBase.lab
        val am = narrowBase.masked
        val b = narrowTarget.lab
        val bm = narrowTarget.masked
        val width = narrowBase.width
        val height = base.height
        val band = BAND * scale
        val offsets = IntArray(2 * band + 1) { it - band }
        val n = offsets.size

        // distance[o][i]: base row i against target row i + offsets[o]
        val distance = Array(n) { FloatArray(height) { CAP } }
        val row = FloatArray(width)
        for (o in 0 until n) {
            val k = offsets[o]
            for (i in max(0, -k) until min(height, height - k)) {
                var count = 0
                for (x in 0 until width) {
                    val valid = !(am[i * width + x] || bm[(i + k) * width + x])
                    if (!valid) { row[x] = 0f; continue }
                    count++
                    val p = (i * width + x) * 3
                    val q = ((i + k) * width + x) * 3
                    val d0 = a[p] - b[q]
                    val d1 = a[p + 1] - b[q + 1]
                    val d2 = a[p + 2] - b[q + 2]
                    var d = d0 * d0
                    d += d1 * d1
                    d += d2 * d2
                    row[x] = min(sqrt(d), CAP)
                }
                distance[o][i] = if (count > 0) (pairwise(row, 0, width).toDouble() / count).toFloat() else 0f
            }
        }
        val baseRepeats = repeats32(a, am, height, width)
        val targetRepeats = repeats32(b, bm, height, width)

        val cost = FloatArray(n) { if (offsets[it] == 0) distance[it][0] else Float.POSITIVE_INFINITY }
        val step = Array(height) { ByteArray(n) }
        val previous = FloatArray(n)
        for (i in 1 until height) {
            System.arraycopy(cost, 0, previous, 0, n)
            val moves = step[i]
            for (o in 0 until n) {
                var best = previous[o]
                // Absorb a repeated target row: the offset grows by one.
                if (o > 0) {
                    val t = i + offsets[o]
                    val grow = if (t in 0 until height && targetRepeats[t]) previous[o - 1] + SKIP_COST else Float.POSITIVE_INFINITY
                    if (grow < best) { best = grow; moves[o] = 1 }
                }
                // Absorb a repeated base row: the offset shrinks by one.
                if (baseRepeats[i]) {
                    val shrink = if (o < n - 1) previous[o + 1] + SKIP_COST else Float.POSITIVE_INFINITY
                    if (shrink < best) { best = shrink; moves[o] = -1 }
                }
                cost[o] = best + distance[o][i]
            }
        }
        var o = 0
        for (k in 1 until n) if (cost[k] < cost[o]) o = k
        val rows = IntArray(height)
        for (i in height - 1 downTo 0) {
            rows[i] = (i + offsets[o]).coerceIn(0, height - 1)
            o -= step[i][o]
        }
        return rows
    }

    /** Average columns down to 1px per dp/pt (single precision); a column is masked if any part is. */
    private class Narrow(val lab: FloatArray, val masked: BooleanArray, val width: Int)

    private fun narrow(lab: Lab, masked: Mask, scale: Int): Narrow {
        val height = lab.height
        val width = lab.width / scale
        val out = FloatArray(height * width * 3)
        val m = BooleanArray(height * width)
        for (y in 0 until height) for (x in 0 until width) {
            for (c in 0 until 3) {
                var s = 0f
                for (k in 0 until scale) {
                    val v = lab.data[(y * lab.width + x * scale + k) * 3 + c].toFloat()
                    s = if (k == 0) v else s + v
                }
                // numpy's mean divides by an intp count: in double precision, then stored as single.
                out[(y * width + x) * 3 + c] = (s.toDouble() / scale).toFloat()
            }
            var any = false
            for (k in 0 until scale) any = any || masked[y, x * scale + k]
            m[y * width + x] = any
        }
        return Narrow(out, m, width)
    }

    private fun repeats32(lab: FloatArray, masked: BooleanArray, height: Int, width: Int): BooleanArray {
        val out = BooleanArray(height)
        for (y in 1 until height) {
            var worst = 0f
            for (x in 0 until width) {
                if (masked[y * width + x] || masked[(y - 1) * width + x]) continue
                val p = (y * width + x) * 3
                val q = ((y - 1) * width + x) * 3
                val d0 = lab[p] - lab[q]
                val d1 = lab[p + 1] - lab[q + 1]
                val d2 = lab[p + 2] - lab[q + 2]
                val d = sqrt(((0f + d0 * d0) + d1 * d1) + d2 * d2)
                if (d > worst) worst = d
            }
            out[y] = worst <= REPEAT_DELTA_E.toFloat()
        }
        return out
    }

    /** Rows that repeat the row above in every pixel (masked pixels ignored), at full precision. */
    private fun repeats(lab: Lab, masked: Mask): BooleanArray {
        val out = BooleanArray(lab.height)
        val w = lab.width
        for (y in 1 until lab.height) {
            var worst = 0.0
            for (x in 0 until w) {
                if (masked[y, x] || masked[y - 1, x]) continue
                val p = (y * w + x) * 3
                val q = ((y - 1) * w + x) * 3
                val d0 = lab.data[p] - lab.data[q]
                val d1 = lab.data[p + 1] - lab.data[q + 1]
                val d2 = lab.data[p + 2] - lab.data[q + 2]
                val d = sqrt(((0.0 + d0 * d0) + d1 * d1) + d2 * d2)
                if (d > worst) worst = d
            }
            out[y] = worst <= REPEAT_DELTA_E
        }
        return out
    }

    /** Per-row offset increments (dp) and the groups of rows where the offset changes, changes closer than 4dp counting as one group. */
    /** Per-row offset increments (dp) and the row ranges (ends inclusive) where the offset changes. */
    private class Changes(val increments: DoubleArray, val groups: List<IntRange>)

    private fun groups(rows: IntArray, scale: Int): Changes {
        val increments = DoubleArray(rows.size)
        var previous = 0.0
        for (i in rows.indices) {
            val offset = (rows[i] - i).toDouble() / scale
            increments[i] = offset - previous
            previous = offset
        }
        val changes = increments.indices.filter { increments[it] != 0.0 }
        if (changes.isEmpty()) return Changes(increments, emptyList())
        val out = mutableListOf<IntRange>()
        var start = changes[0]
        for (k in 1 until changes.size) {
            if (changes[k] - changes[k - 1] > 4 * scale) {
                out.add(start..changes[k - 1])
                start = changes[k]
            }
        }
        out.add(start..changes.last())
        return Changes(increments, out)
    }

    private fun lastContent(base: Lab, baseMasked: Mask): Int {
        val r = repeats(base, baseMasked)
        for (y in r.indices.reversed()) if (!r[y]) return y
        return 0
    }

    /**
     * Places where the target's content shifts by more than [limit] dp
     * relative to the base, as (y in base dp, shift in dp). Shifts closer than
     * 4dp to each other count as one; smaller shifts far apart are left to
     * [gradual]. Shifts below the base's last content row are left out.
     */
    fun stretches(rows: IntArray, base: Lab, baseMasked: Mask, scale: Int, limit: Double): List<Stretch> {
        val changes = groups(rows, scale)
        val last = lastContent(base, baseMasked)
        return changes.groups.mapNotNull { range ->
            val shift = pairwise(changes.increments, range.first, range.last + 1 - range.first)
            if (range.first < last && abs(shift) > limit) Stretch(Py.round(range.first.toDouble() / scale, 1), Py.round(shift, 2)) else null
        }
    }

    /**
     * Drift built up from shifts too small to report one by one (e.g. every
     * list row 1dp taller), as (first y, y of the largest drift, drift) in dp,
     * when it exceeds [limit]. Shifts that [stretches] reports are left out.
     */
    fun gradual(rows: IntArray, base: Lab, baseMasked: Mask, scale: Int, limit: Double): Drift? {
        val changes = groups(rows, scale)
        val increments = changes.increments
        val last = lastContent(base, baseMasked)
        for (range in changes.groups) {
            if (range.first < last && abs(pairwise(increments, range.first, range.last + 1 - range.first)) > limit) {
                for (i in range) increments[i] = 0.0
            }
        }
        val n = min(last + 1, increments.size)
        if (n <= 0) return null
        val residual = DoubleArray(n)
        var s = 0.0
        for (i in 0 until n) { s += increments[i]; residual[i] = s }
        var worst = 0
        for (i in 1 until n) if (abs(residual[i]) > abs(residual[worst])) worst = i
        if (abs(residual[worst]) <= limit) return null
        var first = 0
        while (first < n && residual[first] == 0.0) first++
        if (first == n) first = 0
        return Drift(Py.round(first.toDouble() / scale, 1), Py.round(worst.toDouble() / scale, 1), Py.round(residual[worst], 2))
    }
}

/** numpy's pairwise summation (`add.reduce` over a contiguous axis), single precision. */
fun pairwise(a: FloatArray, start: Int, n: Int): Float {
    if (n < 8) {
        var res = 0f
        for (i in 0 until n) res += a[start + i]
        return res
    }
    if (n <= 128) {
        val r = FloatArray(8) { a[start + it] }
        var i = 8
        while (i < n - (n % 8)) {
            for (j in 0 until 8) r[j] += a[start + i + j]
            i += 8
        }
        var res = ((r[0] + r[1]) + (r[2] + r[3])) + ((r[4] + r[5]) + (r[6] + r[7]))
        while (i < n) { res += a[start + i]; i++ }
        return res
    }
    var n2 = n / 2
    n2 -= n2 % 8
    return pairwise(a, start, n2) + pairwise(a, start + n2, n - n2)
}

/** numpy's pairwise summation, double precision. */
fun pairwise(a: DoubleArray, start: Int, n: Int): Double {
    if (n < 8) {
        var res = 0.0
        for (i in 0 until n) res += a[start + i]
        return res
    }
    if (n <= 128) {
        val r = DoubleArray(8) { a[start + it] }
        var i = 8
        while (i < n - (n % 8)) {
            for (j in 0 until 8) r[j] += a[start + i + j]
            i += 8
        }
        var res = ((r[0] + r[1]) + (r[2] + r[3])) + ((r[4] + r[5]) + (r[6] + r[7]))
        while (i < n) { res += a[start + i]; i++ }
        return res
    }
    var n2 = n / 2
    n2 -= n2 % 8
    return pairwise(a, start, n2) + pairwise(a, start + n2, n - n2)
}
