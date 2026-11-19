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

/**
 * Platform-neutral capture format.
 *
 * A capture is a directory holding `capture.json` and the screenshot it
 * references. It records one rendered screen and where text and platform
 * controls are, as far as the UI toolkit tells without app changes: text as
 * element frames with their visible strings. All geometry is in logical units
 * (dp on Android, pt on iOS); `scale` converts logical units to screenshot pixels.
 */
const val SCHEMA = "twinshot/capture@4"

/** Controls whose look belongs to the platform. Only their position is compared. */
val NATIVE_KINDS = listOf("switch", "checkbox", "radio", "slider", "progress", "picker", "textfield")
val KINDS = listOf("text") + NATIVE_KINDS

data class Rect(val x: Double, val y: Double, val w: Double, val h: Double) {
    fun toList(): List<Double> = listOf(Py.round(x, 2), Py.round(y, 2), Py.round(w, 2), Py.round(h, 2))
    val center: Pair<Double, Double> get() = Pair(x + w / 2, y + h / 2)

    companion object {
        fun fromJson(values: JsonElement): Rect {
            val v = values.jsonArray.map { it.jsonPrimitive.double }
            require(v.size == 4) { "a frame needs 4 numbers" }
            return Rect(v[0], v[1], v[2], v[3])
        }
    }
}

class Element(val kind: String, val frame: Rect, val text: String? = null) {
    fun toJson(): JsonObject = JsonObject(
        buildMap {
            put("kind", JsonPrimitive(kind))
            put("frame", jsonList(frame.toList()))
            if (text != null) put("text", JsonPrimitive(text))
        },
    )

    companion object {
        fun fromJson(data: JsonObject): Element {
            val kind = data.getValue("kind").jsonPrimitive.content
            if (kind !in KINDS) throw IllegalArgumentException("unknown element kind ${Py.repr(kind)}, expected one of ${Py.reprTuple(KINDS)}")
            val textValue = data["text"]
            val text = if (textValue is JsonPrimitive && textValue.isString) textValue.content else null
            if (kind == "text" && text == null) throw IllegalArgumentException("text elements must include a string")
            return Element(kind, Rect.fromJson(data.getValue("frame")), text)
        }
    }
}

/** A composable or view called from the app's code, for naming findings. */
data class Component(val name: String, val source: String, val frame: Rect, val path: List<String> = emptyList()) {
    fun toJson(): JsonObject = JsonObject(
        mapOf(
            "name" to JsonPrimitive(name),
            "source" to JsonPrimitive(source),
            "frame" to jsonList(frame.toList()),
            "path" to JsonArray(path.map { JsonPrimitive(it) }),
        ),
    )

    fun describe(): String {
        val inside = if (path.isNotEmpty()) " in ${path.takeLast(2).joinToString(" > ")}" else ""
        val src = if (source.isNotEmpty()) " ($source)" else ""
        return "$name$src$inside"
    }

    companion object {
        fun fromJson(data: JsonObject) = Component(
            data.getValue("name").jsonPrimitive.content,
            data.getValue("source").jsonPrimitive.content,
            Rect.fromJson(data.getValue("frame")),
            data["path"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
        )
    }
}

class Capture(
    val name: String,
    val platform: String,
    val scale: Double,
    val size: Pair<Double, Double>,
    val screenshot: File,
    val elements: MutableList<Element> = mutableListOf(),
    val components: List<Component> = emptyList(),
) {
    fun withComponents(components: List<Component>) = Capture(name, platform, scale, size, screenshot, elements, components)

    fun save(directory: File): File {
        directory.mkdirs()
        val data = buildMap<String, JsonElement> {
            put("schema", JsonPrimitive(SCHEMA))
            put("platform", JsonPrimitive(platform))
            put("scale", JsonPrimitive(scale))
            put("size", jsonList(listOf(this@Capture.size.first, this@Capture.size.second)))
            put("screenshot", JsonPrimitive(screenshot.name))
            put("elements", JsonArray(elements.map { it.toJson() }))
            if (components.isNotEmpty()) put("components", JsonArray(components.map { it.toJson() }))
        }
        val out = File(directory, "capture.json")
        out.writeText(PRETTY.encodeToString(JsonElement.serializer(), JsonObject(data)) + "\n")
        return out
    }

    companion object {
        fun load(path: File): Capture {
            val jsonPath = if (path.isDirectory) File(path, "capture.json") else path
            val data = Json.parseToJsonElement(jsonPath.readText()).jsonObject
            val schema = data["schema"]
            val schemaText = (schema as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (schemaText != SCHEMA) {
                val shown = if (schemaText != null) Py.repr(schemaText) else if (schema == null || schema is JsonNull) "None" else schema.toString()
                throw IllegalArgumentException("$jsonPath: unsupported schema $shown, expected ${Py.repr(SCHEMA)}")
            }
            val size = data.getValue("size").jsonArray.map { it.jsonPrimitive.double }
            return Capture(
                name = jsonPath.absoluteFile.parentFile.name,
                platform = data.getValue("platform").jsonPrimitive.content,
                scale = data.getValue("scale").jsonPrimitive.double,
                size = Pair(size[0], size[1]),
                screenshot = File(jsonPath.absoluteFile.parentFile, data.getValue("screenshot").jsonPrimitive.content),
                elements = (data["elements"]?.jsonArray ?: JsonArray(emptyList())).map { Element.fromJson(it.jsonObject) }.toMutableList(),
                components = (data["components"]?.jsonArray ?: JsonArray(emptyList())).map { Component.fromJson(it.jsonObject) },
            )
        }
    }
}

/** Captures under [path]: the directory itself, or one per subdirectory (sorted by name). */
fun loadScreens(path: File): LinkedHashMap<String, Capture> {
    if (File(path, "capture.json").exists() || path.name.endsWith(".json")) {
        val capture = Capture.load(path)
        return linkedMapOf(capture.name to capture)
    }
    if (!path.isDirectory) throw java.io.FileNotFoundException("$path: no such directory")
    val screens = LinkedHashMap<String, Capture>()
    for (d in path.listFiles()!!.sortedBy { it.name }) {
        if (File(d, "capture.json").exists()) screens[d.name] = Capture.load(d)
    }
    if (screens.isEmpty()) throw IllegalArgumentException("$path: no capture.json found")
    return screens
}

internal val PRETTY = Json { prettyPrint = true; prettyPrintIndent = "  " }

internal fun jsonList(values: List<Double>) = JsonArray(values.map { JsonPrimitive(it) })
