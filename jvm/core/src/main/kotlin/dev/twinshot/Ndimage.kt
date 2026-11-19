package dev.twinshot

import kotlin.math.max
import kotlin.math.min

/** A boolean image, row-major. */
class Mask(val height: Int, val width: Int, val data: BooleanArray = BooleanArray(height * width)) {
    operator fun get(y: Int, x: Int) = data[y * width + x]
    operator fun set(y: Int, x: Int, v: Boolean) { data[y * width + x] = v }
    fun any() = data.any { it }
    fun count() = data.count { it }
    fun copy() = Mask(height, width, data.copyOf())
    fun or(other: Mask) = Mask(height, width, BooleanArray(data.size) { data[it] || other.data[it] })
    fun and(other: Mask) = Mask(height, width, BooleanArray(data.size) { data[it] && other.data[it] })
    fun andNot(other: Mask) = Mask(height, width, BooleanArray(data.size) { data[it] && !other.data[it] })
    fun fill(y0: Int, y1: Int, x0: Int, x1: Int, v: Boolean = true) {
        for (y in max(y0, 0) until min(y1, height)) for (x in max(x0, 0) until min(x1, width)) data[y * width + x] = v
    }

    /** Bounds of the set pixels; null when empty. */
    fun bounds(): Box? {
        var y0 = Int.MAX_VALUE; var x0 = Int.MAX_VALUE; var y1 = -1; var x1 = -1
        for (y in 0 until height) for (x in 0 until width) if (data[y * width + x]) {
            if (y < y0) y0 = y
            if (x < x0) x0 = x
            if (y > y1) y1 = y
            if (x > x1) x1 = x
        }
        return if (y1 < 0) null else Box(y0, x0, y1 + 1, x1 + 1)
    }
}

/** A pixel rectangle, ends exclusive. */
data class Box(val y0: Int, val x0: Int, val y1: Int, val x1: Int) {
    val height get() = y1 - y0
    val width get() = x1 - x0
}

/** Labels from [label8], 0 for background, 1..count for components. */
class Labels(val height: Int, val width: Int, val data: IntArray, val count: Int) {
    operator fun get(y: Int, x: Int) = data[y * width + x]

    /** `scipy.ndimage.find_objects`: the bounds of each label, in label order. */
    fun objects(): List<Box> {
        val out = Array(count) { intArrayOf(Int.MAX_VALUE, Int.MAX_VALUE, -1, -1) }
        for (y in 0 until height) for (x in 0 until width) {
            val l = data[y * width + x]
            if (l == 0) continue
            val o = out[l - 1]
            if (y < o[0]) o[0] = y
            if (x < o[1]) o[1] = x
            if (y + 1 > o[2]) o[2] = y + 1
            if (x + 1 > o[3]) o[3] = x + 1
        }
        return out.map { Box(it[0], it[1], it[2], it[3]) }
    }

    /** Pixel count per label (index 0 is label 1). */
    fun areas(): IntArray {
        val out = IntArray(count)
        for (l in data) if (l != 0) out[l - 1]++
        return out
    }

    fun mask(labels: Set<Int>) = Mask(height, width, BooleanArray(data.size) { data[it] != 0 && data[it] in labels })
    fun mask(label: Int) = Mask(height, width, BooleanArray(data.size) { data[it] == label })
}

/**
 * `scipy.ndimage.label` with an 8-connected structure. Labels are numbered in
 * the raster order of each component's first pixel, as scipy does.
 */
fun label8(mask: Mask): Labels {
    val w = mask.width
    val h = mask.height
    val lab = IntArray(w * h)
    var parent = IntArray(64)
    var next = 1
    fun find(x: Int): Int {
        var r = x
        while (parent[r] != r) r = parent[r]
        var c = x
        while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }
        return r
    }
    fun union(a: Int, b: Int) {
        val ra = find(a)
        val rb = find(b)
        if (ra != rb) { if (ra < rb) parent[rb] = ra else parent[ra] = rb }
    }
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        if (!mask.data[i]) continue
        var l = 0
        if (x > 0) { val n = lab[i - 1]; if (n != 0) l = n }
        if (y > 0) {
            for (nx in x - 1..x + 1) {
                if (nx < 0 || nx >= w) continue
                val n = lab[i - w + nx - x]
                if (n == 0) continue
                if (l == 0) l = n else union(l, n)
            }
        }
        if (l == 0) {
            if (next >= parent.size) parent = parent.copyOf(parent.size * 2)
            l = next
            parent[next] = next
            next++
        }
        lab[i] = l
    }
    val final = IntArray(next)
    var count = 0
    for (i in lab.indices) {
        if (lab[i] == 0) continue
        val r = find(lab[i])
        if (final[r] == 0) final[r] = ++count
        lab[i] = final[r]
    }
    return Labels(h, w, lab, count)
}

/**
 * `scipy.ndimage.binary_dilation` with the 3x3 structure iterated [n] times
 * (border 0), which is a square maximum filter of radius [n].
 */
fun dilate(mask: Mask, n: Int): Mask {
    val w = mask.width
    val h = mask.height
    val tmp = BooleanArray(w * h)
    val out = BooleanArray(w * h)
    for (y in 0 until h) {
        var last = Int.MIN_VALUE / 2
        for (x in 0 until min(n, w)) if (mask.data[y * w + x]) last = x
        for (x in 0 until w) {
            val ahead = x + n
            if (ahead < w && mask.data[y * w + ahead]) last = ahead
            tmp[y * w + x] = last >= x - n
        }
    }
    for (x in 0 until w) {
        var last = Int.MIN_VALUE / 2
        for (y in 0 until min(n, h)) if (tmp[y * w + x]) last = y
        for (y in 0 until h) {
            val ahead = y + n
            if (ahead < h && tmp[ahead * w + x]) last = ahead
            out[y * w + x] = last >= y - n
        }
    }
    return Mask(h, w, out)
}

/** `scipy.ndimage.minimum_filter` / `maximum_filter` per channel, square of radius [reach], mode "nearest". */
fun rangeFilter(lab: Lab, reach: Int, maximum: Boolean): Lab {
    val w = lab.width
    val h = lab.height
    val out = DoubleArray(lab.data.size)
    for (y in 0 until h) for (x in 0 until w) for (c in 0 until 3) {
        var v = if (maximum) Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY
        for (dy in -reach..reach) {
            val ny = min(max(y + dy, 0), h - 1)
            for (dx in -reach..reach) {
                val q = (ny * w + min(max(x + dx, 0), w - 1)) * 3 + c
                v = if (maximum) max(v, lab.data[q]) else min(v, lab.data[q])
            }
        }
        out[(y * w + x) * 3 + c] = v
    }
    return Lab(h, w, out)
}

/** `numpy.median` of a sample. */
fun median(values: DoubleArray, n: Int = values.size): Double {
    val s = values.copyOf(n)
    s.sort()
    return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2
}

/** `numpy.median(colors, axis=0)` of the colors at the flat pixel [indices]. */
fun medianColor(lab: Lab, indices: IntArray): DoubleArray {
    val values = DoubleArray(indices.size)
    return DoubleArray(3) { c ->
        for (k in indices.indices) values[k] = lab.data[indices[k] * 3 + c]
        median(values)
    }
}

/** `numpy.percentile` (linear interpolation). */
fun percentile(values: DoubleArray, q: Double): Double {
    val s = values.sortedArray()
    val pos = (s.size - 1) * q / 100.0
    val lo = pos.toInt()
    val hi = min(lo + 1, s.size - 1)
    val frac = pos - lo
    // numpy's lerp: a + (b - a) * t, computed from the far end when t >= 0.5.
    val diff = s[hi] - s[lo]
    return if (frac >= 0.5) s[hi] - diff * (1 - frac) else s[lo] + diff * frac
}

/** Flat indices of the set pixels. */
fun Mask.indices(): IntArray {
    val out = IntArray(count())
    var k = 0
    for (i in data.indices) if (data[i]) out[k++] = i
    return out
}
