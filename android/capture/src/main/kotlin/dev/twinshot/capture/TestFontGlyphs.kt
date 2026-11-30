package dev.twinshot.capture

import java.io.File
import java.nio.ByteBuffer
import java.util.BitSet
import java.util.Locale

/**
 * The characters the test font in [directory] has glyphs for, read from the
 * cmap table of its regular face (the faces share their characters).
 *
 * Text with other characters would be drawn with each platform's own system
 * font, and differ for that reason only; [check] refuses it.
 */
internal class TestFontGlyphs(private val directory: File) {
    private val characters: BitSet = readCmap(File(directory, "NotoSansTwinshot-Regular.ttf").readBytes())

    fun has(codePoint: Int) = characters[codePoint]

    /**
     * Fails when [texts] (each drawn text with its frame in dp) contain
     * characters other than controls that the test font lacks.
     */
    fun check(texts: List<Pair<String, FloatArray>>) {
        val problems = texts.mapNotNull { (text, frame) ->
            val missing = text.codePoints().toArray().distinct().filter { Character.getType(it) != Character.CONTROL.toInt() && !has(it) }
            if (missing.isEmpty()) return@mapNotNull null
            missing to "${missing.joinToString(", ", transform = ::describe)} in text \"$text\" at (${frame[0].round()}, ${frame[1].round()})"
        }
        if (problems.isEmpty()) return
        val japanese = !has('あ'.code) && problems.any { (missing, _) -> missing.any(::isJapanese) }
        val hint = if (japanese) {
            "for Japanese text, make the test fonts with Japanese glyphs " +
                "(uv run --with fonttools python fonts/make_test_fonts.py --japanese) and set twinshot.fonts to ${File(directory, "japanese")}"
        } else {
            "no test font has these characters; both platforms would draw them with their own system fonts"
        }
        throw IllegalStateException(
            "the test font in $directory has no glyph for:\n" + problems.joinToString("\n") { "  ${it.second}" } + "\n$hint",
        )
    }

    private fun Float.round() = String.format(Locale.ROOT, "%.1f", this)

    companion object {
        fun describe(codePoint: Int) = "\"${String(Character.toChars(codePoint))}\" (U+${"%04X".format(codePoint)})"

        /** CJK symbols, kana, kanji and full-width forms. */
        fun isJapanese(codePoint: Int) = codePoint in 0x3000..0x30FF || codePoint in 0x3400..0x4DBF ||
            codePoint in 0x4E00..0x9FFF || codePoint in 0xF900..0xFAFF || codePoint in 0xFF00..0xFFEF || codePoint in 0x20000..0x3FFFF

        /** The characters a TrueType font maps to a glyph, from its format 12 Unicode cmap subtable. */
        fun readCmap(font: ByteArray): BitSet {
            val data = ByteBuffer.wrap(font)
            val tables = data.getShort(4).toInt() and 0xFFFF
            val cmap = (0 until tables).map { 12 + it * 16 }.firstOrNull { data.getInt(it) == 0x636D6170 }
                ?.let { data.getInt(it + 8) } ?: error("the font has no cmap table")
            val offset = (0 until (data.getShort(cmap + 2).toInt() and 0xFFFF)).map { cmap + 4 + it * 8 }
                .filter { data.getShort(it).toInt() == 0 || data.getShort(it).toInt() == 3 }
                .map { cmap + data.getInt(it + 4) }
                .firstOrNull { data.getShort(it).toInt() == 12 } ?: error("the font has no format 12 Unicode cmap")
            val characters = BitSet()
            for (i in 0 until data.getInt(offset + 12)) {
                val group = offset + 16 + i * 12
                val start = data.getInt(group)
                // A group starting at glyph 0 maps its first character to the missing glyph.
                characters.set(if (data.getInt(group + 8) == 0) start + 1 else start, data.getInt(group + 4) + 1)
            }
            return characters
        }
    }
}
