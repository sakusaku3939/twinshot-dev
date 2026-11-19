package dev.twinshot

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.net.URLEncoder
import javax.imageio.ImageIO

/** Report output: JSON for tools and agents, one annotated PNG per screen for humans, and optionally one HTML page that shows them together. */
object Report {
    const val SCHEMA = "twinshot/report@2"
    const val VERSION = "0.1.0"
    private const val PANEL_SCALE = 2
    /** Overlay colors for masked areas: text (blue), platform controls (orange). */
    private val SHADE = mapOf(MASK_TEXT to Color(26, 115, 232, 110), MASK_NATIVE to Color(242, 153, 0, 110))

    fun toJson(results: List<Result>, missing: List<String>, extra: List<String>, stale: List<Approvals.Approval>): JsonObject = JsonObject(
        linkedMapOf(
            "schema" to JsonPrimitive(SCHEMA),
            "tool" to JsonPrimitive("twinshot $VERSION"),
            "passed" to JsonPrimitive(passed(results, missing, extra)),
            "screens" to JsonArray(
                results.map { r ->
                    JsonObject(
                        linkedMapOf(
                            "name" to JsonPrimitive(r.name),
                            "passed" to JsonPrimitive(r.passed),
                            "base" to JsonPrimitive(r.base.capture.platform),
                            "target" to JsonPrimitive(r.target.capture.platform),
                            "coverage" to JsonObject(r.coverage().mapValues { JsonPrimitive(it.value) }),
                            "findings" to JsonArray(r.findings.map { it.toJson() }),
                            "notes" to JsonArray(r.notes.map { JsonPrimitive(it) }),
                        ),
                    )
                },
            ),
            "missing_screens" to JsonArray(missing.map { JsonPrimitive(it) }),
            "extra_screens" to JsonArray(extra.map { JsonPrimitive(it) }),
            "stale_approvals" to JsonArray(
                stale.map { JsonObject(linkedMapOf("screen" to JsonPrimitive(it.screen), "check" to JsonPrimitive(it.check), "label" to JsonPrimitive(it.label))) },
            ),
        ),
    )

    fun passed(results: List<Result>, missing: List<String>, extra: List<String>) = results.all { it.passed } && missing.isEmpty() && extra.isEmpty()

    private fun coverageText(r: Result): String {
        val c = r.coverage()
        return "${Py.percent(c.getValue("compared"))} pixel-compared (text ${Py.percent(c.getValue("text"))}, controls ${Py.percent(c.getValue("native"))})"
    }

    private fun counts(r: Result): String {
        val approved = r.findings.size - r.openFindings.size
        return "${r.openFindings.size} finding(s)" + (if (approved != 0) ", $approved approved" else "") + ", " + coverageText(r)
    }

    fun summary(results: List<Result>, missing: List<String>, extra: List<String>, stale: List<Approvals.Approval>): String {
        val lines = mutableListOf<String>()
        for (r in results) {
            lines.add("${if (r.passed) "PASS" else "FAIL"} ${r.name}: ${counts(r)}")
            lines += r.openFindings.map { "  [${it.check}] ${it.message}" }
            lines += r.notes.map { "  note: $it" }
        }
        lines += missing.map { "FAIL $it: screen is not in the target" }
        lines += extra.map { "FAIL $it: screen is only in the target" }
        lines += stale.map { "note: approval no longer used: ${it.screen} [${it.check}] ${it.label}" }
        return lines.joinToString("\n")
    }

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
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.WHITE
        g.fillRect(0, 0, width, height)
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 12)
        val titles = listOf("base (${result.base.capture.platform})", "target (${result.target.capture.platform})", "differing pixels")
        val offsets = mutableListOf<Int>()
        var x = 0
        for ((p, title) in panels.zip(titles)) {
            g.drawImage(p, x, header, null)
            g.color = Color(32, 33, 36)
            g.drawString(title, x + 4, 18)
            offsets.add(x)
            x += p.width + gap
        }
        g.color = Color(230, 20, 20)
        g.stroke = BasicStroke(3f)
        for (finding in result.openFindings) {
            for ((rect, index) in listOf(finding.base to 0, finding.target to 1, finding.target to 2)) {
                if (rect == null) continue
                val x0 = offsets[index] + rect.x * PANEL_SCALE
                val y0 = header + rect.y * PANEL_SCALE
                g.drawRect((x0 - 2).toInt(), (y0 - 2).toInt(), (rect.w * PANEL_SCALE + 4).toInt(), (rect.h * PANEL_SCALE + 4).toInt())
                g.drawString(finding.check, x0.toInt(), (y0 - 4).toInt())
            }
        }
        g.dispose()
        ImageIO.write(canvas, "png", file)
    }

    private val HTML_STYLE = """
body { font: 14px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; color: #202124; margin: 24px; }
h1 { font-size: 20px; margin: 0 0 4px; }
h2 { font-size: 16px; margin: 32px 0 4px; }
.meta { color: #5f6368; margin: 0 0 8px; }
.status { display: inline-block; padding: 0 8px; border-radius: 4px; color: #fff; font-weight: 600; }
.pass { background: #188038; } .fail { background: #d93025; }
ul { padding-left: 20px; } li { margin: 2px 0; }
.check { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; color: #d93025; }
.approved { color: #5f6368; } .approved .check { color: #5f6368; }
.note { color: #5f6368; }
img { max-width: 100%; border: 1px solid #dadce0; margin-top: 8px; }
"""

    /** Python's `html.escape`. */
    fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#x27;")

    /** Python's `urllib.parse.quote` (safe "/"). */
    fun quote(s: String) = URLEncoder.encode(s, Charsets.UTF_8).replace("+", "%20").replace("%2F", "/").replace("*", "%2A").replace("%7E", "~")

    private fun htmlScreen(r: Result): String {
        val status = if (r.passed) "PASS" else "FAIL"
        val parts = mutableListOf(
            "<section id=\"${escape(r.name)}\">",
            "<h2><span class=\"status ${status.lowercase()}\">$status</span> ${escape(r.name)}</h2>",
            "<p class=\"meta\">${escape(r.base.capture.platform)} → ${escape(r.target.capture.platform)}: ${counts(r)}</p>",
        )
        val items = r.findings.map {
            "<li class=\"${if (it.approved) "approved" else ""}\"><span class=\"check\">[${escape(it.check)}]</span> " +
                "${escape(it.message)}${if (it.approved) " (approved)" else ""}</li>"
        } + r.notes.map { "<li class=\"note\">note: ${escape(it)}</li>" }
        if (items.isNotEmpty()) parts.add("<ul>" + items.joinToString("") + "</ul>")
        parts.add("<img src=\"${escape(quote(r.name))}.png\" alt=\"${escape(r.name)}: base, target and differing pixels\">")
        parts.add("</section>")
        return parts.joinToString("\n")
    }

    /** One page with every screen's findings next to its PNG (same directory). */
    fun writeHtml(results: List<Result>, missing: List<String>, extra: List<String>, stale: List<Approvals.Approval>, outDir: File): File {
        val status = if (passed(results, missing, extra)) "PASS" else "FAIL"
        val failing = results.count { !it.passed } + missing.size + extra.size
        val lines = mutableListOf(
            "<!doctype html>",
            "<html lang=\"en\"><head><meta charset=\"utf-8\">",
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">",
            "<title>twinshot $status</title><style>$HTML_STYLE</style></head><body>",
            "<h1><span class=\"status ${status.lowercase()}\">$status</span> twinshot report</h1>",
            "<p class=\"meta\">${results.size + missing.size + extra.size} screen(s), $failing failing · twinshot $VERSION</p>",
        )
        if (results.isNotEmpty()) {
            lines.add(
                "<ul>" + results.joinToString("") {
                    "<li><a href=\"#${escape(quote(it.name))}\">${escape(it.name)}</a>: ${if (it.passed) "PASS" else "FAIL, ${it.openFindings.size} finding(s)"}</li>"
                } + "</ul>",
            )
        }
        val problems = missing.map { "${escape(it)}: screen is not in the target" } +
            extra.map { "${escape(it)}: screen is only in the target" } +
            stale.map { "approval no longer used: ${escape(it.screen)} [${escape(it.check)}] ${escape(it.label)}" }
        if (problems.isNotEmpty()) lines.add("<ul>" + problems.joinToString("") { "<li>$it</li>" } + "</ul>")
        lines += results.map { htmlScreen(it) }
        lines.add("</body></html>")
        val path = File(outDir, "report.html")
        path.writeText(lines.joinToString("\n") + "\n")
        return path
    }

    fun write(results: List<Result>, missing: List<String>, extra: List<String>, stale: List<Approvals.Approval>, outDir: File): File {
        outDir.mkdirs()
        val json = File(outDir, "report.json")
        json.writeText(PRETTY.encodeToString(JsonElement.serializer(), toJson(results, missing, extra, stale)) + "\n")
        for (r in results) writeImage(r, File(outDir, "${r.name}.png"))
        return json
    }
}
