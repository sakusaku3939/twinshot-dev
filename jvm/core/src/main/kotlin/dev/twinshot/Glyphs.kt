package dev.twinshot

import java.awt.Color
import java.awt.image.BufferedImage
import java.util.Properties
import javax.imageio.ImageIO

/**
 * Text for the report images, drawn by copying pre-rendered glyphs (printable
 * ASCII, see GlyphAtlas in the tests) rather than through the platform's font
 * rendering, which needs font libraries that minimal Linux images lack.
 * Characters outside printable ASCII are drawn as `?`.
 */
object Glyphs {
    private val atlas: BufferedImage = Glyphs::class.java.getResourceAsStream("glyphs.png").use { ImageIO.read(it) }
    private val metrics = Properties().apply { Glyphs::class.java.getResourceAsStream("glyphs.properties").use { load(it) } }
    private val cellWidth = metrics.getProperty("cellWidth").toInt()
    private val cellHeight = metrics.getProperty("cellHeight").toInt()
    private val ascent = metrics.getProperty("ascent").toInt()
    private val advances = metrics.getProperty("advances").split(",").map { it.toInt() }

    /** Width (px) of [text] as [draw] draws it. */
    fun width(text: String): Int = text.sumOf { advances[(if (it.code in 32..126) it.code else '?'.code) - 32] }

    /** Draws [text] with its baseline at [baselineY], starting at [x]. */
    fun draw(image: BufferedImage, text: String, x: Int, baselineY: Int, color: Color) {
        var penX = x
        val raster = atlas.raster
        for (char in text) {
            val index = (if (char.code in 32..126) char.code else '?'.code) - 32
            val top = baselineY - ascent
            for (gy in 0 until cellHeight) for (gx in 0 until cellWidth) {
                val alpha = raster.getSample(index * cellWidth + gx, gy, 0) / 255.0
                val px = penX - 1 + gx
                val py = top + gy
                if (alpha == 0.0 || px !in 0 until image.width || py !in 0 until image.height) continue
                val under = Color(image.getRGB(px, py))
                fun mix(a: Int, b: Int) = (a + (b - a) * alpha).toInt().coerceIn(0, 255)
                image.setRGB(px, py, Color(mix(under.red, color.red), mix(under.green, color.green), mix(under.blue, color.blue)).rgb)
            }
            penX += advances[index]
        }
    }
}
