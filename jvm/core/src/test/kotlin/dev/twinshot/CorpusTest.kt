package dev.twinshot

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Behavior corpus: synthetic screens with known differences (cards moved,
 * recolored or resized, text reworded, controls restyled, shadows, gradual
 * drift, covered text...), each with the findings it must produce. Every case
 * runs through [compare] and must give exactly the recorded result.
 */
class CorpusTest {
    private val root = File(javaClass.getResource("/corpus/cases")!!.toURI())

    @Test
    fun everyCaseGivesTheRecordedResult() {
        val failures = mutableListOf<String>()
        val cases = root.listFiles()!!.filter { it.isDirectory }.sortedBy { it.name }
        assertTrue(cases.size > 100, "corpus is missing")
        for (case in cases) {
            val expected = Json.parseToJsonElement(File(case, "expected.json").readText()).jsonObject
            val t = expected.getValue("tolerance").jsonObject
            val tol = Tolerance(
                position = t.getValue("position").jsonPrimitive.double,
                textPosition = t.getValue("text_position").jsonPrimitive.double,
                size = t.getValue("size").jsonPrimitive.double,
                colorDeltaE = t.getValue("color_delta_e").jsonPrimitive.double,
                minClusterArea = t.getValue("min_cluster_area").jsonPrimitive.double,
            )
            val base = loadScreens(File(case, "base")).values.single()
            val target = loadScreens(File(case, "target")).values.single()
            val result = compare(base, target, tol)
            val compared = listOf("passed", "status", "coverage", "findings", "notes")
            // Finding and note ids came after the recording; the rest must match it.
            val encoded = PRETTY.encodeToJsonElement(ScreenReport.serializer(), ScreenReport.of(result)).jsonObject
            fun withoutIds(key: String) = key to JsonArray(encoded.getValue(key).jsonArray.map { JsonObject(it.jsonObject.filterKeys { k -> k != "id" }) })
            val actual = JsonObject((encoded + withoutIds("findings") + withoutIds("notes")).filterKeys { it in compared })
            val wanted = JsonObject(expected.filterKeys { it in compared })
            val problems = differences(wanted, actual, "")
            if (problems.isNotEmpty()) failures += "${case.name} (${expected["test"]?.jsonPrimitive?.content}):\n  " + problems.take(6).joinToString("\n  ")
        }
        assertTrue(failures.isEmpty(), "${failures.size} case(s) differ:\n" + failures.joinToString("\n"))
    }

    private fun differences(a: JsonElement, b: JsonElement, path: String): List<String> {
        if (a is JsonPrimitive && b is JsonPrimitive) {
            if (a.isString || b.isString || a.booleanOrNull != null) return if (a == b) emptyList() else listOf("$path: $a != $b")
            return if (abs(a.double - b.double) <= 1e-9) emptyList() else listOf("$path: $a != $b")
        }
        if (a is JsonObject && b is JsonObject) {
            val out = if (a.keys.toList() == b.keys.toList()) mutableListOf() else mutableListOf("$path: keys ${a.keys} != ${b.keys}")
            for (k in a.keys) if (k in b) out += differences(a.getValue(k), b.getValue(k), "$path.$k")
            return out
        }
        if (a is JsonArray && b is JsonArray) {
            val out = if (a.size == b.size) mutableListOf() else mutableListOf("$path: ${a.size} items != ${b.size}")
            for (i in 0 until minOf(a.size, b.size)) out += differences(a[i], b[i], "$path[$i]")
            return out
        }
        return if (a == b) emptyList() else listOf("$path: $a != $b")
    }
}
