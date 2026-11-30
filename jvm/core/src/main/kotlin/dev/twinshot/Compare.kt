package dev.twinshot

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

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
 * lines, and strings where both sides have one) and controls by position.
 * Text inside a control of either side belongs to that control and is not
 * checked. Text that cannot be checked is listed in notes.
 *
 * Notes are of two kinds. `unchecked` notes name what was not compared (what
 * a capture left out, or a part the comparison could not check): the screen
 * is unverified, not passed, until they are approved. `info` notes only
 * record how something was compared.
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
    /** Screenshot pixels per dp/pt; a whole number (checked when loading). */
    val scale: Int = round(capture.scale).toInt()
    val height: Int get() = logical.height
    val width: Int get() = logical.width
}

/** What a finding reports. */
@Serializable
enum class Check {
    @SerialName("pixels") PIXELS,
    @SerialName("spacing") SPACING,
    @SerialName("text_content") TEXT_CONTENT,
    @SerialName("text_missing") TEXT_MISSING,
    @SerialName("text_extra") TEXT_EXTRA,
    @SerialName("text_size") TEXT_SIZE,
    @SerialName("text_position") TEXT_POSITION,
    @SerialName("text_color") TEXT_COLOR,
    @SerialName("text_lines") TEXT_LINES,
    @SerialName("control_missing") CONTROL_MISSING,
    @SerialName("control_position") CONTROL_POSITION,
    @SerialName("control_extra") CONTROL_EXTRA,
    @SerialName("canvas") CANVAS,
    ;

    val id: String get() = serializer().descriptor.getElementName(ordinal)
}

/** How far (dp) an area has to move to match; written as `[dx, dy]`. */
@Serializable(with = MoveAsList::class)
data class Move(val dx: Int, val dy: Int)

object MoveAsList : KSerializer<Move> {
    private val list = ListSerializer(Int.serializer())
    override val descriptor: SerialDescriptor = SerialDescriptor("dev.twinshot.Move", list.descriptor)
    override fun serialize(encoder: Encoder, value: Move) = encoder.encodeSerializableValue(list, listOf(value.dx, value.dy))
    override fun deserialize(decoder: Decoder): Move = decoder.decodeSerializableValue(list).let { Move(it[0], it[1]) }
}

/** Bounds of the shape a differing area belongs to, on each side. */
@Serializable
data class Shape(val base: Rect, val target: Rect)

/**
 * One reported difference. The properties after `target` are the details
 * that apply to its check; the others stay null and are not written.
 */
@Serializable
class Finding(
    val check: Check,
    var label: String,
    var message: String,
    var base: Rect?,
    var target: Rect?,
    var area: Double? = null,
    @SerialName("shape_share") val shapeShare: Double? = null,
    @SerialName("base_color") val baseColor: String? = null,
    @SerialName("target_color") val targetColor: String? = null,
    val moved: Move? = null,
    val shape: Shape? = null,
    val shift: Double? = null,
    val gradual: Boolean? = null,
    val expected: String? = null,
    val actual: String? = null,
    val delta: List<Double>? = null,
    @SerialName("delta_e") val deltaE: Double? = null,
    @SerialName("base_lines") val baseLines: Int? = null,
    @SerialName("target_lines") val targetLines: Int? = null,
    var approved: Boolean = false,
    /** Short and stable for the same difference: from the screen, the check and the label. Selects findings to approve. */
    var id: String? = null,
)

/**
 * Gives each finding of [screen] its id: the first 10 hex digits of SHA-256 over the screen, check and label.
 * Findings with the same check and label (two missing switches are both "switch") are told apart by their
 * order, which then joins the hash; the first keeps the plain id.
 */
fun assignIds(screen: String, findings: List<Finding>) {
    val seen = HashMap<Pair<Check, String>, Int>()
    for (finding in findings) {
        val n = seen.getOrDefault(finding.check to finding.label, 0)
        seen[finding.check to finding.label] = n + 1
        val key = "$screen\u0000${finding.check.id}\u0000${finding.label}" + (if (n > 0) "\u0000$n" else "")
        finding.id = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(10)
    }
}

/** Gives each unchecked note of [screen] its id, as [assignIds] does for findings, from the screen and the message. */
fun assignNoteIds(screen: String, notes: List<Note>) {
    val seen = HashMap<String, Int>()
    for (note in notes) {
        if (note.kind != NoteKind.UNCHECKED) continue
        val n = seen.getOrDefault(note.message, 0)
        seen[note.message] = n + 1
        val key = "$screen\u0000${note.kind.id}\u0000${note.message}" + (if (n > 0) "\u0000$n" else "")
        note.id = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(10)
    }
}

/**
 * The result of a screen: `fail` while findings are open, else `unverified` while unchecked notes are open
 * (no difference was found, but part of the screen was not compared), else `pass`.
 */
@Serializable
enum class Status {
    @SerialName("pass") PASS,
    @SerialName("fail") FAIL,
    @SerialName("unverified") UNVERIFIED,
    ;

    val id: String get() = serializer().descriptor.getElementName(ordinal)

    companion object {
        fun of(openFindings: List<Finding>, openNotes: List<Note>) = when {
            openFindings.isNotEmpty() -> FAIL
            openNotes.isNotEmpty() -> UNVERIFIED
            else -> PASS
        }
    }
}

/** Shares of the screen compared as pixels, masked as text and masked as platform controls. */
@Serializable
data class Coverage(val compared: Double, val text: Double, val native: Double)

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
    /** What was not compared (`unchecked`), and records of how something was compared (`info`). */
    val notes: List<Note> = emptyList(),
) {
    init {
        assignNoteIds(name, notes)
    }

    val openFindings: List<Finding> get() = findings.filter { !it.approved }
    /** Unchecked notes not approved: parts of the screen nobody has looked at. */
    val openNotes: List<Note> get() = notes.filter { it.kind == NoteKind.UNCHECKED && !it.approved }
    val status: Status get() = Status.of(openFindings, openNotes)
    val passed: Boolean get() = status == Status.PASS

    fun coverage(): Coverage {
        val total = mask.size.toDouble()
        return Coverage(
            Py.round(mask.count { it.toInt() == 0 } / total, 4),
            Py.round(mask.count { it.toInt() == MASK_TEXT } / total, 4),
            Py.round(mask.count { it.toInt() == MASK_NATIVE } / total, 4),
        )
    }
}

fun prepare(capture: Capture, tol: Tolerance): Side {
    val scale = round(capture.scale)
    if (abs(capture.scale - scale) > 1e-6 || scale < 1) {
        throw IllegalArgumentException(
            "${capture.screenshot}: scale ${capture.scale} is not a whole number; capture at 1x, 2x or 3x (e.g. Robolectric qualifiers such as xxhdpi)",
        )
    }
    val (rgb, logical) = loadScreenshot(capture.screenshot, capture.size)
    val expectedWidth = capture.size.width * scale
    val expectedHeight = capture.size.height * scale
    if (abs(rgb.width - expectedWidth) >= 1 || abs(rgb.height - expectedHeight) >= 1) {
        throw IllegalArgumentException(
            "${capture.screenshot}: the image is ${rgb.width}x${rgb.height} px, but size × scale is " +
                "${Py.g(expectedWidth)}x${Py.g(expectedHeight)} px",
        )
    }
    val lab = rgbToLab(rgb)
    val screen = Rect(0.0, 0.0, capture.size.width, capture.size.height)
    // Only the part on screen is drawn: text cut off at the bottom edge is where its visible part is.
    val clipped = capture.elements.mapNotNull { e -> clip(e.frame, screen)?.let { e.copy(frame = it) } }
    val hidden = clipped.filter { it.kind == Kind.TEXT && covered(it, clipped, lab, scale.toInt(), tol) }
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

/** The pixels a rect covers at [scale], grown by [pad] and clipped to [height] x [width]. */
private fun rectPixels(rect: Rect, scale: Int, height: Int, width: Int, pad: Int): Box {
    val x0 = min(max(floor(rect.x * scale).toInt() - pad, 0), width)
    val y0 = min(max(floor(rect.y * scale).toInt() - pad, 0), height)
    val x1 = min(max(ceil((rect.x + rect.w) * scale).toInt() + pad, x0), width)
    val y1 = min(max(ceil((rect.y + rect.h) * scale).toInt() + pad, y0), height)
    return Box(y0, x0, y1, x1)
}

private fun Mask.fill(box: Box) = fill(box.y0, box.y1, box.x0, box.x1)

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
    val box = rectPixels(element.frame, scale, lab.height, lab.width, 0)
    val free = Mask(box.height, box.width, BooleanArray(box.height * box.width) { true })
    for (other in elements) {
        if (other === element || other.kind != Kind.TEXT) continue
        val o = rectPixels(other.frame, scale, lab.height, lab.width, 0)
        free.fill(o.y0 - box.y0, o.y1 - box.y0, o.x0 - box.x0, o.x1 - box.x0, false)
    }
    val freeCount = free.count()
    if (free.data.isEmpty() || freeCount < COVERED_FREE_SHARE * free.data.size) return false
    val indices = free.indices().map { (box.y0 + it / box.width) * lab.width + box.x0 + it % box.width }.toIntArray()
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
    val elements = side.elements.map { it.copy(frame = movedRect(it.frame)) }
    val capture = side.capture.copy(components = side.capture.components.map { it.copy(frame = movedRect(it.frame)) })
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
    val top = rows[floor(rect.y * scale).toInt().coerceIn(0, last)]
    val bottom = rows[(ceil((rect.y + rect.h) * scale).toInt() - 1).coerceIn(0, last)] + 1
    return Rect(rect.x, top.toDouble() / scale, rect.w, (bottom - top).toDouble() / scale)
}

fun compare(baseCapture: Capture, targetCapture: Capture, tol: Tolerance): Result {
    val base = prepare(baseCapture, tol)
    val target = prepare(targetCapture, tol)
    if (base.rgb.height != target.rgb.height || base.rgb.width != target.rgb.width || base.scale != target.scale) {
        val finding = Finding(
            Check.CANVAS, "screen",
            "rendering is ${target.rgb.width}x${target.rgb.height} px instead of ${base.rgb.width}x${base.rgb.height} px",
            null, null,
        )
        assignIds(baseCapture.name, listOf(finding))
        return Result(
            baseCapture.name, base, target, target, listOf(finding), ByteArray(base.height * base.width), Mask(base.height, base.width),
            captureNotes(base, target),
        )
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

/** The notes of each capture (such as a presented sheet it left out), saying which side they are from. */
private fun captureNotes(base: Side, target: Side): List<Note> =
    base.capture.notes.map { Note(it.kind, "in the base: ${it.message}") } + target.capture.notes.map { Note(it.kind, "in the target: ${it.message}") }

/** Compare with the target's rows rearranged by [rows]; [baseMasked] is given when they are aligned. */
private fun compareRows(name: String, base: Side, original: Side, rows: IntArray, baseMasked: Mask?, tol: Tolerance): Result {
    val scale = base.scale
    val target = if (baseMasked != null) warp(original, rows) else original
    val masks = masks(base, target)
    val excluded = masks.text.or(masks.native)
    val strength = differing(base.lab, target.lab, excluded, scale, tol.colorDeltaE)
    val bad = Mask(base.rgb.height, base.rgb.width, BooleanArray(strength.size) { strength[it] > tol.colorDeltaE })

    val logicalMask = ByteArray(base.height * base.width)
    val textLogical = toLogical(masks.text, scale)
    val nativeLogical = toLogical(masks.native, scale)
    for (i in logicalMask.indices) {
        if (textLogical.data[i]) logicalMask[i] = MASK_TEXT.toByte()
        else if (nativeLogical.data[i]) logicalMask[i] = MASK_NATIVE.toByte()
    }

    val findings = mutableListOf<Finding>()
    if (baseMasked != null) findings += spacingFindings(base, rows, baseMasked)
    findings += pixelFindings(base, target, original, bad, strength, toLogical(excluded, scale), tol)
    val text = textFindings(base, target, masks.regions, tol)
    val notes = (captureNotes(base, original) + text.notes).toMutableList()
    for ((side, which) in listOf(base to "base", original to "target")) {
        for (element in side.hidden) {
            val (x, y, w, h) = element.frame.rounded().map { Py.roundInt(it) }
            notes.add(Note(NoteKind.INFO, "text ${Py.repr(element.text.orEmpty())} at ($x, $y) ${w}x$h is not visible in the $which (covered); not compared"))
        }
    }
    for ((side, which) in listOf(base to "base", original to "target")) {
        for (element in side.elements) if (element.kind == Kind.TEXT && inControl(element, base, original)) {
            val (x, y, w, h) = element.frame.rounded().map { Py.roundInt(it) }
            notes.add(Note(NoteKind.INFO, "text ${Py.repr(element.text.orEmpty())} at ($x, $y) ${w}x$h in the $which is inside a platform control; not compared"))
        }
    }
    findings += text.findings
    findings += controlFindings(base, target, tol)
    if (baseMasked != null) for (finding in findings) finding.target = unwarp(finding.target, rows, scale)
    assignIds(name, findings)
    return Result(name, base, original, target, findings, logicalMask, toLogical(bad, scale), notes)
}

private fun spacingFindings(base: Side, rows: IntArray, baseMasked: Mask): List<Finding> {
    val findings = mutableListOf<Finding>()
    val width = base.width.toDouble()
    val reported = Align.stretches(rows, base.lab, baseMasked, base.scale, SPACING_LIMIT)
    val drift = Align.gradual(rows, base.lab, baseMasked, base.scale, SPACING_LIMIT)
    if (drift != null) {
        val rect = Rect(0.0, drift.first, width, max(drift.worst - drift.first, 1.0))
        val direction = if (drift.shift > 0) "down" else "up"
        findings.add(
            Finding(
                Check.SPACING, "gradual spacing from y=${Py.fixed(drift.first, 0)}",
                "the target's content drifts $direction by ${Py.fixed(abs(drift.shift), 1)} dp between y=${Py.fixed(drift.first, 0)} and " +
                    "y=${Py.fixed(drift.worst, 0)}, in steps under ${Py.g(SPACING_LIMIT)} dp each (e.g. every item slightly taller)",
                rect, rect, shift = drift.shift, gradual = true,
            ),
        )
    }
    for (stretch in reported) {
        val rect = Rect(0.0, stretch.y, width, 1.0)
        val direction = if (stretch.shift > 0) "more" else "less"
        findings.add(
            Finding(
                Check.SPACING, "spacing at y=${Py.fixed(stretch.y, 0)}",
                "the target has ${Py.fixed(abs(stretch.shift), 1)} dp $direction vertical space at y=${Py.fixed(stretch.y, 0)}",
                rect, rect, shift = stretch.shift,
            ),
        )
    }
    return findings
}

// --------------------------------------------------------------------------
// Masks

/**
 * Masks from both sides: [text] and [native] (controls) at screenshot
 * resolution, grown by 1dp, which are excluded from the pixel comparison; and
 * the text [regions] at 1px per dp, one connected region per line of text,
 * which are checked as text.
 */
private class Masks(val text: Mask, val native: Mask, val regions: Mask)

private fun masks(base: Side, target: Side): Masks {
    val h = base.rgb.height
    val w = base.rgb.width
    val scale = base.scale
    val masks = Masks(Mask(h, w), Mask(h, w), Mask(base.height, base.width))
    for (side in listOf(base, target)) {
        for (element in side.elements) {
            val box = rectPixels(element.frame, scale, h, w, scale)
            if (element.kind.native) {
                masks.native.fill(box)
            } else {
                masks.text.fill(box)
                if (!inControl(element, base, target)) masks.regions.fill(rectPixels(element.frame, 1, base.height, base.width, 0))
            }
        }
    }
    return masks
}

/**
 * Whether text lies inside a platform control of either side: a title in one
 * side's navigation bar, where the other side draws its own bar. The control
 * is masked and checked as a control, so its text is not checked again.
 */
private fun inControl(text: Element, base: Side, target: Side): Boolean =
    (base.elements + target.elements).any { it.kind.native && it.frame.contains(text.frame.centerX, text.frame.centerY) }

/** Platform controls of one side, grown by 1dp, at screenshot resolution. */
private fun ownControls(side: Side): Mask {
    val mask = Mask(side.rgb.height, side.rgb.width)
    for (element in side.elements) if (element.kind.native) mask.fill(rectPixels(element.frame, side.scale, mask.height, mask.width, side.scale))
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
    val lowA = DoubleArray(3)
    val highA = DoubleArray(3)
    val lowB = DoubleArray(3)
    val highB = DoubleArray(3)
    val ca = DoubleArray(3)
    val cb = DoubleArray(3)
    val ad = a.data
    val bd = b.data
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        val p = i * 3
        if (excluded.data[i] || deltaE(ad, p, bd, p) <= limit) continue
        for (c in 0 until 3) {
            lowA[c] = ad[p + c]; highA[c] = ad[p + c]; lowB[c] = bd[p + c]; highB[c] = bd[p + c]
        }
        for (dy in -scale..scale) {
            val ny = (y + dy).coerceIn(0, h - 1)
            for (dx in -scale..scale) {
                val q = (ny * w + (x + dx).coerceIn(0, w - 1)) * 3
                for (c in 0 until 3) {
                    lowA[c] = min(lowA[c], ad[q + c]); highA[c] = max(highA[c], ad[q + c])
                    lowB[c] = min(lowB[c], bd[q + c]); highB[c] = max(highB[c], bd[q + c])
                }
            }
        }
        for (c in 0 until 3) {
            ca[c] = ad[p + c].coerceIn(lowB[c], highB[c]); cb[c] = bd[p + c].coerceIn(lowA[c], highA[c])
        }
        out[i] = max(deltaE(ad, p, ca, 0), deltaE(bd, p, cb, 0))
    }
    return out
}

/** ΔE from each pixel to the box of colors within [reach] pixels on the other image. Anti-aliased pixels are blends of their neighbors and fall inside. */
fun outsideRange(pixels: Lab, other: Lab, reach: Int): DoubleArray {
    val low = rangeFilter(other, reach, false)
    val high = rangeFilter(other, reach, true)
    val c = DoubleArray(3)
    return DoubleArray(pixels.size) { i ->
        for (k in 0 until 3) c[k] = pixels.data[i * 3 + k].coerceIn(low.data[i * 3 + k], high.data[i * 3 + k])
        deltaE(pixels.data, i * 3, c, 0)
    }
}

/** An 8-connected component: its pixel count and bounds. */
data class Cluster(val area: Int, val box: Box)

/** 8-connected components of [mask]. */
fun clusters(mask: Mask): List<Cluster> {
    val labels = label8(mask)
    val areas = labels.areas()
    return labels.objects().mapIndexed { i, box -> Cluster(areas[i], box) }
}

private fun pixelFindings(base: Side, target: Side, original: Side, bad: Mask, strength: DoubleArray, excluded: Mask, tol: Tolerance): List<Finding> {
    val scale = base.scale
    val labels = label8(bad)
    if (labels.count == 0) return emptyList()
    val areas = labels.areas().map { it.toDouble() / (scale * scale) }
    val findings = smallOnShape(base, target, labels, areas, excluded, tol).map { shapeFinding(base, target, labels, it) }.toMutableList()
    val kept = labels.mask(areas.indices.filter { areas[it] >= tol.minClusterArea }.map { it + 1 }.toSet())
    if (!kept.any()) return findings
    // The edges of one shape drawn a size smaller can fall apart (left and right once rows are aligned): report the shape once.
    class Sized(val pixels: Mask, val finding: Finding?)
    val sized = LinkedHashMap<Shape, Sized>()
    for (pixels in strongSplit(groups(kept, scale), strength, scale, tol)) {
        val finding = areaFinding(base, target, original, pixels, excluded, tol)
        val shape = finding.shape
        if (shape == null) {
            findings.add(finding)
            continue
        }
        val known = sized[shape]
        sized[shape] = if (known == null) Sized(pixels, finding) else Sized(known.pixels.or(pixels), null)
    }
    for (entry in sized.values) findings.add(entry.finding ?: areaFinding(base, target, original, entry.pixels, excluded, tol))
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
        val threshold = STRONG_RATIO * median(group.indices().map { strength[it] }.toDoubleArray())
        val strong = Mask(group.height, group.width, BooleanArray(group.data.size) { group.data[it] && strength[it] > threshold })
        val parts = groups(strong, scale).filter { it.count().toDouble() / (scale * scale) >= tol.minClusterArea }
        if (parts.isEmpty() || parts.sumOf { it.count() } > STRONG_SHARE * group.count()) {
            out.add(group)
            continue
        }
        val rest = parts.fold(group) { acc, part -> acc.andNot(part) }
        out.addAll(parts)
        if (rest.count().toDouble() / (scale * scale) >= tol.minClusterArea) out.add(rest)
    }
    return out
}

private fun areaFinding(base: Side, target: Side, original: Side, pixels: Mask, excluded: Mask, tol: Tolerance): Finding {
    val scale = base.scale
    val box = requireNotNull(pixels.bounds()) { "an area has pixels" }
    val rect = Rect(box.x0.toDouble() / scale, box.y0.toDouble() / scale, box.width.toDouble() / scale, box.height.toDouble() / scale)
    val indices = pixels.indices()
    val area = indices.size.toDouble() / (scale * scale)
    val colorA = labToHex(medianColor(base.lab, indices))
    val colorB = labToHex(medianColor(target.lab, indices))
    val label = areaLabel(rect, components(base, target))
    val message = "$label differs over ${Py.fixed(area, 0)} dp² ($colorA → $colorB)"
    val moved = movement(base, target, excluded, rect, tol)
    if (moved != null) {
        return Finding(Check.PIXELS, label, message + movedText(moved), rect, rect, Py.round(area, 1), baseColor = colorA, targetColor = colorB, moved = moved)
    }
    val shape = drawnSize(base, target, original, pixels, tol)
        ?: return Finding(Check.PIXELS, label, message, rect, rect, Py.round(area, 1), baseColor = colorA, targetColor = colorB)
    val (a, b) = shape
    val sizeText = "; the shape at (${Py.fixed(a.x, 0)}, ${Py.fixed(a.y, 0)}) ${Py.fixed(a.w, 0)}x${Py.fixed(a.h, 0)} is drawn " +
        "${Py.fixed(b.w, 0)}x${Py.fixed(b.h, 0)} at (${Py.fixed(b.x, 0)}, ${Py.fixed(b.y, 0)}) in the target"
    return Finding(Check.PIXELS, label, message + sizeText, rect, rect, Py.round(area, 1), baseColor = colorA, targetColor = colorB, shape = shape)
}

private fun movedText(moved: Move) = "; in the target it is offset by (${Py.signed(moved.dx)}, ${Py.signed(moved.dy)})"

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
private fun drawnSize(base: Side, target: Side, original: Side, pixels: Mask, tol: Tolerance): Shape? {
    val area = toLogical(pixels, base.scale).bounds() ?: return null
    val height = base.height
    val width = base.width
    // The surroundings are taken right around the area: farther out they are other content (a photo, the screen background) and the shape would grow into it.
    val near = Box(max(area.y0 - SHAPE_MARGIN, 0), max(area.x0 - SHAPE_MARGIN, 0), min(area.y1 + SHAPE_MARGIN, height), min(area.x1 + SHAPE_MARGIN, width))
    val ring = buildList {
        for (y in near.y0 until near.y1) for (x in near.x0 until near.x1) if (y !in area.y0 until area.y1 || x !in area.x0 until area.x1) add(y * width + x)
    }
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
        val window = Box(max(area.y0 - margin, 0), max(area.x0 - margin, 0), min(area.y1 + margin, height), min(area.x1 + margin, width))
        val bounds = mutableListOf<Rect>()
        for (lab in listOf(base.logical, original.logical)) {
            val drawn = Mask(window.height, window.width)
            for (y in 0 until window.height) for (x in 0 until window.width) {
                val p = ((window.y0 + y) * width + window.x0 + x) * 3
                val toShape = deltaE(lab.data, p, shapeColor, 0)
                drawn[y, x] = toShape < deltaE(lab.data, p, surroundings, 0) && toShape <= SHAPE_COLOR_REACH
            }
            val shapes = label8(drawn)
            val touching = labelsIn(shapes, area.y0 - window.y0, area.y1 - window.y0, area.x0 - window.x0, area.x1 - window.x0)
            if (touching.isEmpty()) return null
            val shape = shapes.mask(touching)
            if (reachesEdge(shape, window, height, width)) break
            val s = requireNotNull(shape.bounds()) { "a shape has pixels" }
            bounds.add(Rect((window.x0 + s.x0).toDouble(), (window.y0 + s.y0).toDouble(), s.width.toDouble(), s.height.toDouble()))
        }
        if (bounds.size < 2) continue
        val (a, b) = bounds
        if (abs(a.w - b.w) <= tol.size && abs(a.h - b.h) <= tol.size) return null
        return Shape(a, b)
    }
    return null
}

/** The labels present in rows [y0, y1) and columns [x0, x1). */
private fun labelsIn(labels: Labels, y0: Int, y1: Int, x0: Int, x1: Int): Set<Int> = buildSet {
    for (y in y0 until y1) for (x in x0 until x1) labels[y, x].let { if (it != 0) add(it) }
}

/** Whether a shape touches an edge of its [window] that is not the screen's: then it is looked for wider. */
private fun reachesEdge(shape: Mask, window: Box, height: Int, width: Int): Boolean {
    val h = shape.height
    val w = shape.width
    return (window.y0 > 0 && (0 until w).any { shape[0, it] }) ||
        (window.y1 < height && (0 until w).any { shape[h - 1, it] }) ||
        (window.x0 > 0 && (0 until h).any { shape[it, 0] }) ||
        (window.x1 < width && (0 until h).any { shape[it, w - 1] })
}

/** Prefer the side being fixed; either platform can supply components. */
private fun components(base: Side, target: Side): List<Component> = target.capture.components.ifEmpty { base.capture.components }

/** One moved shape leaves two differing areas (where it was and where it is) that both match after the same shift: report them as one finding. */
private fun mergeMoves(findings: List<Finding>, components: List<Component>): List<Finding> {
    val merged = mutableListOf<Finding>()
    for (finding in findings) {
        val moved = finding.moved
        val b = finding.base
        val partner = if (moved == null || b == null) null else merged.firstOrNull {
            val a = it.base
            it.moved == moved && a != null && gap(a, b) <= max(abs(moved.dx), abs(moved.dy)) + GROUP_GAP
        }
        val a = partner?.base
        if (partner == null || moved == null || a == null || b == null) {
            merged.add(finding)
            continue
        }
        val x0 = min(a.x, b.x)
        val y0 = min(a.y, b.y)
        val rect = Rect(x0, y0, max(a.x + a.w, b.x + b.w) - x0, max(a.y + a.h, b.y + b.h) - y0)
        val area = (partner.area ?: 0.0) + (finding.area ?: 0.0)
        val label = areaLabel(rect, components)
        partner.label = label
        partner.base = rect
        partner.target = rect
        partner.area = Py.round(area, 1)
        partner.message = "$label differs over ${Py.fixed(area, 0)} dp² (${partner.baseColor} → ${partner.targetColor})" + movedText(moved)
    }
    return merged
}

private fun gap(a: Rect, b: Rect): Double {
    val dx = maxOf(b.x - (a.x + a.w), a.x - (b.x + b.w), 0.0)
    val dy = maxOf(b.y - (a.y + a.h), a.y - (b.y + b.h), 0.0)
    return max(dx, dy)
}

/** Bounds in dp, ends inclusive. */
private data class ShapeKey(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

/** A shape with small differing areas on it: their labels, the shape's area and their total area (dp²). */
private class SmallShape(val key: ShapeKey, val labels: List<Int>, val shapeArea: Double, val total: Double)

/**
 * Shapes on which differing areas below `min_cluster_area` together cover at
 * least SHAPE_SHARE of the shape.
 *
 * The shape is what is drawn around the area on either side (pixels that
 * differ from the local background), so a small icon drawn a size larger fails
 * even though each differing sliver is small. Shapes larger than the search
 * window (cards, photos) are left to `min_cluster_area`.
 */
private fun smallOnShape(base: Side, target: Side, labels: Labels, areas: List<Double>, excluded: Mask, tol: Tolerance): List<SmallShape> {
    val small = areas.indices.filter { areas[it] < tol.minClusterArea }.map { it + 1 }
    if (small.isEmpty()) return emptyList()
    val parts = labels.objects()
    val totals = LinkedHashMap<ShapeKey, MutableList<Int>>()
    val shapeArea = HashMap<ShapeKey, Double>()
    for (index in small) {
        val (key, area) = shapeAround(base, target, parts[index - 1], excluded) ?: continue
        totals.getOrPut(key) { mutableListOf() }.add(index)
        shapeArea[key] = max(shapeArea[key] ?: 0.0, area)
    }
    return totals.mapNotNull { (key, indices) ->
        var total = 0.0
        for (i in indices) total += areas[i - 1]
        val area = shapeArea.getValue(key)
        if (total >= SHAPE_MIN_AREA && total >= SHAPE_SHARE * area) SmallShape(key, indices, area, total) else null
    }
}

private fun shapeFinding(base: Side, target: Side, labels: Labels, shape: SmallShape): Finding {
    val k = shape.key
    val rect = Rect(k.x0.toDouble(), k.y0.toDouble(), (k.x1 - k.x0 + 1).toDouble(), (k.y1 - k.y0 + 1).toDouble())
    val pixels = labels.mask(shape.labels.toSet()).indices()
    val colorA = labToHex(medianColor(base.lab, pixels))
    val colorB = labToHex(medianColor(target.lab, pixels))
    val label = areaLabel(rect, components(base, target)).replaceFirst("area at", "shape at")
    val share = shape.total / shape.shapeArea
    return Finding(
        Check.PIXELS, label,
        "$label differs over ${Py.fixed(shape.total, 0)} dp², ${Py.percent(share)} of the shape ($colorA → $colorB)",
        rect, rect, area = Py.round(shape.total, 1), shapeShare = Py.round(share, 3), baseColor = colorA, targetColor = colorB,
    )
}

/** Bounds and area (dp²) of the shape a differing area (at screenshot resolution) is on, or null when there is none or it is larger than the search allows. */
private data class FoundShape(val key: ShapeKey, val area: Double)

private fun shapeAround(base: Side, target: Side, part: Box, excluded: Mask): FoundShape? {
    val scale = base.scale
    val height = base.height
    val width = base.width
    val area = Box(part.y0 / scale, part.x0 / scale, -(-part.y1).floorDiv(scale), -(-part.x1).floorDiv(scale))
    for (margin in listOf(SHAPE_MARGIN, 2 * SHAPE_MARGIN, 4 * SHAPE_MARGIN)) {
        val window = Box(max(area.y0 - margin, 0), max(area.x0 - margin, 0), min(area.y1 + margin, height), min(area.x1 + margin, width))
        val pixels = IntArray(window.height * window.width) { (window.y0 + it / window.width) * width + window.x0 + it % window.width }
        val background = dominant(base.logical, pixels)
        val drawn = Mask(window.height, window.width)
        for (k in pixels.indices) {
            val p = pixels[k] * 3
            drawn.data[k] = !excluded.data[pixels[k]] &&
                (deltaE(base.logical.data, p, background, 0) > SHAPE_DELTA_E || deltaE(target.logical.data, p, background, 0) > SHAPE_DELTA_E)
        }
        val shapes = label8(drawn)
        val touching = labelsIn(
            shapes,
            max(area.y0 - window.y0 - 1, 0), min(area.y1 - window.y0 + 1, window.height),
            max(area.x0 - window.x0 - 1, 0), min(area.x1 - window.x0 + 1, window.width),
        )
        if (touching.isEmpty()) return null
        val shape = shapes.mask(touching)
        if (reachesEdge(shape, window, height, width)) continue
        val s = requireNotNull(shape.bounds()) { "a shape has pixels" }
        return FoundShape(ShapeKey(window.x0 + s.x0, window.y0 + s.y0, window.x0 + s.x1 - 1, window.y0 + s.y1 - 1), shape.count().toDouble())
    }
    return null
}

private fun componentAt(x: Double, y: Double, components: List<Component>): Component? =
    // Smallest wins; among equal sizes the later (deeper) one.
    components.filter { it.frame.contains(x, y) }.reversed().minByOrNull { it.frame.w * it.frame.h }

/** The most common color (quantized to ΔE 2 steps) of the [pixels], averaged. */
private fun dominant(lab: Lab, pixels: IntArray): DoubleArray {
    data class Bin(val l: Int, val a: Int, val b: Int)
    val bins = Array(pixels.size) { k ->
        val p = pixels[k] * 3
        Bin(round(lab.data[p] / 2).toInt(), round(lab.data[p + 1] / 2).toInt(), round(lab.data[p + 2] / 2).toInt())
    }
    val counts = bins.groupingBy { it }.eachCount()
    // numpy.unique sorts the quantized colors; argmax takes the first of the most common.
    val best = counts.entries.sortedWith(compareBy({ it.key.l }, { it.key.a }, { it.key.b })).maxBy { it.value }.key
    val sum = DoubleArray(3)
    var n = 0
    for (k in pixels.indices) if (bins[k] == best) {
        for (c in 0 until 3) sum[c] += lab.data[pixels[k] * 3 + c]
        n++
    }
    return DoubleArray(3) { sum[it] / n }
}

/** The shift (dp) that makes the area match, if shifting explains it. */
private fun movement(base: Side, target: Side, excluded: Mask, rect: Rect, tol: Tolerance): Move? {
    val height = base.height
    val width = base.width
    val crop = Box(max(floor(rect.y).toInt() - 2, 0), max(floor(rect.x).toInt() - 2, 0), min(ceil(rect.y + rect.h).toInt() + 2, height), min(ceil(rect.x + rect.w).toInt() + 2, width))
    var keepCount = 0
    for (y in crop.y0 until crop.y1) for (x in crop.x0 until crop.x1) if (!excluded[y, x]) keepCount++
    val scores = LinkedHashMap<Move, Int>()
    for (dy in -MOVE_SEARCH..MOVE_SEARCH) for (dx in -MOVE_SEARCH..MOVE_SEARCH) {
        val ty0 = crop.y0 + dy
        val tx0 = crop.x0 + dx
        if (ty0 < 0 || tx0 < 0 || ty0 + crop.height > height || tx0 + crop.width > width) continue
        var validCount = 0
        var score = 0
        for (y in 0 until crop.height) for (x in 0 until crop.width) {
            if (excluded[crop.y0 + y, crop.x0 + x] || excluded[ty0 + y, tx0 + x]) continue
            validCount++
            if (deltaE(base.logical.data, ((crop.y0 + y) * width + crop.x0 + x) * 3, target.logical.data, ((ty0 + y) * width + tx0 + x) * 3) > tol.colorDeltaE) score++
        }
        if (validCount >= 0.5 * keepCount) scores[Move(dx, dy)] = score
    }
    val still = scores[Move(0, 0)]
    if (still == null || still == 0) return null
    // The fewest differing pixels; among equal scores the smallest shift, then the first tried.
    val best = scores.entries.minWith(compareBy({ it.value }, { abs(it.key.dx) + abs(it.key.dy) })).key
    if (best == Move(0, 0) || scores.getValue(best) > 0.1 * still) return null
    return best
}

/** Where an area is: the innermost app component containing its center when the capture has components, otherwise its coordinates. */
private fun areaLabel(rect: Rect, components: List<Component> = emptyList()): String {
    val (x, y, w, h) = rect.rounded().map { Py.roundInt(it) }
    val position = "area at ($x, $y) ${w}x$h"
    val component = componentAt(rect.centerX, rect.centerY, components) ?: return position
    return "$position in ${component.describe()}"
}

// --------------------------------------------------------------------------
// Text

private class Ink(val rect: Rect, val color: DoubleArray, val lines: Int)

/** Glyph ink inside a text [region] (1px per dp, placed at [window]), from full-resolution pixels. */
private fun ink(side: Side, region: Mask, window: Box): Ink? {
    val scale = side.scale
    val fy0 = window.y0 * scale
    val fx0 = window.x0 * scale
    val fh = window.height * scale
    val fw = window.width * scale
    val w = side.lab.width
    fun full(i: Int) = (fy0 + i / fw) * w + fx0 + i % fw
    val inside = BooleanArray(fh * fw) { region[(it / fw) / scale, (it % fw) / scale] }
    val ring = inside.indices.filter { !inside[it] }.map { full(it) }.toIntArray()
    if (ring.isEmpty()) return null
    val background = medianColor(side.lab, ring)
    val distance = DoubleArray(fh * fw) { deltaE(side.lab.data, full(it) * 3, background, 0) }
    val ink = Mask(fh, fw, BooleanArray(fh * fw) { distance[it] > INK_DELTA_E && inside[it] })
    val box = ink.bounds() ?: return null
    val rect = Rect((fx0 + box.x0).toDouble() / scale, (fy0 + box.y0).toDouble() / scale, box.width.toDouble() / scale, box.height.toDouble() / scale)
    val inkIndices = ink.indices()
    val cut = percentile(inkIndices.map { distance[it] }.toDoubleArray(), 75.0)
    val color = medianColor(side.lab, inkIndices.filter { distance[it] >= cut }.map { full(it) }.toIntArray())
    val maxGap = max(1, floor(1.5 * scale).toInt())
    var lines = 0
    var gapRows = 0
    var insideLine = false
    for (y in 0 until fh) {
        if ((0 until fw).any { ink[y, it] }) {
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

private class TextResult(val findings: List<Finding>, val notes: List<Note>)

private fun textFindings(base: Side, target: Side, text: Mask, tol: Tolerance): TextResult {
    val findings = mutableListOf<Finding>()
    val notes = mutableListOf<Note>()
    val labels = label8(text)
    for ((i, part) in labels.objects().withIndex()) {
        val index = i + 1
        // One dp of background around the region, for the background color.
        val window = Box(max(part.y0 - 1, 0), max(part.x0 - 1, 0), min(part.y1 + 1, text.height), min(part.x1 + 1, text.width))
        val region = Mask(window.height, window.width)
        for (y in window.y0 until window.y1) for (x in window.x0 until window.x1) region[y - window.y0, x - window.x0] = labels[y, x] == index
        val rect = Rect(window.x0.toDouble(), window.y0.toDouble(), window.width.toDouble(), window.height.toDouble())
        val label = areaLabel(rect, components(base, target)).replaceFirst("area at", "text at")
        // Pair by region only. Wording is the value being checked, never a matching key. Joining runs also allows different view decomposition.
        fun texts(side: Side) = side.elements
            .filter { it.kind == Kind.TEXT && rect.contains(it.frame.centerX, it.frame.centerY) }
            .sortedWith(compareBy({ it.frame.y }, { it.frame.x }))
        fun wording(side: Side) = texts(side).joinToString("") { it.text.orEmpty() }
        val expected = wording(base)
        val actual = wording(target)
        // Text without a string shows what changes with time (an iOS timer); its wording cannot be compared, so the screen is unverified until approved.
        val timed = listOf(base to "base", target to "target").filter { (side, _) -> texts(side).any { it.text == null } }.map { it.second }
        if (timed.isNotEmpty()) {
            notes.add(Note(NoteKind.UNCHECKED, "$label in the ${timed.joinToString(" and the ")} changes with time and has no fixed string; wording not checked"))
        } else if (expected != actual) {
            findings.add(Finding(Check.TEXT_CONTENT, label, "$label says ${Py.repr(actual)} instead of ${Py.repr(expected)}", rect, rect, expected = expected, actual = actual))
        }
        val a = ink(base, region, window)
        val b = ink(target, region, window)
        when {
            a == null && b == null -> {
                notes.add(Note(NoteKind.INFO, "$label: no glyphs stand out from the background by ΔE ${Py.g(INK_DELTA_E)} on either side; drawn style not checked (wording checked)"))
                continue
            }
            b == null -> {
                findings.add(Finding(Check.TEXT_MISSING, label, "$label is not drawn in the target", a?.rect, null))
                continue
            }
            a == null -> {
                findings.add(Finding(Check.TEXT_EXTRA, label, "$label is only drawn in the target", null, b.rect))
                continue
            }
        }
        // Where a paragraph wraps is the platform's line breaking (e.g. Japanese breaks per character on Android and per word on iOS), so its line widths are not compared; height and lines are.
        val dw = if (a.lines > 1 || b.lines > 1) 0.0 else b.rect.w - a.rect.w
        val dh = b.rect.h - a.rect.h
        if (abs(dw) > tol.size || abs(dh) > tol.size) {
            findings.add(
                Finding(
                    Check.TEXT_SIZE, label, "$label is drawn ${Py.fixed(dw, 1, plus = true)} wider and ${Py.fixed(dh, 1, plus = true)} taller",
                    a.rect, b.rect, delta = listOf(Py.round(dw, 2), Py.round(dh, 2)),
                ),
            )
        }
        val dx = alignedDelta(a.rect.x, a.rect.w, b.rect.x, b.rect.w)
        val dy = alignedDelta(a.rect.y, a.rect.h, b.rect.y, b.rect.h)
        if (abs(dx) > tol.textPosition || abs(dy) > tol.textPosition) {
            findings.add(
                Finding(
                    Check.TEXT_POSITION, label, "$label is offset by (${Py.fixed(dx, 1, plus = true)}, ${Py.fixed(dy, 1, plus = true)})",
                    a.rect, b.rect, delta = listOf(Py.round(dx, 2), Py.round(dy, 2)),
                ),
            )
        }
        val distance = deltaE(a.color, b.color)
        if (distance > tol.colorDeltaE) {
            findings.add(
                Finding(
                    Check.TEXT_COLOR, label, "$label is ${labToHex(b.color)} instead of ${labToHex(a.color)}", a.rect, b.rect,
                    baseColor = labToHex(a.color), targetColor = labToHex(b.color), deltaE = Py.round(distance, 1),
                ),
            )
        }
        if (a.lines != b.lines) {
            findings.add(
                Finding(
                    Check.TEXT_LINES, label, "$label wraps to ${b.lines} line(s) instead of ${a.lines}", a.rect, b.rect,
                    baseLines = a.lines, targetLines = b.lines,
                ),
            )
        }
    }
    return TextResult(findings, notes)
}

/** Offset on whichever edge (start, center, end) agrees best. */
private fun alignedDelta(posA: Double, sizeA: Double, posB: Double, sizeB: Double): Double =
    listOf(posB - posA, (posB + sizeB / 2) - (posA + sizeA / 2), (posB + sizeB) - (posA + sizeA)).minBy { abs(it) }

// --------------------------------------------------------------------------
// Controls

private fun controlFindings(base: Side, target: Side, tol: Tolerance): List<Finding> {
    val controlsA = base.elements.filter { it.kind.native }
    val controlsB = target.elements.filter { it.kind.native }
    data class Candidate(val distance: Double, val i: Int, val j: Int)
    val candidates = buildList {
        for ((i, a) in controlsA.withIndex()) for ((j, b) in controlsB.withIndex()) {
            if (a.kind == b.kind) add(Candidate(hypot(a.frame.centerX - b.frame.centerX, a.frame.centerY - b.frame.centerY), i, j))
        }
    }.sortedWith(compareBy({ it.distance }, { it.i }, { it.j }))
    val pairs = HashMap<Int, Int>()
    val used = HashSet<Int>()
    for (c in candidates) if (c.i !in pairs && c.j !in used) {
        pairs[c.i] = c.j
        used.add(c.j)
    }
    val findings = mutableListOf<Finding>()
    for ((i, a) in controlsA.withIndex()) {
        val b = pairs[i]?.let { controlsB[it] }
        if (b == null) {
            findings.add(Finding(Check.CONTROL_MISSING, a.kind.id, "${a.kind.id} is not in the target", a.frame, null))
            continue
        }
        val dx = alignedDelta(a.frame.x, a.frame.w, b.frame.x, b.frame.w)
        val dy = alignedDelta(a.frame.y, a.frame.h, b.frame.y, b.frame.h)
        if (abs(dx) > tol.position || abs(dy) > tol.position) {
            findings.add(
                Finding(
                    Check.CONTROL_POSITION, a.kind.id, "${a.kind.id} is offset by (${Py.fixed(dx, 1, plus = true)}, ${Py.fixed(dy, 1, plus = true)})",
                    a.frame, b.frame, delta = listOf(Py.round(dx, 2), Py.round(dy, 2)),
                ),
            )
        }
    }
    for ((j, b) in controlsB.withIndex()) if (j !in used) findings.add(Finding(Check.CONTROL_EXTRA, b.kind.id, "${b.kind.id} is only in the target", null, b.frame))
    return findings
}
