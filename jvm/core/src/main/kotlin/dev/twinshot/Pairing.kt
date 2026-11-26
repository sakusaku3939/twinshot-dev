package dev.twinshot

import kotlin.math.abs

/*
 * Suggestions for which screens to pair, for adopting twinshot in an app
 * whose previews are not marked yet (`@Twinshot("<screen>")` on Android,
 * `.twinshot("<screen>")` on iOS).
 *
 * Only screens that are on one side are considered. Each pair of them is
 * scored by the strings they show and by how alike their screenshots look;
 * the best scoring pairs are suggested one to one. Nothing is recorded: the
 * pairing is made by marking both previews.
 */
object Pairing {
    /** A suggested pair; [text] is null when neither screen shows text. */
    data class Candidate(val base: String, val target: String, val text: Double?, val image: Double) {
        val score: Double get() = text?.let { (it + image) / 2 } ?: image
    }

    /** One to one suggestions among the unpaired screens, best first, and the screens left over. */
    data class Suggestions(val pairs: List<Candidate>, val base: List<String>, val target: List<String>)

    fun suggest(base: Map<String, Capture>, target: Map<String, Capture>): Suggestions {
        val bases = base.filterKeys { it !in target }
        val targets = target.filterKeys { it !in base }
        val thumbs = (bases.values + targets.values).associate { it.name to thumbnail(it) }
        val candidates = bases.values.flatMap { b ->
            targets.values.map { t -> Candidate(b.name, t.name, textSimilarity(b, t), imageSimilarity(thumbs.getValue(b.name), thumbs.getValue(t.name))) }
        }.sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.base }.thenBy { it.target })
        val pairs = mutableListOf<Candidate>()
        val usedBase = HashSet<String>()
        val usedTarget = HashSet<String>()
        for (c in candidates) {
            if (c.base in usedBase || c.target in usedTarget) continue
            pairs.add(c)
            usedBase.add(c.base)
            usedTarget.add(c.target)
        }
        return Suggestions(pairs, bases.keys.filter { it !in usedBase }, targets.keys.filter { it !in usedTarget })
    }

    /** The screen name to mark both previews with, from the base side's preview function or file. */
    fun suggestName(screen: String): String {
        val location = screen.substringBefore('[')
        val core = when {
            ".swift:" in location -> location.substringBefore(".swift:")
            '.' in location -> location.substringAfterLast('.')
            else -> location
        }.removeSuffix("Preview")
        return core.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), "-").lowercase()
    }

    /** Shared strings over all strings, counting repeats (multiset Jaccard). */
    private fun textSimilarity(a: Capture, b: Capture): Double? {
        val ca = a.elements.mapNotNull { it.text?.trim() }.groupingBy { it }.eachCount()
        val cb = b.elements.mapNotNull { it.text?.trim() }.groupingBy { it }.eachCount()
        if (ca.isEmpty() && cb.isEmpty()) return null
        val keys = ca.keys + cb.keys
        val shared = keys.sumOf { minOf(ca[it] ?: 0, cb[it] ?: 0) }
        val total = keys.sumOf { maxOf(ca[it] ?: 0, cb[it] ?: 0) }
        return shared.toDouble() / total
    }

    private const val THUMB_W = 24
    private const val THUMB_H = 48

    /** The screenshot shrunk to a small grayscale image, ignoring its aspect ratio. */
    private fun thumbnail(capture: Capture): IntArray {
        val small = boxResize(Rgb.read(capture.screenshot), THUMB_W, THUMB_H)
        return IntArray(THUMB_W * THUMB_H) { i ->
            val y = i / THUMB_W
            val x = i % THUMB_W
            (small.r(y, x) * 299 + small.g(y, x) * 587 + small.b(y, x) * 114) / 1000
        }
    }

    private fun imageSimilarity(a: IntArray, b: IntArray): Double =
        1 - a.indices.sumOf { abs(a[it] - b[it]) }.toDouble() / (a.size * 255)
}
