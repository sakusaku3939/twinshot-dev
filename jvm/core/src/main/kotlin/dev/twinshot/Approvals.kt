package dev.twinshot

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Approved differences, kept in the repository and reviewed in pull requests.
 *
 * An approval records a finding (screen, check, label, regions), the reason,
 * and crops of both renderings at the time of approval. It applies only while
 * both crops still render the same, so an approval never hides a later change
 * in the same area: when either side changes, the finding is reported again.
 */
object Approvals {
    const val FILE = "approvals.json"
    /** Logical pixels of context around a finding's region in the crops. */
    const val MARGIN = 2

    data class Approval(
        val screen: String,
        val check: String,
        val label: String,
        val base: List<Double>?,
        val target: List<Double>?,
        val reason: String,
        val baseCrop: String?,
        val targetCrop: String?,
    ) {
        fun toJson() = JsonObject(
            linkedMapOf(
                "screen" to JsonPrimitive(screen), "check" to JsonPrimitive(check), "label" to JsonPrimitive(label),
                "base" to (base?.let { jsonList(it) } ?: JsonNull), "target" to (target?.let { jsonList(it) } ?: JsonNull),
                "reason" to JsonPrimitive(reason),
                "base_crop" to (baseCrop?.let { JsonPrimitive(it) } ?: JsonNull), "target_crop" to (targetCrop?.let { JsonPrimitive(it) } ?: JsonNull),
            ),
        )

        companion object {
            fun fromJson(o: JsonObject): Approval {
                fun str(k: String) = o[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                fun list(k: String) = o[k]?.takeIf { it !is JsonNull }?.jsonArray?.map { it.jsonPrimitive.double }
                return Approval(str("screen")!!, str("check")!!, str("label")!!, list("base"), list("target"), str("reason")!!, str("base_crop"), str("target_crop"))
            }
        }
    }

    fun load(directory: File): List<Approval> {
        val path = File(directory, FILE)
        if (!path.exists()) return emptyList()
        return Json.parseToJsonElement(path.readText()).jsonArray.map { Approval.fromJson(it.jsonObject) }
    }

    fun save(directory: File, approvals: List<Approval>) {
        directory.mkdirs()
        File(directory, FILE).writeText(PRETTY.encodeToString(JsonElement.serializer(), JsonArray(approvals.map { it.toJson() })) + "\n")
    }

    private fun crop(rgb: Rgb, rect: Rect?): Rgb? {
        if (rect == null) return null
        val x0 = max(floor(rect.x).toInt() - MARGIN, 0)
        val y0 = max(floor(rect.y).toInt() - MARGIN, 0)
        val x1 = min(ceil(rect.x + rect.w).toInt() + MARGIN, rgb.width)
        val y1 = min(ceil(rect.y + rect.h).toInt() + MARGIN, rgb.height)
        return rgb.crop(y0, max(y1, y0), x0, max(x1, x0))
    }

    private fun logicalRgb(side: Side) = boxResize(side.rgb, side.width, side.height)

    private fun same(a: Rgb?, b: Rgb?, tol: Tolerance): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a.height != b.height || a.width != b.width) return false
        val labA = rgbToLab(a)
        val labB = rgbToLab(b)
        val ab = outsideRange(labA, labB, 1)
        val ba = outsideRange(labB, labA, 1)
        val outside = Mask(a.height, a.width, BooleanArray(ab.size) { max(ab[it], ba[it]) > tol.colorDeltaE })
        return clusters(outside).none { it.first >= tol.minClusterArea }
    }

    private fun near(a: List<Double>?, b: Rect?, tol: Tolerance): Boolean {
        if (a == null || b == null) return a == null && b == null
        return a.zip(b.toList()).all { (x, y) -> abs(x - y) <= tol.size }
    }

    private fun read(directory: File, name: String?): Rgb? = name?.let { Rgb.read(File(directory, it)) }

    /** Mark findings covered by a still-valid approval; return unused approvals. */
    fun apply(directory: File, results: List<Result>, tol: Tolerance): List<Approval> {
        val approvals = load(directory)
        val used = HashSet<Int>()
        for (result in results) {
            val base = logicalRgb(result.base)
            val target = logicalRgb(result.target)
            for (finding in result.findings) {
                for ((index, approval) in approvals.withIndex()) {
                    if (approval.screen != result.name || approval.check != finding.check || approval.label != finding.label) continue
                    if (!(near(approval.base, finding.base, tol) && near(approval.target, finding.target, tol))) continue
                    if (!same(read(directory, approval.baseCrop), crop(base, finding.base), tol)) continue
                    if (!same(read(directory, approval.targetCrop), crop(target, finding.target), tol)) continue
                    finding.approved = true
                    used.add(index)
                    break
                }
            }
        }
        return approvals.filterIndexed { i, _ -> i !in used }
    }

    /** Record every open finding accepted by [select]. */
    fun approve(directory: File, results: List<Result>, reason: String, select: (String, Finding) -> Boolean): List<Pair<String, Finding>> {
        File(directory, "crops").mkdirs()
        val approvals = load(directory).toMutableList()
        val added = mutableListOf<Pair<String, Finding>>()
        for (result in results) {
            val crops = mapOf("base" to logicalRgb(result.base), "target" to logicalRgb(result.target))
            for (finding in result.openFindings) {
                if (!select(result.name, finding)) continue
                val names = HashMap<String, String?>()
                for ((side, rect) in listOf("base" to finding.base, "target" to finding.target)) {
                    val c = crop(crops.getValue(side), rect)
                    if (c == null) {
                        names[side] = null
                        continue
                    }
                    // Same name as the reference implementation: sha256 of the pixels and the array shape.
                    val digest = MessageDigest.getInstance("SHA-256")
                    digest.update(c.data)
                    digest.update("(${c.height}, ${c.width}, 3)".toByteArray())
                    val name = "crops/" + digest.digest().joinToString("") { "%02x".format(it) }.take(16) + ".png"
                    names[side] = name
                    ImageIO.write(c.toImage(), "png", File(directory, name))
                }
                approvals.add(
                    Approval(
                        result.name, finding.check, finding.label, finding.base?.toList(), finding.target?.toList(), reason,
                        names["base"], names["target"],
                    ),
                )
                added.add(result.name to finding)
            }
        }
        save(directory, approvals)
        return added
    }
}
