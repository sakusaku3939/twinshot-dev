package dev.twinshot

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * Whole-screen comparison of one screen rendered on two platforms.
 *
 * Pass/fail uses no structure at all:
 *
 * 1. Mask. Text frames and platform controls of both sides are masked on
 *    both images.
 * 2. One pixel rule. At screenshot resolution, a pixel differs when its color
 *    lies outside the range of colors within 1dp/pt on the other image by more
 *    than `color_delta_e`, checked both ways. Anti-aliased edges are blends of
 *    their neighbors and fall inside that range; a recolored fill, an added
 *    line or a moved shape does not.
 * 3. Areas. The screen fails when connected differing pixels reach
 *    `min_cluster_area`.
 *
 * Row alignment only explains: when the screen fails, the target's rows are
 * aligned to the base (see Align) and compared again, so a place with more or
 * less vertical space is reported once as `spacing` instead of everything
 * below it differing. Alignment never makes a failing screen pass.
 *
 * Everything else only explains: nearby differing areas are grouped into one
 * finding, named after its containing app component, with both colors and,
 * when shifting the area makes it match, how far it moved. Masked text is
 * checked separately (present on both sides, drawn size, position, color,
 * lines, strings) and controls by position. Text that cannot be checked is
 * listed in notes.
 */

/** ΔE from a text's background above which a pixel counts as glyph ink. */
const val INK_DELTA_E = 20.0
/** Differing areas closer than this (dp) are reported as one finding. */
const val GROUP_GAP = 4
/** How far (dp) a differing area is shifted to find out whether it moved. */
const val MOVE_SEARCH = 8
/** Differing areas too small to fail on their own still fail when together they cover this share of the shape they are on (a small icon drawn larger). */
const val SHAPE_SHARE = 0.05
/** Smallest total differing area (dp²) the shape share applies to. */
const val SHAPE_MIN_AREA = 2.0
/** How far (dp) around a differing area its shape is looked for. */
const val SHAPE_MARGIN = 12
/** ΔE from the local background above which a pixel belongs to a shape. */
const val SHAPE_DELTA_E = 10.0
/** Places in a differing area that differ this many times more than the area's median are reported on their own (a shape over a faint gradient)... */
const val STRONG_RATIO = 3.0
/** ...unless they make up more than this share of the area. */
const val STRONG_SHARE = 0.5
/**
 * ΔE from a shape's color within which a pixel can belong to it when its size
 * is measured: a translucent shape over a gradient varies by about 10; a
 * gradient or photo next to it, closer to its color than the area's
 * surroundings, does not join it.
 */
const val SHAPE_COLOR_REACH = 20.0
/** Vertical shifts (dp) absorbed by row alignment up to this size are platform rounding; larger ones are reported as a spacing difference. */
const val SPACING_LIMIT = 1.0
/** Share of a text frame that must overlap no other text to tell it is covered. */
const val COVERED_FREE_SHARE = 0.25
const val MASK_TEXT = 1
const val MASK_NATIVE = 2

class Side(
    val capture: Capture,
    /** Full-resolution sRGB. */
    val rgb: Rgb,
    /** Full-resolution CIELAB. */
    val lab: Lab,
    /** CIELAB at 1px per dp/pt. */
    val logical: Lab,
    /** Elements as drawn: clipped to the screen, hidden text left out. */
    val elements: List<Element>,
    /** Text elements the screen has but does not show (covered by others). */
    val hidden: List<Element> = emptyList(),
) {
    val scale: Int get() = Py.roundInt(capture.scale).toInt()
    val height: Int get() = logical.height
    val width: Int get() = logical.width
}

class Finding(
    val check: String,
    var label: String,
    var message: String,
    var base: Rect?,
    var target: Rect?,
    val details: LinkedHashMap<String, JsonElement> = linkedMapOf(),
    var approved: Boolean = false,
) {
    fun toJson(): JsonObject {
        val out = linkedMapOf<String, JsonElement>("check" to JsonPrimitive(check), "label" to JsonPrimitive(label), "message" to JsonPrimitive(message))
        base?.let { out["base"] = jsonList(it.toList()) }
        target?.let { out["target"] = jsonList(it.toList()) }
        out.putAll(details)
        if (approved) out["approved"] = JsonPrimitive(true)
        return JsonObject(out)
    }
}

class Result(
    val name: String,
    val base: Side,
    val target: Side,
    /** The target with its rows aligned to the base; what was compared. */
    val aligned: Side,
    val findings: List<Finding>,
    /** Logical-resolution mask: MASK_TEXT, MASK_NATIVE or 0 (compared). */
    val mask: ByteArray,
    /** Logical-resolution differing pixels. */
    val diff: Mask,
    /** Text that is masked but could not be checked. */
    val notes: List<String> = emptyList(),
) {
    val openFindings: List<Finding> get() = findings.filter { !it.approved }
    val passed: Boolean get() = openFindings.isEmpty()

    fun coverage(): Map<String, Double> {
        val total = mask.size.toDouble()
        return linkedMapOf(
            "compared" to Py.round(mask.count { it.toInt() == 0 } / total, 4),
            "text" to Py.round(mask.count { it.toInt() == MASK_TEXT } / total, 4),
            "native" to Py.round(mask.count { it.toInt() == MASK_NATIVE } / total, 4),
        )
    }
}

fun prepare(capture: Capture, tol: Tolerance): Side {
    val (rgb, logical) = loadScreenshot(capture.screenshot, capture.size)
    val lab = rgbToLab(rgb)
    val screen = Rect(0.0, 0.0, capture.size.first, capture.size.second)
    // Only the part on screen is drawn: text cut off at the bottom edge is where its visible part is.
    val clipped = capture.elements.mapNotNull { e -> clip(e.frame, screen)?.let { Element(e.kind, it, e.text) } }
    val scale = Py.roundInt(capture.scale).toInt()
    val hidden = clipped.filter { it.kind == "text" && covered(it, clipped, lab, scale, tol) }
    val elements = clipped.filter { e -> hidden.none { it === e } }
    return Side(capture, rgb, lab, logical, elements, hidden)
}

private fun clip(rect: Rect, bounds: Rect): Rect? {
    val x0 = max(rect.x, bounds.x)
    val y0 = max(rect.y, bounds.y)
    val x1 = min(rect.x + rect.w, bounds.x + bounds.w)
    val y1 = min(rect.y + rect.h, bounds.y + bounds.h)
    if (x1 <= x0 || y1 <= y0) return null
    return Rect(x0, y0, x1 - x0, y1 - y0)
}

/** Pixel bounds of a rect as (y0, y1, x0, x1), grown by [pad] and clipped to [height] x [width]. */
private fun rectPixels(rect: Rect, scale: Int, height: Int, width: Int, pad: Int): IntArray {
    val x0 = min(max(floor(rect.x * scale).toInt() - pad, 0), width)
    val y0 = min(max(floor(rect.y * scale).toInt() - pad, 0), height)
    val x1 = min(max(ceil((rect.x + rect.w) * scale).toInt() + pad, x0), width)
    val y1 = min(max(ceil((rect.y + rect.h) * scale).toInt() + pad, y0), height)
    return intArrayOf(y0, y1, x0, x1)
}

/**
 * Whether a text element is not drawn because something covers it, as the
 * swipe actions under a list row are in the semantics tree.
 *
 * Where the frame overlaps no other text, its own glyphs would be drawn; when
 * nothing there differs from the rest by `color_delta_e` (faint text still
 * does), the text is not visible. Frames mostly overlapping other text are not
 * decided and count as drawn.
 */
private fun covered(element: Element, elements: List<Element>, lab: Lab, scale: Int, tol: Tolerance): Boolean {
    val (y0, y1, x0, x1) = rectPixels(element.frame, scale, lab.height, lab.width, 0).toList()
    val h = y1 - y0
    val w = x1 - x0
    val free = BooleanArray(h * w) { true }
    for (other in elements) {
        if (other === element || other.kind != "text") continue
        val (oy0, oy1, ox0, ox1) = rectPixels(other.frame, scale, lab.height, lab.width, 0).toList()
        val ry0 = min(max(oy0 - y0, 0), h)
        val ry1 = min(max(oy1 - y0, 0), h)
        val rx0 = min(max(ox0 - x0, 0), w)
        val rx1 = min(max(ox1 - x0, 0), w)
        for (y in ry0 until ry1) for (x in rx0 until rx1) free[y * w + x] = false
    }
    val freeCount = free.count { it }
    if (free.isEmpty() || freeCount < COVERED_FREE_SHARE * free.size) return false
    val indices = IntArray(freeCount)
    var k = 0
    for (y in 0 until h) for (x in 0 until w) if (free[y * w + x]) indices[k++] = (y0 + y) * lab.width + x0 + x
    val med = medianColor(lab, indices)
    return indices.all { deltaE(lab.data, it * 3, med, 0) <= tol.colorDeltaE }
}

/** The side with its rows rearranged (`rows[i]` becomes row `i`). */
private fun warp(side: Side, rows: IntArray): Side {
    val scale = side.scale
    val rgb = side.rgb.rows(rows)
    val logical = rgbToLab(boxResize(rgb, side.width, side.height))
    fun moved(y: Double): Double = searchSorted(rows, y * scale).toDouble() / scale
    fun movedRect(rect: Rect) = Rect(rect.x, moved(rect.y), rect.w, moved(rect.y + rect.h) - moved(rect.y))
    val elements = side.elements.map { Element(it.kind, movedRect(it.frame), it.text) }
    val capture = side.capture.withComponents(side.capture.components.map { it.copy(frame = movedRect(it.frame)) })
    return Side(capture, rgb, side.lab.rows(rows), logical, elements)
}

/** `numpy.searchsorted(rows, value)` (side "left"). */
private fun searchSorted(rows: IntArray, value: Double): Int {
    var lo = 0
    var hi = rows.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (rows[mid] < value) lo = mid + 1 else hi = mid
    }
    return lo
}

/** A rect in aligned target coordinates, in the target's own coordinates. */
private fun unwarp(rect: Rect?, rows: IntArray, scale: Int): Rect? {
    if (rect == null) return null
    val last = rows.size - 1
    val top = rows[min(max(floor(rect.y * scale).toInt(), 0), last)]
    val bottom = rows[min(max(ceil((rect.y + rect.h) * scale).toInt() - 1, 0), last)] + 1
    return Rect(rect.x, top.toDouble() / scale, rect.w, (bottom - top).toDouble() / scale)
}

fun compare(baseCapture: Capture, targetCapture: Capture, tol: Tolerance): Result {
    val base = prepare(baseCapture, tol)
    val target = prepare(targetCapture, tol)
    if (base.rgb.height != target.rgb.height || base.rgb.width != target.rgb.width || base.scale != target.scale) {
        val finding = Finding(
            "canvas", "screen",
            "rendering is ${target.rgb.width}x${target.rgb.height} px instead of ${base.rgb.width}x${base.rgb.height} px",
            null, null,
        )
        return Result(baseCapture.name, base, target, target, listOf(finding), ByteArray(base.height * base.width), Mask(base.height, base.width))
    }
    // Pass/fail comes from the screens as they are. Row alignment only runs for a failing screen, to explain where vertical space differs.
    val identity = IntArray(base.rgb.height) { it }
    val judged = compareRows(baseCapture.name, base, target, identity, null, tol)
    if (judged.findings.isEmpty()) return judged
    val baseMasked = ownControls(base)
    val rows = Align.alignRows(base.lab, target.lab, baseMasked, ownControls(target), base.scale)
    if (rows.contentEquals(identity)) return judged
    val explained = compareRows(baseCapture.name, base, target, rows, baseMasked, tol)
    // Alignment can absorb what failed the screen (differences under 1dp at each place); then the unaligned findings are the explanation.
    return if (explained.findings.isNotEmpty()) explained else judged
}

/** Compare with the target's rows rearranged by [rows]. */
private fun compareRows(name: String, base: Side, original: Side, rows: IntArray, baseMasked: Mask?, tol: Tolerance): Result {
    val scale = base.scale
    val aligned = baseMasked != null
    val target = if (aligned) warp(original, rows) else original
    val (text, native, textRegions) = masks(base, target)
    val excluded = text.or(native)
    val strength = differing(base.lab, target.lab, excluded, scale, tol.colorDeltaE)
    val bad = Mask(base.rgb.height, base.rgb.width, BooleanArray(strength.size) { strength[it] > tol.colorDeltaE })

    val logicalMask = ByteArray(base.height * base.width)
    val textLogical = toLogical(text, scale)
    val nativeLogical = toLogical(native, scale)
    for (i in logicalMask.indices) {
        if (textLogical.data[i]) logicalMask[i] = MASK_TEXT.toByte()
        else if (nativeLogical.data[i]) logicalMask[i] = MASK_NATIVE.toByte()
    }

    val findings = mutableListOf<Finding>()
    if (aligned) findings += spacingFindings(base, rows, baseMasked!!)
    findings += pixelFindings(base, target, original, bad, strength, toLogical(excluded, scale), tol)
    val (textFindings, notes) = textFindings(base, target, textRegions, tol)
    for ((side, which) in listOf(base to "base", original to "target")) {
        for (element in side.hidden) {
            val (x, y, w, h) = element.frame.toList().map { Py.roundInt(it) }
            notes.add("text ${Py.repr(element.text ?: "")} at ($x, $y) ${w}x$h is not visible in the $which (covered); not compared")
        }
    }
    findings += textFindings
    findings += controlFindings(base, target, tol)
    if (aligned) for (finding in findings) finding.target = unwarp(finding.target, rows, scale)
    return Result(name, base, original, target, findings, logicalMask, toLogical(bad, scale), notes)
}

private fun spacingFindings(base: Side, rows: IntArray, baseMasked: Mask): List<Finding> {
    val findings = mutableListOf<Finding>()
    val width = base.width.toDouble()
    val reported = Align.stretches(rows, base.lab, baseMasked, base.scale, SPACING_LIMIT)
    val drift = Align.gradual(rows, base.lab, baseMasked, base.scale, SPACING_LIMIT)
    if (drift != null) {
        val (first, worst, shift) = drift
        val rect = Rect(0.0, first, width, max(worst - first, 1.0))
        val direction = if (shift > 0) "down" else "up"
        findings.add(
            Finding(
                "spacing", "gradual spacing from y=${Py.fixed(first, 0)}",
                "the target's content drifts $direction by ${Py.fixed(abs(shift), 1)} dp between y=${Py.fixed(first, 0)} and y=${Py.fixed(worst, 0)}, " +
                    "in steps under ${Py.g(SPACING_LIMIT)} dp each (e.g. every item slightly taller)",
                rect, rect, linkedMapOf("shift" to JsonPrimitive(shift), "gradual" to JsonPrimitive(true)),
            ),
        )
    }
    for ((y, shift) in reported) {
        val rect = Rect(0.0, y, width, 1.0)
        val direction = if (shift > 0) "more" else "less"
        findings.add(
            Finding(
                "spacing", "spacing at y=${Py.fixed(y, 0)}",
                "the target has ${Py.fixed(abs(shift), 1)} dp $direction vertical space at y=${Py.fixed(y, 0)}",
                rect, rect, linkedMapOf("shift" to JsonPrimitive(shift)),
            ),
        )
    }
    return findings
}

// --------------------------------------------------------------------------
// Masks

/**
 * Masks from both sides: the text and control masks at screenshot resolution,
 * grown by 1dp, which are excluded from the pixel comparison; and the text
 * regions at 1px per dp, one connected region per line of text, which are
 * checked as text.
 */
private fun masks(base: Side, target: Side): Triple<Mask, Mask, Mask> {
    val h = base.rgb.height
    val w = base.rgb.width
    val scale = base.scale
    val text = Mask(h, w)
    val native = Mask(h, w)
    val regions = Mask(base.height, base.width)
    for (side in listOf(base, target)) {
        for (element in side.elements) {
            val (y0, y1, x0, x1) = rectPixels(element.frame, scale, h, w, scale).toList()
            if (element.kind in NATIVE_KINDS) {
                native.fill(y0, y1, x0, x1)
            } else {
                text.fill(y0, y1, x0, x1)
                val (ry0, ry1, rx0, rx1) = rectPixels(element.frame, 1, base.height, base.width, 0).toList()
                regions.fill(ry0, ry1, rx0, rx1)
            }
        }
    }
    return Triple(text, native, regions)
}

/** Platform controls of one side, grown by 1dp, at screenshot resolution. */
private fun ownControls(side: Side): Mask {
    val mask = Mask(side.rgb.height, side.rgb.width)
    for (element in side.elements) {
        if (element.kind in NATIVE_KINDS) {
            val (y0, y1, x0, x1) = rectPixels(element.frame, side.scale, mask.height, mask.width, side.scale).toList()
            mask.fill(y0, y1, x0, x1)
        }
    }
    return mask
}

/** Any-pixel downsampling to 1px per dp/pt. */
fun toLogical(mask: Mask, scale: Int): Mask {
    val h = mask.height / scale
    val w = mask.width / scale
    val out = Mask(h, w)
    for (y in 0 until h * scale) for (x in 0 until w * scale) if (mask.data[y * mask.width + x]) out.data[(y / scale) * w + x / scale] = true
    return out
}

// --------------------------------------------------------------------------
// Pixels

/**
 * `outside_range` both ways, evaluated only where it can exceed [limit] (0 elsewhere).
 *
 * A pixel lies within [limit] of the colors around it on the other image
 * whenever it is within [limit] of the pixel at the same place, so only pixels
 * that differ in place need their neighborhood examined.
 */
private fun differing(a: Lab, b: Lab, excluded: Mask, scale: Int, limit: Double): DoubleArray {
    val w = a.width
    val h = a.height
    val out = DoubleArray(w * h)
    val lowA = DoubleArray(3); val highA = DoubleArray(3); val lowB = DoubleArray(3); val highB = DoubleArray(3)
    val ca = DoubleArray(3); val cb = DoubleArray(3)
    val ad = a.data
    val bd = b.data
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        val p = i * 3
        if (excluded.data[i] || deltaE(ad, p, bd, p) <= limit) continue
        for (c in 0 until 3) { lowA[c] = ad[p + c]; highA[c] = ad[p + c]; lowB[c] = bd[p + c]; highB[c] = bd[p + c] }
        for (dy in -scale..scale) {
            val ny = min(max(y + dy, 0), h - 1)
            for (dx in -scale..scale) {
                val q = (ny * w + min(max(x + dx, 0), w - 1)) * 3
                for (c in 0 until 3) {
                    lowA[c] = min(lowA[c], ad[q + c]); highA[c] = max(highA[c], ad[q + c])
                    lowB[c] = min(lowB[c], bd[q + c]); highB[c] = max(highB[c], bd[q + c])
                }
            }
        }
        for (c in 0 until 3) { ca[c] = ad[p + c].coerceIn(lowB[c], highB[c]); cb[c] = bd[p + c].coerceIn(lowA[c], highA[c]) }
        out[i] = max(deltaE(ad, p, ca, 0), deltaE(bd, p, cb, 0))
    }
    return out
}

/**
 * ΔE from each pixel to the box of colors within [reach] pixels on the other
 * image. Anti-aliased pixels are blends of their neighbors and fall inside.
 */
fun outsideRange(pixels: Lab, other: Lab, reach: Int): DoubleArray {
    val low = rangeFilter(other, reach, false)
    val high = rangeFilter(other, reach, true)
    val c = DoubleArray(3)
    return DoubleArray(pixels.size) { i ->
        for (k in 0 until 3) c[k] = pixels.data[i * 3 + k].coerceIn(low.data[i * 3 + k], high.data[i * 3 + k])
        deltaE(pixels.data, i * 3, c, 0)
    }
}

/** 8-connected components of [mask] as (area, (x0, y0, x1, y1)). */
fun clusters(mask: Mask): List<Pair<Int, IntArray>> {
    val labels = label8(mask)
    val areas = labels.areas()
    return labels.objects().mapIndexed { i, o -> areas[i] to intArrayOf(o[1], o[0], o[3], o[2]) }
}

private fun pixelFindings(
    base: Side, target: Side, original: Side, bad: Mask, strength: DoubleArray, excluded: Mask, tol: Tolerance,
): List<Finding> {
    val scale = base.scale
    val labels = label8(bad)
    if (labels.count == 0) return emptyList()
    val areas = labels.areas().map { it.toDouble() / (scale * scale) }
    val shapes = smallOnShape(base, target, labels, areas, excluded, tol)
    val findings = shapes.map { (bounds, v) -> shapeFinding(base, target, labels, bounds, v.first, v.second, v.third) }.toMutableList()
    val keptLabels = areas.indices.filter { areas[it] >= tol.minClusterArea }.map { it + 1 }.toSet()
    val kept = labels.mask(keptLabels)
    if (!kept.any()) return findings
    val sized = LinkedHashMap<String, Pair<Mask, Finding?>>()
    for (pixels in strongSplit(groups(kept, scale), strength, scale, tol)) {
        val finding = areaFinding(base, target, original, pixels, excluded, tol)
        val shape = finding.details["shape"]
        if (shape == null) {
            findings.add(finding)
            continue
        }
        // The edges of one shape drawn a size smaller can fall apart (left and right once rows are aligned): report the shape once.
        val key = shape.toString()
        val known = sized[key]
        sized[key] = if (known == null) pixels to finding else known.first.or(pixels) to null
    }
    for ((pixels, finding) in sized.values) findings.add(finding ?: areaFinding(base, target, original, pixels, excluded, tol))
    return mergeMoves(findings, components(base, target))
}

/** Nearby areas of [mask] as one group each: one shifted card shows up as two edges. */
private fun groups(mask: Mask, scale: Int): List<Mask> {
    val grouped = label8(dilate(mask, GROUP_GAP * scale / 2))
    return (1..grouped.count).map { index -> Mask(mask.height, mask.width, BooleanArray(mask.data.size) { mask.data[it] && grouped.data[it] == index }) }
}

/**
 * Groups with places that differ far more than the rest (a shape drawn a size
 * smaller over a faintly different gradient) report those places on their
 * own; otherwise the shape would only add to the gradient's area.
 */
private fun strongSplit(groups: List<Mask>, strength: DoubleArray, scale: Int, tol: Tolerance): List<Mask> {
    val out = mutableListOf<Mask>()
    for (group in groups) {
        val values = group.indices().map { strength[it] }.toDoubleArray()
        val threshold = STRONG_RATIO * median(values)
        val strong = Mask(group.height, group.width, BooleanArray(group.data.size) { group.data[it] && strength[it] > threshold })
        val parts = groups(strong, scale).filter { it.count().toDouble() / (scale * scale) >= tol.minClusterArea }
        val total = parts.sumOf { it.count() }
        if (parts.isEmpty() || total > STRONG_SHARE * group.count()) {
            out.add(group)
            continue
        }
        var rest = group.copy()
        for (part in parts) rest = rest.andNot(part)
        out.addAll(parts)
        if (rest.count().toDouble() / (scale * scale) >= tol.minClusterArea) out.add(rest)
    }
    return out
}

private fun areaFinding(base: Side, target: Side, original: Side, pixels: Mask, excluded: Mask, tol: Tolerance): Finding {
    val scale = base.scale
    val (y0, x0, y1, x1) = pixels.bounds()!!.toList()
    val rect = Rect(x0.toDouble() / scale, y0.toDouble() / scale, (x1 - x0).toDouble() / scale, (y1 - y0).toDouble() / scale)
    val indices = pixels.indices()
    val area = indices.size.toDouble() / (scale * scale)
    val colorA = labToHex(medianColor(base.lab, indices))
    val colorB = labToHex(medianColor(target.lab, indices))
    val label = areaLabel(rect, components(base, target))
    val details = linkedMapOf<String, JsonElement>("area" to JsonPrimitive(Py.round(area, 1)), "base_color" to JsonPrimitive(colorA), "target_color" to JsonPrimitive(colorB))
    var message = "$label differs over ${Py.fixed(area, 0)} dp² ($colorA → $colorB)"
    val moved = movement(base, target, excluded, rect, tol)
    if (moved != null) {
        details["moved"] = JsonArray(listOf(JsonPrimitive(moved.first), JsonPrimitive(moved.second)))
        message += movedText(moved)
        return Finding("pixels", label, message, rect, rect, details)
    }
    val sized = drawnSize(base, target, original, pixels, tol)
    if (sized != null) {
        val (a, b) = sized
        details["shape"] = JsonObject(linkedMapOf("base" to jsonList(a.toList()), "target" to jsonList(b.toList())))
        message += "; the shape at (${Py.fixed(a.x, 0)}, ${Py.fixed(a.y, 0)}) ${Py.fixed(a.w, 0)}x${Py.fixed(a.h, 0)} is drawn " +
            "${Py.fixed(b.w, 0)}x${Py.fixed(b.h, 0)} at (${Py.fixed(b.x, 0)}, ${Py.fixed(b.y, 0)}) in the target"
    }
    return Finding("pixels", label, message, rect, rect, details)
}

private fun movedText(moved: Pair<Int, Int>) = "; in the target it is offset by (${Py.signed(moved.first)}, ${Py.signed(moved.second)})"

/**
 * Bounds of the shape a differing area belongs to on each side, when its size
 * differs by more than `tol.size`.
 *
 * At the differing pixels one side shows the shape and the other its
 * surroundings; the shape's color is whichever of the two is farther from the
 * surroundings. On each side the shape is what is closer to that color than
 * to the surroundings' and overlaps the differing area's bounds; the target's
 * is looked for in [original] (before row alignment), so its bounds are in the
 * target's own coordinates.
 */
private fun drawnSize(base: Side, target: Side, original: Side, pixels: Mask, tol: Tolerance): Pair<Rect, Rect>? {
    val scale = base.scale
    val (y0, x0, y1, x1) = toLogical(pixels, scale).bounds()!!.toList()
    val height = base.height
    val width = base.width
    // The surroundings are taken right around the area: farther out they are other content (a photo, the screen background) and the shape would grow into it.
    val nearY0 = max(y0 - SHAPE_MARGIN, 0)
    val nearY1 = min(y1 + SHAPE_MARGIN, height)
    val nearX0 = max(x0 - SHAPE_MARGIN, 0)
    val nearX1 = min(x1 + SHAPE_MARGIN, width)
    val ring = mutableListOf<Int>()
    for (y in nearY0 until nearY1) for (x in nearX0 until nearX1) if (!(y in y0 until y1 && x in x0 until x1)) ring.add(y * width + x)
    if (ring.isEmpty()) return null
    val surroundings = medianColor(base.logical, ring.toIntArray())
    val indices = pixels.indices()
    val colorA = medianColor(base.lab, indices)
    val colorB = medianColor(target.lab, indices)
    // The same thing drawn in a slightly different color, not a shape on one side and its surroundings on the other.
    if (deltaE(colorA, colorB) <= SHAPE_DELTA_E) return null
    val shapeColor = if (deltaE(colorA, surroundings) >= deltaE(colorB, surroundings)) colorA else colorB
    if (deltaE(shapeColor, surroundings) <= SHAPE_DELTA_E) return null
    // Widen until the whole shape is inside; the last step is the whole screen.
    for (margin in listOf(SHAPE_MARGIN, 2 * SHAPE_MARGIN, 4 * SHAPE_MARGIN, max(height, width))) {
        val wy0 = max(y0 - margin, 0); val wy1 = min(y1 + margin, height)
        val wx0 = max(x0 - margin, 0); val wx1 = min(x1 + margin, width)
        val bounds = mutableListOf<Rect>()
        for (lab in listOf(base.logical, original.logical)) {
            val wh = wy1 - wy0
            val ww = wx1 - wx0
            val drawn = Mask(wh, ww)
            for (y in 0 until wh) for (x in 0 until ww) {
                val p = ((wy0 + y) * width + wx0 + x) * 3
                val toShape = deltaE(lab.data, p, shapeColor, 0)
                drawn[y, x] = toShape < deltaE(lab.data, p, surroundings, 0) && toShape <= SHAPE_COLOR_REACH
            }
            val shapes = label8(drawn)
            val touching = mutableSetOf<Int>()
            for (y in y0 - wy0 until y1 - wy0) for (x in x0 - wx0 until x1 - wx0) { val l = shapes[y, x]; if (l != 0) touching.add(l) }
            if (touching.isEmpty()) return null
            val shape = shapes.mask(touching)
            if (reachesEdge(shape, (wy0 > 0), (wy1 < height), (wx0 > 0), (wx1 < width))) break
            val (sy0, sx0, sy1, sx1) = shape.bounds()!!.toList()
            bounds.add(Rect((wx0 + sx0).toDouble(), (wy0 + sy0).toDouble(), (sx1 - sx0).toDouble(), (sy1 - sy0).toDouble()))
        }
        if (bounds.size < 2) continue
        val (a, b) = bounds
        if (abs(a.w - b.w) <= tol.size && abs(a.h - b.h) <= tol.size) return null
        return a to b
    }
    return null
}

/** Whether a shape touches a window edge that is not the screen's: then it is looked for wider. */
private fun reachesEdge(shape: Mask, top: Boolean, bottom: Boolean, left: Boolean, right: Boolean): Boolean {
    val h = shape.height
    val w = shape.width
    if (top && (0 until w).any { shape[0, it] }) return true
    if (bottom && (0 until w).any { shape[h - 1, it] }) return true
    if (left && (0 until h).any { shape[it, 0] }) return true
    if (right && (0 until h).any { shape[it, w - 1] }) return true
    return false
}

/** Prefer the side being fixed; either platform can supply components. */
private fun components(base: Side, target: Side): List<Component> =
    target.capture.components.ifEmpty { base.capture.components }

/**
 * One moved shape leaves two differing areas (where it was and where it is)
 * that both match after the same shift: report them as one finding.
 */
private fun mergeMoves(findings: List<Finding>, components: List<Component>): List<Finding> {
    val merged = mutableListOf<Finding>()
    for (finding in findings) {
        val moved = finding.details["moved"]
        val partner = if (moved == null) null else {
            val m0 = (moved as JsonArray)[0].toString().toInt()
            val m1 = moved[1].toString().toInt()
            merged.firstOrNull { it.details["moved"] == moved && gap(it.base!!, finding.base!!) <= max(abs(m0), abs(m1)) + GROUP_GAP }
        }
        if (partner == null) {
            merged.add(finding)
            continue
        }
        val a = partner.base!!
        val b = finding.base!!
        val x0 = min(a.x, b.x)
        val y0 = min(a.y, b.y)
        val rect = Rect(x0, y0, max(a.x + a.w, b.x + b.w) - x0, max(a.y + a.h, b.y + b.h) - y0)
        val area = number(partner.details["area"]!!) + number(finding.details["area"]!!)
        val label = areaLabel(rect, components)
        partner.label = label
        partner.base = rect
        partner.target = rect
        partner.details["area"] = JsonPrimitive(Py.round(area, 1))
        val mv = (moved as JsonArray).map { it.toString().toInt() }
        partner.message = "$label differs over ${Py.fixed(area, 0)} dp² (${string(partner.details["base_color"]!!)} → ${string(partner.details["target_color"]!!)})" +
            movedText(mv[0] to mv[1])
    }
    return merged
}

private fun number(e: JsonElement) = (e as JsonPrimitive).content.toDouble()
private fun string(e: JsonElement) = (e as JsonPrimitive).content

private fun gap(a: Rect, b: Rect): Double {
    val dx = maxOf(b.x - (a.x + a.w), a.x - (b.x + b.w), 0.0)
    val dy = maxOf(b.y - (a.y + a.h), a.y - (b.y + b.h), 0.0)
    return max(dx, dy)
}

private class ShapeKey(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
    override fun equals(other: Any?) = other is ShapeKey && other.x0 == x0 && other.y0 == y0 && other.x1 == x1 && other.y1 == y1
    override fun hashCode() = ((x0 * 31 + y0) * 31 + x1) * 31 + y1
}

/**
 * Shapes on which differing areas below `min_cluster_area` together cover at
 * least SHAPE_SHARE of the shape, as {shape bounds: (labels, shape area,
 * differing area)}.
 *
 * The shape is what is drawn around the area on either side (pixels that
 * differ from the local background), so a small icon drawn a size larger fails
 * even though each differing sliver is small. Shapes larger than the search
 * window (cards, photos) are left to `min_cluster_area`.
 */
private fun smallOnShape(
    base: Side, target: Side, labels: Labels, areas: List<Double>, excluded: Mask, tol: Tolerance,
): LinkedHashMap<ShapeKey, Triple<List<Int>, Double, Double>> {
    val small = areas.indices.filter { areas[it] < tol.minClusterArea }.map { it + 1 }
    if (small.isEmpty()) return linkedMapOf()
    val parts = labels.objects()
    val totals = LinkedHashMap<ShapeKey, MutableList<Int>>()
    val shapeArea = HashMap<ShapeKey, Double>()
    for (index in small) {
        val found = shapeAround(base, target, parts[index - 1], excluded) ?: continue
        val (key, area) = found
        totals.getOrPut(key) { mutableListOf() }.add(index)
        shapeArea[key] = max(shapeArea[key] ?: 0.0, area)
    }
    val failing = LinkedHashMap<ShapeKey, Triple<List<Int>, Double, Double>>()
    for ((key, indices) in totals) {
        var total = 0.0
        for (i in indices) total += areas[i - 1]
        if (total >= SHAPE_MIN_AREA && total >= SHAPE_SHARE * shapeArea[key]!!) failing[key] = Triple(indices, shapeArea[key]!!, total)
    }
    return failing
}

private fun shapeFinding(base: Side, target: Side, labels: Labels, bounds: ShapeKey, indices: List<Int>, shapeArea: Double, total: Double): Finding {
    val rect = Rect(bounds.x0.toDouble(), bounds.y0.toDouble(), (bounds.x1 - bounds.x0 + 1).toDouble(), (bounds.y1 - bounds.y0 + 1).toDouble())
    val pixels = labels.mask(indices.toSet()).indices()
    val colorA = labToHex(medianColor(base.lab, pixels))
    val colorB = labToHex(medianColor(target.lab, pixels))
    val label = areaLabel(rect, components(base, target)).replaceFirst("area at", "shape at")
    val share = total / shapeArea
    return Finding(
        "pixels", label,
        "$label differs over ${Py.fixed(total, 0)} dp², ${Py.percent(share)} of the shape ($colorA → $colorB)",
        rect, rect,
        linkedMapOf(
            "area" to JsonPrimitive(Py.round(total, 1)), "shape_share" to JsonPrimitive(Py.round(share, 3)),
            "base_color" to JsonPrimitive(colorA), "target_color" to JsonPrimitive(colorB),
        ),
    )
}

/** Bounds and area (dp²) of the shape a differing area is on, or null when there is none or it is larger than the search allows. */
private fun shapeAround(base: Side, target: Side, part: IntArray, excluded: Mask): Pair<ShapeKey, Double>? {
    val scale = base.scale
    val height = base.height
    val width = base.width
    val y0 = part[0] / scale
    val x0 = part[1] / scale
    val y1 = -Math.floorDiv(-part[2], scale)
    val x1 = -Math.floorDiv(-part[3], scale)
    for (margin in listOf(SHAPE_MARGIN, 2 * SHAPE_MARGIN, 4 * SHAPE_MARGIN)) {
        val wy0 = max(y0 - margin, 0); val wy1 = min(y1 + margin, height)
        val wx0 = max(x0 - margin, 0); val wx1 = min(x1 + margin, width)
        val wh = wy1 - wy0
        val ww = wx1 - wx0
        val window = IntArray(wh * ww) { ((wy0 + it / ww) * width + wx0 + it % ww) }
        val background = dominant(base.logical, window)
        val drawn = Mask(wh, ww)
        for (k in window.indices) {
            val p = window[k] * 3
            drawn.data[k] = !excluded.data[window[k]] &&
                (deltaE(base.logical.data, p, background, 0) > SHAPE_DELTA_E || deltaE(target.logical.data, p, background, 0) > SHAPE_DELTA_E)
        }
        val shapes = label8(drawn)
        val touching = mutableSetOf<Int>()
        for (y in max(y0 - wy0 - 1, 0) until min(y1 - wy0 + 1, wh)) for (x in max(x0 - wx0 - 1, 0) until min(x1 - wx0 + 1, ww)) {
            val l = shapes[y, x]
            if (l != 0) touching.add(l)
        }
        if (touching.isEmpty()) return null
        val shape = shapes.mask(touching)
        if (reachesEdge(shape, (wy0 > 0), (wy1 < height), (wx0 > 0), (wx1 < width))) continue
        val (sy0, sx0, sy1, sx1) = shape.bounds()!!.toList()
        return ShapeKey(wx0 + sx0, wy0 + sy0, wx0 + sx1 - 1, wy0 + sy1 - 1) to shape.count().toDouble()
    }
    return null
}

private fun componentAt(point: Pair<Double, Double>, components: List<Component>): Component? {
    val inside = components.filter { inside(point, it.frame) }
    if (inside.isEmpty()) return null
    // Smallest wins; among equal sizes the later (deeper) one.
    return inside.reversed().minByOrNull { it.frame.w * it.frame.h }
}

/** The most common color (quantized to ΔE 2 steps) of the window, averaged. */
private fun dominant(lab: Lab, window: IntArray): DoubleArray {
    val counts = HashMap<Triple<Int, Int, Int>, Int>()
    val keys = Array(window.size) { k ->
        val p = window[k] * 3
        Triple(Math.rint(lab.data[p] / 2).toInt(), Math.rint(lab.data[p + 1] / 2).toInt(), Math.rint(lab.data[p + 2] / 2).toInt())
    }
    for (key in keys) counts[key] = (counts[key] ?: 0) + 1
    // numpy.unique sorts the quantized colors; argmax takes the first of the most common.
    val best = counts.entries.sortedWith(compareBy({ it.key.first }, { it.key.second }, { it.key.third })).maxByOrNull { it.value }!!.key
    val sum = DoubleArray(3)
    var n = 0
    for (k in window.indices) if (keys[k] == best) {
        for (c in 0 until 3) sum[c] += lab.data[window[k] * 3 + c]
        n++
    }
    return DoubleArray(3) { sum[it] / n }
}

/** The shift (dp) that makes the area match, if shifting explains it. */
private fun movement(base: Side, target: Side, excluded: Mask, rect: Rect, tol: Tolerance): Pair<Int, Int>? {
    val height = base.height
    val width = base.width
    val x0 = max(floor(rect.x).toInt() - 2, 0)
    val y0 = max(floor(rect.y).toInt() - 2, 0)
    val x1 = min(ceil(rect.x + rect.w).toInt() + 2, width)
    val y1 = min(ceil(rect.y + rect.h).toInt() + 2, height)
    val h = y1 - y0
    val w = x1 - x0
    var keepCount = 0
    for (y in y0 until y1) for (x in x0 until x1) if (!excluded[y, x]) keepCount++
    val scores = LinkedHashMap<Pair<Int, Int>, Double>()
    for (dy in -MOVE_SEARCH..MOVE_SEARCH) for (dx in -MOVE_SEARCH..MOVE_SEARCH) {
        val ty0 = y0 + dy
        val tx0 = x0 + dx
        if (ty0 < 0 || tx0 < 0 || ty0 + h > height || tx0 + w > width) continue
        var validCount = 0
        var score = 0
        for (y in 0 until h) for (x in 0 until w) {
            if (excluded[y0 + y, x0 + x] || excluded[ty0 + y, tx0 + x]) continue
            validCount++
            if (deltaE(base.logical.data, ((y0 + y) * width + x0 + x) * 3, target.logical.data, ((ty0 + y) * width + tx0 + x) * 3) > tol.colorDeltaE) score++
        }
        if (validCount < 0.5 * keepCount) continue
        scores[dx to dy] = score.toDouble()
    }
    val still = scores[0 to 0]
    if (still == null || still == 0.0) return null
    var best = scores.keys.first()
    for (s in scores.keys) {
        val a = scores[s]!!
        val b = scores[best]!!
        if (a < b || (a == b && abs(s.first) + abs(s.second) < abs(best.first) + abs(best.second))) best = s
    }
    if (best == (0 to 0) || scores[best]!! > 0.1 * still) return null
    return best
}

/** Where an area is: the innermost app component containing its center when the capture has components, otherwise its coordinates. */
private fun areaLabel(rect: Rect, components: List<Component> = emptyList()): String {
    val (x, y, w, h) = rect.toList().map { Py.roundInt(it) }
    val position = "area at ($x, $y) ${w}x$h"
    val component = componentAt(rect.center, components) ?: return position
    return "$position in ${component.describe()}"
}

// --------------------------------------------------------------------------
// Text

private class Ink(val rect: Rect, val color: DoubleArray, val lines: Int)

/** Glyph ink inside a text region, from full-resolution pixels. */
private fun ink(side: Side, region: Mask, rows: IntRange, cols: IntRange): Ink? {
    val scale = side.scale
    val fy0 = rows.first * scale
    val fx0 = cols.first * scale
    val fh = (rows.last + 1 - rows.first) * scale
    val fw = (cols.last + 1 - cols.first) * scale
    val w = side.lab.width
    val ring = mutableListOf<Int>()
    val inside = BooleanArray(fh * fw)
    for (y in 0 until fh) for (x in 0 until fw) {
        val i = y * fw + x
        inside[i] = region[y / scale, x / scale]
        if (!inside[i]) ring.add((fy0 + y) * w + fx0 + x)
    }
    if (ring.isEmpty()) return null
    val background = medianColor(side.lab, ring.toIntArray())
    val distance = DoubleArray(fh * fw) { deltaE(side.lab.data, ((fy0 + it / fw) * w + fx0 + it % fw) * 3, background, 0) }
    val ink = BooleanArray(fh * fw) { distance[it] > INK_DELTA_E && inside[it] }
    if (ink.none { it }) return null
    var ys0 = Int.MAX_VALUE; var ys1 = -1; var xs0 = Int.MAX_VALUE; var xs1 = -1
    for (y in 0 until fh) for (x in 0 until fw) if (ink[y * fw + x]) {
        ys0 = min(ys0, y); ys1 = max(ys1, y); xs0 = min(xs0, x); xs1 = max(xs1, x)
    }
    val rect = Rect(
        (fx0 + xs0).toDouble() / scale, (fy0 + ys0).toDouble() / scale,
        (xs1 - xs0 + 1).toDouble() / scale, (ys1 - ys0 + 1).toDouble() / scale,
    )
    val inkDistances = distance.indices.filter { ink[it] }.map { distance[it] }.toDoubleArray()
    val cut = percentile(inkDistances, 75.0)
    val strongest = distance.indices.filter { ink[it] && distance[it] >= cut }.map { (fy0 + it / fw) * w + fx0 + it % fw }.toIntArray()
    val color = medianColor(side.lab, strongest)
    val maxGap = max(1, floor(1.5 * scale).toInt())
    var lines = 0
    var gapRows = 0
    var insideLine = false
    for (y in 0 until fh) {
        val hasInk = (0 until fw).any { ink[y * fw + it] }
        if (hasInk) {
            if (!insideLine && (lines == 0 || gapRows > maxGap)) lines++
            insideLine = true
            gapRows = 0
        } else {
            gapRows++
            if (gapRows > maxGap) insideLine = false
        }
    }
    return Ink(rect, color, lines)
}

private fun textFindings(base: Side, target: Side, text: Mask, tol: Tolerance): Pair<List<Finding>, MutableList<String>> {
    val findings = mutableListOf<Finding>()
    val notes = mutableListOf<String>()
    val labels = label8(text)
    val height = text.height
    val width = text.width
    for ((i, part) in labels.objects().withIndex()) {
        val index = i + 1
        // One dp of background around the region, for the background color.
        val ry0 = max(part[0] - 1, 0); val ry1 = min(part[2] + 1, height)
        val rx0 = max(part[1] - 1, 0); val rx1 = min(part[3] + 1, width)
        val region = Mask(ry1 - ry0, rx1 - rx0)
        for (y in ry0 until ry1) for (x in rx0 until rx1) region[y - ry0, x - rx0] = labels[y, x] == index
        val rect = Rect(rx0.toDouble(), ry0.toDouble(), (rx1 - rx0).toDouble(), (ry1 - ry0).toDouble())
        val label = areaLabel(rect, components(base, target)).replaceFirst("area at", "text at")
        // Pair by region only. Wording is the value being checked, never a matching key. Joining runs also allows different view decomposition.
        fun wording(side: Side) = side.elements
            .filter { it.kind == "text" && inside(it.frame.center, rect) }
            .sortedWith(compareBy({ it.frame.y }, { it.frame.x }))
            .joinToString("") { it.text ?: "" }
        val expected = wording(base)
        val actual = wording(target)
        if (expected != actual) {
            findings.add(
                Finding(
                    "text_content", label, "$label says ${Py.repr(actual)} instead of ${Py.repr(expected)}", rect, rect,
                    linkedMapOf("expected" to JsonPrimitive(expected), "actual" to JsonPrimitive(actual)),
                ),
            )
        }
        val a = ink(base, region, ry0 until ry1, rx0 until rx1)
        val b = ink(target, region, ry0 until ry1, rx0 until rx1)
        if (a == null && b == null) {
            notes.add("$label: no glyphs stand out from the background by ΔE ${Py.g(INK_DELTA_E)} on either side; drawn style not checked (wording checked)")
            continue
        }
        if (b == null) {
            findings.add(Finding("text_missing", label, "$label is not drawn in the target", a!!.rect, null))
            continue
        }
        if (a == null) {
            findings.add(Finding("text_extra", label, "$label is only drawn in the target", null, b.rect))
            continue
        }
        var dw = b.rect.w - a.rect.w
        val dh = b.rect.h - a.rect.h
        if (a.lines > 1 || b.lines > 1) {
            // Where a paragraph wraps is the platform's line breaking (e.g. Japanese breaks per character on Android and per word on iOS), so its line widths are not compared; height and lines are.
            dw = 0.0
        }
        if (abs(dw) > tol.size || abs(dh) > tol.size) {
            findings.add(
                Finding(
                    "text_size", label, "$label is drawn ${Py.fixed(dw, 1, plus = true)} wider and ${Py.fixed(dh, 1, plus = true)} taller", a.rect, b.rect,
                    linkedMapOf("delta" to jsonList(listOf(Py.round(dw, 2), Py.round(dh, 2)))),
                ),
            )
        }
        val dx = alignedDelta(a.rect.x, a.rect.w, b.rect.x, b.rect.w)
        val dy = alignedDelta(a.rect.y, a.rect.h, b.rect.y, b.rect.h)
        if (abs(dx) > tol.textPosition || abs(dy) > tol.textPosition) {
            findings.add(
                Finding(
                    "text_position", label, "$label is offset by (${Py.fixed(dx, 1, plus = true)}, ${Py.fixed(dy, 1, plus = true)})", a.rect, b.rect,
                    linkedMapOf("delta" to jsonList(listOf(Py.round(dx, 2), Py.round(dy, 2)))),
                ),
            )
        }
        val distance = deltaE(a.color, b.color)
        if (distance > tol.colorDeltaE) {
            findings.add(
                Finding(
                    "text_color", label, "$label is ${labToHex(b.color)} instead of ${labToHex(a.color)}", a.rect, b.rect,
                    linkedMapOf(
                        "base_color" to JsonPrimitive(labToHex(a.color)), "target_color" to JsonPrimitive(labToHex(b.color)),
                        "delta_e" to JsonPrimitive(Py.round(distance, 1)),
                    ),
                ),
            )
        }
        if (a.lines != b.lines) {
            findings.add(
                Finding(
                    "text_lines", label, "$label wraps to ${b.lines} line(s) instead of ${a.lines}", a.rect, b.rect,
                    linkedMapOf("base_lines" to JsonPrimitive(a.lines), "target_lines" to JsonPrimitive(b.lines)),
                ),
            )
        }
    }
    return findings to notes
}

private fun inside(point: Pair<Double, Double>, rect: Rect) =
    rect.x <= point.first && point.first < rect.x + rect.w && rect.y <= point.second && point.second < rect.y + rect.h

/** Offset on whichever edge (start, center, end) agrees best. */
private fun alignedDelta(posA: Double, sizeA: Double, posB: Double, sizeB: Double): Double {
    val candidates = listOf(posB - posA, (posB + sizeB / 2) - (posA + sizeA / 2), (posB + sizeB) - (posA + sizeA))
    var best = candidates[0]
    for (c in candidates) if (abs(c) < abs(best)) best = c
    return best
}

// --------------------------------------------------------------------------
// Controls

private fun controlFindings(base: Side, target: Side, tol: Tolerance): List<Finding> {
    val controlsA = base.elements.filter { it.kind in NATIVE_KINDS }
    val controlsB = target.elements.filter { it.kind in NATIVE_KINDS }
    data class Candidate(val distance: Double, val i: Int, val j: Int)
    val candidates = mutableListOf<Candidate>()
    for ((i, a) in controlsA.withIndex()) for ((j, b) in controlsB.withIndex()) {
        if (a.kind == b.kind) candidates.add(Candidate(Math.hypot(a.frame.center.first - b.frame.center.first, a.frame.center.second - b.frame.center.second), i, j))
    }
    candidates.sortWith(compareBy({ it.distance }, { it.i }, { it.j }))
    val pairs = HashMap<Int, Int>()
    val used = HashSet<Int>()
    for (c in candidates) if (c.i !in pairs && c.j !in used) { pairs[c.i] = c.j; used.add(c.j) }
    val findings = mutableListOf<Finding>()
    for ((i, a) in controlsA.withIndex()) {
        val j = pairs[i]
        if (j == null) {
            findings.add(Finding("control_missing", a.kind, "${a.kind} is not in the target", a.frame, null))
            continue
        }
        val b = controlsB[j]
        val dx = alignedDelta(a.frame.x, a.frame.w, b.frame.x, b.frame.w)
        val dy = alignedDelta(a.frame.y, a.frame.h, b.frame.y, b.frame.h)
        if (abs(dx) > tol.position || abs(dy) > tol.position) {
            findings.add(
                Finding(
                    "control_position", a.kind, "${a.kind} is offset by (${Py.fixed(dx, 1, plus = true)}, ${Py.fixed(dy, 1, plus = true)})", a.frame, b.frame,
                    linkedMapOf("delta" to jsonList(listOf(Py.round(dx, 2), Py.round(dy, 2)))),
                ),
            )
        }
    }
    for ((j, b) in controlsB.withIndex()) if (j !in used) findings.add(Finding("control_extra", b.kind, "${b.kind} is only in the target", null, b.frame))
    return findings
}
