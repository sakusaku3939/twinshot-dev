package dev.twinshot

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A recorded, intended difference (one entry of `approvals.json`). */
@Serializable
data class Approval(
    val screen: String,
    val check: String,
    val label: String,
    val base: List<Double>?,
    val target: List<Double>?,
    val reason: String,
    @SerialName("base_crop") val baseCrop: String?,
    @SerialName("target_crop") val targetCrop: String?,
)

/**
 * Approved differences, kept in the repository and reviewed in pull requests.
 *
 * An approval records a finding (screen, check, label, regions), the reason,
 * and crops of both renderings at the time of approval. It applies only while
 * both crops still render the same, so an approval never hides a later change
 * in the same area: when either side changes, the finding is reported again.
 *
 * An unchecked note (a part of the screen that was not compared) is approved
 * the same way, under the check `unchecked` with its message as the label and
 * no regions or crops: it applies while the note says the same.
 *
 * Screens are handled one at a time ([apply], [approve]); [stale] and [save]
 * conclude the run.
 */
class Approvals(private val directory: File, private val tol: Tolerance) {
    private val approvals: MutableList<Approval> = load(directory).toMutableList()
    private val used = HashSet<Int>()
    private val crops = HashMap<String, Rgb>()

    /** Marks the findings and unchecked notes of [result] that a still-valid approval covers. */
    fun apply(result: Result) {
        val base = logicalRgb(result.base)
        val target = logicalRgb(result.target)
        for (finding in result.findings) {
            val index = approvals.indices.firstOrNull { i ->
                val a = approvals[i]
                a.screen == result.name && a.check == finding.check.id && a.label == finding.label &&
                    near(a.base, finding.base) && near(a.target, finding.target) &&
                    same(read(a.baseCrop), crop(base, finding.base)) && same(read(a.targetCrop), crop(target, finding.target))
            } ?: continue
            finding.approved = true
            used.add(index)
        }
        for (note in result.notes) {
            if (note.kind != NoteKind.UNCHECKED) continue
            val index = approvals.indices.firstOrNull { i ->
                val a = approvals[i]
                i !in used && a.screen == result.name && a.check == note.kind.id && a.label == note.message
            } ?: continue
            note.approved = true
            used.add(index)
        }
    }

    /** Records every open finding of [result] accepted by [select]; returns them. */
    fun approve(result: Result, reason: String, select: (Finding) -> Boolean): List<Finding> {
        File(directory, "crops").mkdirs()
        val base = logicalRgb(result.base)
        val target = logicalRgb(result.target)
        val added = result.openFindings.filter(select)
        for (finding in added) {
            approvals.add(
                Approval(
                    result.name, finding.check.id, finding.label, finding.base?.rounded(), finding.target?.rounded(), reason,
                    saveCrop(crop(base, finding.base)), saveCrop(crop(target, finding.target)),
                ),
            )
        }
        return added
    }

    /** Records every open unchecked note of [result] accepted by [select]; returns them. */
    fun approveNotes(result: Result, reason: String, select: (Note) -> Boolean): List<Note> {
        val added = result.openNotes.filter(select)
        for (note in added) approvals.add(Approval(result.name, note.kind.id, note.message, null, null, reason, null, null))
        return added
    }

    /** Approvals that no finding used in this run. */
    fun stale(): List<Approval> = approvals.filterIndexed { i, _ -> i !in used }

    fun save() {
        directory.mkdirs()
        File(directory, FILE).writeText(FILE_JSON.encodeToString(ListSerializer(Approval.serializer()), approvals) + "\n")
    }

    private fun saveCrop(crop: Rgb?): String? {
        if (crop == null) return null
        // Same name as the reference implementation: sha256 of the pixels and the array shape.
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(crop.data)
        digest.update("(${crop.height}, ${crop.width}, 3)".toByteArray())
        val name = "crops/" + digest.digest().joinToString("") { "%02x".format(it) }.take(16) + ".png"
        ImageIO.write(crop.toImage(), "png", File(directory, name))
        return name
    }

    private fun read(name: String?): Rgb? = name?.let { crops.getOrPut(it) { Rgb.read(File(directory, it)) } }

    private fun same(a: Rgb?, b: Rgb?): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a.height != b.height || a.width != b.width) return false
        val labA = rgbToLab(a)
        val labB = rgbToLab(b)
        val ab = outsideRange(labA, labB, 1)
        val ba = outsideRange(labB, labA, 1)
        val outside = Mask(a.height, a.width, BooleanArray(ab.size) { max(ab[it], ba[it]) > tol.colorDeltaE })
        return clusters(outside).none { it.area >= tol.minClusterArea }
    }

    private fun near(a: List<Double>?, b: Rect?): Boolean {
        if (a == null || b == null) return a == null && b == null
        return a.zip(b.rounded()).all { (x, y) -> abs(x - y) <= tol.size }
    }

    companion object {
        const val FILE = "approvals.json"
        /** Logical pixels of context around a finding's region in the crops. */
        const val MARGIN = 2

        /** `approvals.json` keeps absent crops and regions as explicit nulls. */
        private val FILE_JSON = Json(PRETTY) { explicitNulls = true }

        fun load(directory: File): List<Approval> {
            val path = File(directory, FILE)
            if (!path.exists()) return emptyList()
            return try {
                FILE_JSON.decodeFromString(ListSerializer(Approval.serializer()), path.readText())
            } catch (e: SerializationException) {
                throw IllegalArgumentException("$path: ${e.message?.lineSequence()?.first()}")
            }
        }

        private fun logicalRgb(side: Side) = boxResize(side.rgb, side.width, side.height)

        private fun crop(rgb: Rgb, rect: Rect?): Rgb? {
            if (rect == null) return null
            val x0 = max(floor(rect.x).toInt() - MARGIN, 0)
            val y0 = max(floor(rect.y).toInt() - MARGIN, 0)
            val x1 = min(ceil(rect.x + rect.w).toInt() + MARGIN, rgb.width)
            val y1 = min(ceil(rect.y + rect.h).toInt() + MARGIN, rgb.height)
            return rgb.crop(y0, max(y1, y0), x0, max(x1, x0))
        }
    }
}
