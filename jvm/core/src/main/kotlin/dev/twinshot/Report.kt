package dev.twinshot

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.net.URLEncoder
import java.util.Properties
import javax.imageio.ImageIO

/** What the report keeps of one compared screen (the images are written while comparing). */
@Serializable
data class ScreenReport(
    val name: String,
    val passed: Boolean,
    val status: Status,
    val base: String,
    val target: String,
    val coverage: Coverage,
    val findings: List<Finding>,
    val notes: List<Note>,
) {
    val openFindings: List<Finding> get() = findings.filter { !it.approved }
    val openNotes: List<Note> get() = notes.filter { it.kind == NoteKind.UNCHECKED && !it.approved }

    companion object {
        fun of(r: Result) = ScreenReport(r.name, r.passed, r.status, r.base.capture.platform, r.target.capture.platform, r.coverage(), r.findings, r.notes)
    }
}

@Serializable
private data class StaleApproval(val screen: String, val check: String, val label: String)

@Serializable
private data class ReportJson(
    val schema: String,
    val tool: String,
    val passed: Boolean,
    val status: Status,
    val screens: List<ScreenReport>,
    @SerialName("missing_screens") val missingScreens: List<String>,
    @SerialName("extra_screens") val extraScreens: List<String>,
    @SerialName("stale_approvals") val staleApprovals: List<StaleApproval>,
)

/** The outcome of a run: the compared screens, screens only on one side, and approvals no finding used. */
data class Run(val screens: List<ScreenReport>, val missing: List<String>, val extra: List<String>, val stale: List<Approval>) {
    /** `fail` when a screen fails or is only on one side, else `unverified` when a screen is, else `pass`. */
    val status: Status get() = when {
        screens.any { it.status == Status.FAIL } || missing.isNotEmpty() || extra.isNotEmpty() -> Status.FAIL
        screens.any { it.status == Status.UNVERIFIED } -> Status.UNVERIFIED
        else -> Status.PASS
    }
    val passed: Boolean get() = status == Status.PASS
}

/** Report output: JSON for tools and agents, one annotated PNG per screen for humans, and optionally one HTML page that shows them together. */
object Report {
    const val SCHEMA = "twinshot/report@3"
    /** The version set in `jvm/gradle.properties`. */
    val VERSION: String = Properties().apply {
        Report::class.java.getResourceAsStream("version.properties").use { load(it) }
    }.getProperty("version")
    private const val PANEL_SCALE = 2
    /** Overlay colors for masked areas: text (blue), platform controls (orange). */
    private val SHADE = mapOf(MASK_TEXT to Color(26, 115, 232, 110), MASK_NATIVE to Color(242, 153, 0, 110))
    /** Outline and label of each side's own platform controls. */
    private val CONTROL = Color(196, 102, 0)

    fun json(run: Run): String = PRETTY.encodeToString(
        ReportJson.serializer(),
        ReportJson(
            SCHEMA, "twinshot $VERSION", run.passed, run.status, run.screens, run.missing, run.extra,
            run.stale.map { StaleApproval(it.screen, it.check, it.label) },
        ),
    )

    private fun coverageText(c: Coverage) =
        "${Py.percent(c.compared)} pixel-compared (text ${Py.percent(c.text)}, controls ${Py.percent(c.native)})"

    private fun counts(r: ScreenReport): String {
        val approved = r.findings.count { it.approved } + r.notes.count { it.approved }
        return "${r.openFindings.size} finding(s)" + (if (r.openNotes.isNotEmpty()) ", ${r.openNotes.size} not compared" else "") +
            (if (approved != 0) ", $approved approved" else "") + ", " + coverageText(r.coverage)
    }

    /** One screen's lines of the text summary: open findings, unchecked notes not approved, then the other notes. */
    fun summary(r: ScreenReport): List<String> =
        listOf("${r.status.id.uppercase()} ${r.name}: ${counts(r)}") +
            r.openFindings.map { "  [${it.check.id}] ${it.message}" } +
            r.openNotes.map { "  [${it.kind.id}] ${it.message}" } +
            r.notes.filter { it.kind == NoteKind.INFO }.map { "  note: ${it.message}" }

    /** The lines after all screens: missing and extra screens, unused approvals. */
    fun summaryEnd(run: Run): List<String> =
        run.missing.map { "FAIL $it: screen is not in the target" } +
            run.extra.map { "FAIL $it: screen is only in the target" } +
            run.stale.map { "note: approval no longer used: ${it.screen} [${it.check}] ${it.label}" }

    private fun scaled(side: Side): BufferedImage {
        val w = side.width * PANEL_SCALE
        val h = side.height * PANEL_SCALE
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.drawImage(side.rgb.toImage(), 0, 0, w, h, null)
        g.dispose()
        return out
    }

    private fun panel(side: Side, mask: ByteArray): BufferedImage {
        val image = scaled(side)
        val g = image.createGraphics()
        for (y in 0 until side.height) for (x in 0 until side.width) {
            val color = SHADE[mask[y * side.width + x].toInt()] ?: continue
            g.color = color
            g.fillRect(x * PANEL_SCALE, y * PANEL_SCALE, PANEL_SCALE, PANEL_SCALE)
        }
        g.dispose()
        return image
    }

    private fun diffPanel(result: Result): BufferedImage {
        val side = result.target
        val image = scaled(side)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val p = image.getRGB(x, y)
            val l = (((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114) / 1000).toFloat()
            val v = (l * 0.5f + 127).toInt()
            val diff = result.diff[y / PANEL_SCALE, x / PANEL_SCALE]
            image.setRGB(x, y, if (diff) Color(230, 20, 20).rgb else Color(v, v, v).rgb)
        }
        return image
    }

    fun writeImage(result: Result, file: File) {
        val panels = listOf(panel(result.base, result.mask), panel(result.target, result.mask), diffPanel(result))
        val gap = 16
        val header = 28
        val width = panels.sumOf { it.width } + gap * (panels.size - 1)
        val height = panels.maxOf { it.height } + header
        val canvas = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = canvas.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, width, height)
        val titles = listOf("base (${result.base.capture.platform})", "target (${result.target.capture.platform})", "differing pixels")
        val offsets = mutableListOf<Int>()
        var x = 0
        for ((p, title) in panels.zip(titles)) {
            g.drawImage(p, x, header, null)
            Glyphs.draw(canvas, title, x + 4, 18, Color(32, 33, 36))
            offsets.add(x)
            x += p.width + gap
        }
        // Masks cover both sides' controls on both panels; the outlines show which side has which control.
        g.stroke = BasicStroke(2f)
        for ((side, index) in listOf(result.base to 0, result.target to 1)) {
            for (element in side.elements) if (element.kind.native) {
                val x0 = (offsets[index] + element.frame.x * PANEL_SCALE).toInt()
                val y0 = (header + element.frame.y * PANEL_SCALE).toInt()
                g.color = CONTROL
                g.drawRect(x0, y0, (element.frame.w * PANEL_SCALE).toInt(), (element.frame.h * PANEL_SCALE).toInt())
                g.fillRect(x0, y0, Glyphs.width(element.kind.id) + 6, 15)
                Glyphs.draw(canvas, element.kind.id, x0 + 3, y0 + 12, Color.WHITE)
            }
        }
        g.color = Color(230, 20, 20)
        g.stroke = BasicStroke(3f)
        for (finding in result.openFindings) {
            for ((rect, index) in listOf(finding.base to 0, finding.target to 1, finding.target to 2)) {
                if (rect == null) continue
                val x0 = offsets[index] + rect.x * PANEL_SCALE
                val y0 = header + rect.y * PANEL_SCALE
                g.drawRect((x0 - 2).toInt(), (y0 - 2).toInt(), (rect.w * PANEL_SCALE + 4).toInt(), (rect.h * PANEL_SCALE + 4).toInt())
                Glyphs.draw(canvas, finding.check.id, x0.toInt(), (y0 - 4).toInt(), Color(230, 20, 20))
            }
        }
        g.dispose()
        ImageIO.write(canvas, "png", file)
    }

    /** Context (dp) shown around a finding in its image, and the smallest region shown. */
    private const val FINDING_MARGIN = 16.0
    private const val FINDING_MIN_SIZE = 80.0
    /** Width (px) a finding's panel is scaled to fit, at most [FINDING_MAX_ZOOM] px per dp. */
    private const val FINDING_PANEL_WIDTH = 400.0
    private const val FINDING_MAX_ZOOM = 3.0

    /** Findings get an image while they have a region, up to this many per screen (pull request comments list 50). */
    private const val FINDING_IMAGES_PER_SCREEN = 50

    /** The open findings that get an image, with its path relative to the report directory. */
    fun findingImages(findings: List<Finding>): Map<Finding, String> =
        findings.filter { !it.approved && (it.base != null || it.target != null) }.take(FINDING_IMAGES_PER_SCREEN)
            .associateWith { "findings/${it.id}.png" }

    /**
     * One image per open finding, for reviewing it: the region around it on the base and on the target, side
     * by side and enlarged, with the finding's rectangle in red. Without the masks of the screen image.
     */
    fun writeFindingImages(result: Result, outDir: File) {
        for ((finding, path) in findingImages(result.findings)) {
            val baseRect = finding.base ?: finding.target ?: continue
            val targetRect = finding.target ?: baseRect
            val panels = listOf(
                regionPanel(result.base, baseRect, finding.base != null),
                regionPanel(result.target, targetRect, finding.target != null),
            )
            val gap = 12
            val header = 22
            val canvas = BufferedImage(panels.sumOf { it.width } + gap, panels.maxOf { it.height } + header, BufferedImage.TYPE_INT_RGB)
            val g = canvas.createGraphics()
            g.color = Color.WHITE
            g.fillRect(0, 0, canvas.width, canvas.height)
            val titles = listOf("base (${result.base.capture.platform})", "target (${result.target.capture.platform})")
            var x = 0
            for ((panel, title) in panels.zip(titles)) {
                g.drawImage(panel, x, header, null)
                Glyphs.draw(canvas, title, x + 2, 15, Color(32, 33, 36))
                x += panel.width + gap
            }
            g.dispose()
            File(outDir, path).apply { parentFile.mkdirs() }.let { ImageIO.write(canvas, "png", it) }
        }
    }

    /** The region around [rect] (dp) on one side, enlarged; [boxed] draws the rectangle (the finding is on this side). */
    private fun regionPanel(side: Side, rect: Rect, boxed: Boolean): BufferedImage {
        val w = maxOf(rect.w + 2 * FINDING_MARGIN, FINDING_MIN_SIZE).coerceAtMost(side.width.toDouble())
        val h = maxOf(rect.h + 2 * FINDING_MARGIN, FINDING_MIN_SIZE).coerceAtMost(side.height.toDouble())
        val x0 = (rect.centerX - w / 2).coerceIn(0.0, side.width - w)
        val y0 = (rect.centerY - h / 2).coerceIn(0.0, side.height - h)
        val zoom = minOf(FINDING_MAX_ZOOM, FINDING_PANEL_WIDTH / w)
        val scale = side.scale
        val crop = side.rgb.crop((y0 * scale).toInt(), ((y0 + h) * scale).toInt(), (x0 * scale).toInt(), ((x0 + w) * scale).toInt()).toImage()
        val out = BufferedImage((w * zoom).toInt(), (h * zoom).toInt(), BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.drawImage(crop, 0, 0, out.width, out.height, null)
        g.color = Color(230, 20, 20)
        g.stroke = BasicStroke(2f)
        if (boxed) g.drawRect(((rect.x - x0) * zoom - 2).toInt(), ((rect.y - y0) * zoom - 2).toInt(), (rect.w * zoom + 4).toInt(), (rect.h * zoom + 4).toInt())
        g.color = Color(218, 220, 224)
        g.stroke = BasicStroke(1f)
        g.drawRect(0, 0, out.width - 1, out.height - 1)
        g.dispose()
        return out
    }

    private val HTML_STYLE = """
body { font: 14px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; color: #202124; margin: 24px; }
h1 { font-size: 20px; margin: 0 0 4px; }
h2 { font-size: 16px; margin: 32px 0 4px; }
.meta { color: #5f6368; margin: 0 0 8px; }
.status { display: inline-block; padding: 0 8px; border-radius: 4px; color: #fff; font-weight: 600; }
.pass { background: #188038; } .fail { background: #d93025; } .unverified { background: #b06000; }
ul { padding-left: 20px; } li { margin: 2px 0; }
.check { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; color: #d93025; }
.approved { color: #5f6368; } .approved .check { color: #5f6368; }
.note { color: #5f6368; }
.unchecked .check { color: #b06000; }
img { max-width: 100%; border: 1px solid #dadce0; margin-top: 8px; }
img.finding { border: none; margin: 4px 0 12px; }
.legend { color: #5f6368; font-size: 13px; margin: 4px 0 0; }
.swatch { display: inline-block; width: 12px; height: 12px; vertical-align: -1px; margin: 0 4px 0 12px; }
.swatch:first-child { margin-left: 0; }
.swatch.text { background: rgba(26, 115, 232, 0.43); } .swatch.control { background: rgba(242, 153, 0, 0.43); border: 2px solid #c46600; box-sizing: border-box; }
"""

    /** Python's `html.escape`. */
    fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#x27;")

    /** Python's `urllib.parse.quote` (safe "/"). */
    fun quote(s: String) = URLEncoder.encode(s, Charsets.UTF_8).replace("+", "%20").replace("%2F", "/").replace("*", "%2A").replace("%7E", "~")

    private fun htmlScreen(r: ScreenReport): String {
        val status = r.status.id.uppercase()
        val parts = mutableListOf(
            "<section id=\"${escape(r.name)}\">",
            "<h2><span class=\"status ${status.lowercase()}\">$status</span> ${escape(r.name)}</h2>",
            "<p class=\"meta\">${escape(r.base)} → ${escape(r.target)}: ${counts(r)}</p>",
        )
        val images = findingImages(r.findings)
        val items = r.findings.map {
            val image = images[it]
            "<li class=\"${if (it.approved) "approved" else ""}\"><span class=\"check\">[${escape(it.check.id)}]</span> " +
                "${escape(it.message)}${if (it.approved) " (approved)" else ""}" +
                (image?.let { path -> "<br><img class=\"finding\" src=\"${escape(path)}\" alt=\"\">" } ?: "") + "</li>"
        } + r.notes.filter { it.kind == NoteKind.UNCHECKED }.map {
            "<li class=\"unchecked${if (it.approved) " approved" else ""}\"><span class=\"check\">[${it.kind.id}]</span> " +
                "${escape(it.message)}${if (it.approved) " (approved)" else ""}</li>"
        } + r.notes.filter { it.kind == NoteKind.INFO }.map { "<li class=\"note\">note: ${escape(it.message)}</li>" }
        if (items.isNotEmpty()) parts.add("<ul>" + items.joinToString("") + "</ul>")
        parts.add(
            "<p class=\"legend\"><span class=\"swatch text\"></span>text (not pixel-compared; checked as text) " +
                "<span class=\"swatch control\"></span>platform controls (not pixel-compared; position checked), outlined on the side that has them</p>",
        )
        parts.add("<img src=\"${escape(quote(r.name))}.png\" alt=\"${escape(r.name)}: base, target and differing pixels\">")
        parts.add("</section>")
        return parts.joinToString("\n")
    }

    /** One page with every screen's findings next to its PNG (same directory). */
    fun writeHtml(run: Run, outDir: File): File {
        val status = run.status.id.uppercase()
        val failing = run.screens.count { it.status == Status.FAIL } + run.missing.size + run.extra.size
        val unverified = run.screens.count { it.status == Status.UNVERIFIED }
        val lines = mutableListOf(
            "<!doctype html>",
            "<html lang=\"en\"><head><meta charset=\"utf-8\">",
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">",
            "<title>twinshot $status</title><style>$HTML_STYLE</style></head><body>",
            "<h1><span class=\"status ${status.lowercase()}\">$status</span> twinshot report</h1>",
            "<p class=\"meta\">${run.screens.size + run.missing.size + run.extra.size} screen(s), $failing failing" +
                (if (unverified > 0) ", $unverified unverified (not fully compared)" else "") + " · twinshot $VERSION</p>",
        )
        if (run.screens.isNotEmpty()) {
            lines.add(
                "<ul>" + run.screens.joinToString("") {
                    val result = when (it.status) {
                        Status.PASS -> "PASS"
                        Status.FAIL -> "FAIL, ${it.openFindings.size} finding(s)" + (if (it.openNotes.isNotEmpty()) ", ${it.openNotes.size} not compared" else "")
                        Status.UNVERIFIED -> "UNVERIFIED, ${it.openNotes.size} not compared"
                    }
                    "<li><a href=\"#${escape(quote(it.name))}\">${escape(it.name)}</a>: $result</li>"
                } + "</ul>",
            )
        }
        val problems = run.missing.map { "${escape(it)}: screen is not in the target" } +
            run.extra.map { "${escape(it)}: screen is only in the target" } +
            run.stale.map { "approval no longer used: ${escape(it.screen)} [${escape(it.check)}] ${escape(it.label)}" }
        if (problems.isNotEmpty()) lines.add("<ul>" + problems.joinToString("") { "<li>$it</li>" } + "</ul>")
        lines += run.screens.map { htmlScreen(it) }
        lines.add("</body></html>")
        return File(outDir, "report.html").apply { writeText(lines.joinToString("\n") + "\n") }
    }

    fun writeJson(run: Run, outDir: File): File = File(outDir, "report.json").apply { writeText(json(run) + "\n") }
}
