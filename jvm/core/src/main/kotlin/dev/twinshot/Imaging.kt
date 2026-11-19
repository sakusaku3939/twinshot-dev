package dev.twinshot

import java.io.File
import javax.imageio.ImageIO
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** 8-bit sRGB pixels, row-major, 3 bytes per pixel. */
class Rgb(val height: Int, val width: Int, val data: ByteArray) {
    fun r(y: Int, x: Int) = data[(y * width + x) * 3].toInt() and 255
    fun g(y: Int, x: Int) = data[(y * width + x) * 3 + 1].toInt() and 255
    fun b(y: Int, x: Int) = data[(y * width + x) * 3 + 2].toInt() and 255

    /** Rows rearranged: `rows[i]` becomes row `i`. */
    fun rows(rows: IntArray): Rgb {
        val out = ByteArray(rows.size * width * 3)
        for (i in rows.indices) System.arraycopy(data, rows[i] * width * 3, out, i * width * 3, width * 3)
        return Rgb(rows.size, width, out)
    }

    fun crop(y0: Int, y1: Int, x0: Int, x1: Int): Rgb {
        val w = x1 - x0
        val out = ByteArray((y1 - y0) * w * 3)
        for (y in y0 until y1) System.arraycopy(data, (y * width + x0) * 3, out, (y - y0) * w * 3, w * 3)
        return Rgb(y1 - y0, w, out)
    }

    fun toImage(): java.awt.image.BufferedImage {
        val image = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val pixels = IntArray(width * height) { i ->
            ((data[i * 3].toInt() and 255) shl 16) or ((data[i * 3 + 1].toInt() and 255) shl 8) or (data[i * 3 + 2].toInt() and 255)
        }
        image.setRGB(0, 0, width, height, pixels, 0, width)
        return image
    }

    companion object {
        /** Reads a PNG as RGB (alpha dropped, as Pillow's `convert("RGB")` does). */
        fun read(file: File): Rgb {
            val image = ImageIO.read(file) ?: throw java.io.IOException("$file: cannot read image")
            val w = image.width
            val h = image.height
            val argb = image.getRGB(0, 0, w, h, null, 0, w)
            val out = ByteArray(w * h * 3)
            for (i in argb.indices) {
                val p = argb[i]
                out[i * 3] = (p shr 16 and 255).toByte()
                out[i * 3 + 1] = (p shr 8 and 255).toByte()
                out[i * 3 + 2] = (p and 255).toByte()
            }
            return Rgb(h, w, out)
        }
    }
}

/** CIELAB values, row-major, 3 doubles per pixel. */
class Lab(val height: Int, val width: Int, val data: DoubleArray) {
    val size get() = height * width
    fun rows(rows: IntArray): Lab {
        val out = DoubleArray(rows.size * width * 3)
        for (i in rows.indices) System.arraycopy(data, rows[i] * width * 3, out, i * width * 3, width * 3)
        return Lab(rows.size, width, out)
    }

    /** The color at a flat pixel index. */
    fun color(i: Int) = doubleArrayOf(data[i * 3], data[i * 3 + 1], data[i * 3 + 2])
}

/**
 * Pillow's BOX resample for 8-bit RGB (`Image.resize(size, BOX)`, Pillow 13):
 * fixed-point coefficients and rounding to 8 bits between the two passes. The
 * vertical pass runs first when the height shrinks by more than twice as many
 * pixels as the width, as Pillow decides; the order changes the rounding.
 */
fun boxResize(src: Rgb, outWidth: Int, outHeight: Int): Rgb {
    val verticalFirst = src.height - outHeight > 0 && src.height - outHeight > (src.width - outWidth) * 2
    return if (verticalFirst) horizontalPass(verticalPass(src, outHeight), outWidth) else verticalPass(horizontalPass(src, outWidth), outHeight)
}

private fun verticalPass(src: Rgb, outHeight: Int): Rgb {
    if (outHeight == src.height) return src
    val (starts, ks) = boxCoefficients(src.height, outHeight)
    val out = ByteArray(src.width * outHeight * 3)
    for (yy in 0 until outHeight) {
        val ymin = starts[yy]
        val k = ks[yy]
        for (x in 0 until src.width) for (c in 0 until 3) {
            var ss = 1L shl (PRECISION_BITS - 1)
            for (y in k.indices) ss += (src.data[((y + ymin) * src.width + x) * 3 + c].toInt() and 255).toLong() * k[y]
            out[(yy * src.width + x) * 3 + c] = clip8(ss).toByte()
        }
    }
    return Rgb(outHeight, src.width, out)
}

private fun horizontalPass(src: Rgb, outWidth: Int): Rgb {
    if (outWidth == src.width) return src
    val (starts, ks) = boxCoefficients(src.width, outWidth)
    val out = ByteArray(outWidth * src.height * 3)
    for (y in 0 until src.height) for (xx in 0 until outWidth) {
        val xmin = starts[xx]
        val k = ks[xx]
        for (c in 0 until 3) {
            var ss = 1L shl (PRECISION_BITS - 1)
            for (x in k.indices) ss += (src.data[(y * src.width + x + xmin) * 3 + c].toInt() and 255).toLong() * k[x]
            out[(y * outWidth + xx) * 3 + c] = clip8(ss).toByte()
        }
    }
    return Rgb(src.height, outWidth, out)
}

private const val PRECISION_BITS = 32 - 8 - 2

private fun clip8(v: Long): Int {
    val s = (v shr PRECISION_BITS).toInt()
    return if (s < 0) 0 else if (s > 255) 255 else s
}

/** Where each output pixel starts in the input, and its fixed-point weights. */
private class Coefficients(val starts: IntArray, val weights: Array<IntArray>) {
    operator fun component1() = starts
    operator fun component2() = weights
}

private fun boxCoefficients(inSize: Int, outSize: Int): Coefficients {
    val scale = inSize.toDouble() / outSize
    val filterScale = max(scale, 1.0)
    val support = 0.5 * filterScale
    val starts = IntArray(outSize)
    val ks = Array(outSize) { IntArray(0) }
    for (xx in 0 until outSize) {
        val center = (xx + 0.5) * scale
        val ss = 1.0 / filterScale
        var xmin = (center - support + 0.5).toInt()
        if (xmin < 0) xmin = 0
        var xmax = (center + support + 0.5).toInt()
        if (xmax > inSize) xmax = inSize
        xmax -= xmin
        val k = DoubleArray(xmax)
        var ww = 0.0
        for (x in 0 until xmax) {
            val t = (x + xmin - center + 0.5) * ss
            val w = if (t > -0.5 && t <= 0.5) 1.0 else 0.0
            k[x] = w
            ww += w
        }
        ks[xx] = IntArray(xmax) { x ->
            val v = if (ww == 0.0) 0.0 else k[x] / ww
            if (v < 0) (-0.5 + v * (1 shl PRECISION_BITS)).toInt() else (0.5 + v * (1 shl PRECISION_BITS)).toInt()
        }
        starts[xx] = xmin
    }
    return Coefficients(starts, ks)
}

/**
 * Loads a screenshot in sRGB at full and at logical resolution.
 *
 * Comparing at logical resolution (1px per dp/pt) averages out sub-pixel
 * anti-aliasing differences between Skia and Core Graphics, and makes every
 * tolerance a dp/pt value. Text colors are measured on the full-resolution
 * image, where glyph strokes still contain solid pixels.
 */
/** A screenshot at full resolution and at 1px per dp/pt. */
data class Screenshot(val rgb: Rgb, val logical: Lab)

fun loadScreenshot(file: File, size: Size): Screenshot {
    val rgb = Rgb.read(file)
    val logical = boxResize(rgb, Py.roundInt(size.width).toInt(), Py.roundInt(size.height).toInt())
    return Screenshot(rgb, rgbToLab(logical))
}

/** CIELAB of 8-bit sRGB; each distinct color is converted once. */
fun rgbToLab(rgb: Rgb): Lab {
    val cache = HashMap<Int, DoubleArray>()
    val n = rgb.height * rgb.width
    val out = DoubleArray(n * 3)
    for (i in 0 until n) {
        val r = rgb.data[i * 3].toInt() and 255
        val g = rgb.data[i * 3 + 1].toInt() and 255
        val b = rgb.data[i * 3 + 2].toInt() and 255
        val lab = cache.getOrPut((r shl 16) or (g shl 8) or b) { srgbToLab(r / 255.0, g / 255.0, b / 255.0) }
        out[i * 3] = lab[0]
        out[i * 3 + 1] = lab[1]
        out[i * 3 + 2] = lab[2]
    }
    return Lab(rgb.height, rgb.width, out)
}

fun srgbToLab(r0: Double, g0: Double, b0: Double): DoubleArray {
    fun linear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    val r = linear(r0)
    val g = linear(g0)
    val b = linear(b0)
    val x = (r * 0.4124564 + g * 0.3575761 + b * 0.1804375) / 0.95047
    val y = (r * 0.2126729 + g * 0.7151522 + b * 0.0721750) / 1.0
    val z = (r * 0.0193339 + g * 0.1191920 + b * 0.9503041) / 1.08883
    val e = (6.0 / 29).pow(3)
    fun f(t: Double) = if (t > e) cbrt(t) else t / (3 * (6.0 / 29).pow(2)) + 4.0 / 29
    val fx = f(x)
    val fy = f(y)
    val fz = f(z)
    return doubleArrayOf(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
}

/** One CIELAB color as an sRGB hex string, for reports. */
fun labToHex(lab: DoubleArray): String {
    val fy = (lab[0] + 16) / 116
    val fx = fy + lab[1] / 500
    val fz = fy - lab[2] / 200
    fun finv(t: Double) = if (t > 6.0 / 29) t.pow(3) else 3 * (6.0 / 29).pow(2) * (t - 4.0 / 29)
    val x = finv(fx) * 0.95047
    val y = finv(fy)
    val z = finv(fz) * 1.08883
    val linear = doubleArrayOf(
        3.2404542 * x + -1.5371385 * y + -0.4985314 * z,
        -0.9692660 * x + 1.8760108 * y + 0.0415560 * z,
        0.0556434 * x + -0.2040259 * y + 1.0572252 * z,
    ).map { it.coerceIn(0.0, 1.0) }
    val rgb = linear.map { if (it <= 0.0031308) it * 12.92 else 1.055 * it.pow(1 / 2.4) - 0.055 }
    return "#" + rgb.joinToString("") { "%02X".format(Py.roundInt(it * 255)) }
}

/** CIE76 color difference. */
fun deltaE(a: DoubleArray, ai: Int, b: DoubleArray, bi: Int): Double {
    val d0 = a[ai] - b[bi]
    val d1 = a[ai + 1] - b[bi + 1]
    val d2 = a[ai + 2] - b[bi + 2]
    return sqrt(d0 * d0 + d1 * d1 + d2 * d2)
}

fun deltaE(a: DoubleArray, b: DoubleArray) = deltaE(a, 0, b, 0)
