@file:OptIn(ExperimentalSerializationApi::class)

package dev.twinshot

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.IOException

/*
 * Platform-neutral capture format.
 *
 * A capture is a directory holding `capture.json` and the screenshot it
 * references. It records one rendered screen and where text and platform
 * controls are, as far as the UI toolkit tells without app changes: text as
 * element frames with their visible strings. All geometry is in logical units
 * (dp on Android, pt on iOS); `scale` converts logical units to screenshot pixels.
 */
const val SCHEMA = "twinshot/capture@5"

/** What an element is. Platform controls look like their platform: only their position is compared. */
enum class Kind(val id: String, val native: Boolean) {
    TEXT("text", false),
    SWITCH("switch", true),
    CHECKBOX("checkbox", true),
    RADIO("radio", true),
    SLIDER("slider", true),
    PROGRESS("progress", true),
    PICKER("picker", true),
    TEXTFIELD("textfield", true),
    NAVBAR("navbar", true),
    TABBAR("tabbar", true),
    TOOLBAR("toolbar", true),
    TABS("tabs", true),
    PAGECONTROL("pagecontrol", true),
    ;

    companion object {
        fun of(id: String): Kind = entries.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("unknown element kind ${Py.repr(id)}, expected one of ${Py.reprTuple(entries.map { it.id })}")
    }
}

/** A rectangle in dp/pt; written as `[x, y, w, h]` rounded to 2 decimals. */
@Serializable(with = RectAsList::class)
data class Rect(val x: Double, val y: Double, val w: Double, val h: Double) {
    val centerX: Double get() = x + w / 2
    val centerY: Double get() = y + h / 2
    fun rounded(): List<Double> = listOf(Py.round(x, 2), Py.round(y, 2), Py.round(w, 2), Py.round(h, 2))
    fun contains(px: Double, py: Double) = x <= px && px < x + w && y <= py && py < y + h
}

object RectAsList : KSerializer<Rect> {
    private val list = ListSerializer(Double.serializer())
    override val descriptor: SerialDescriptor = SerialDescriptor("dev.twinshot.Rect", list.descriptor)
    override fun serialize(encoder: Encoder, value: Rect) = encoder.encodeSerializableValue(list, value.rounded())
    override fun deserialize(decoder: Decoder): Rect {
        val v = decoder.decodeSerializableValue(list)
        if (v.size != 4) throw SerializationException("a frame needs 4 numbers, got ${v.size}")
        return Rect(v[0], v[1], v[2], v[3])
    }
}

data class Element(val kind: Kind, val frame: Rect, val text: String? = null)

/** What a note says: part of the screen was not compared, or only a record. */
@Serializable
enum class NoteKind {
    /** Part of the screen was not compared: the screen is unverified until the note is approved. */
    @SerialName("unchecked") UNCHECKED,
    /** A record of how something was compared; it does not affect the result. */
    @SerialName("info") INFO,
    ;

    val id: String get() = serializer().descriptor.getElementName(ordinal)
}

/**
 * A note on a screen, written by the capture (`capture.json`) or by the comparison. An [NoteKind.UNCHECKED]
 * note gets an [id] and is approved like a finding; until then the screen is unverified, not passed.
 */
@Serializable
class Note(
    val kind: NoteKind,
    val message: String,
    var approved: Boolean = false,
    /** Short and stable for the same note: from the screen and the message. Selects notes to approve. */
    var id: String? = null,
)

/** A composable or view called from the app's code, for naming findings. */
@Serializable
data class Component(val name: String, val source: String, val frame: Rect, val path: List<String> = emptyList()) {
    fun describe(): String {
        val inside = if (path.isNotEmpty()) " in ${path.takeLast(2).joinToString(" > ")}" else ""
        val src = if (source.isNotEmpty()) " ($source)" else ""
        return "$name$src$inside"
    }
}

data class Size(val width: Double, val height: Double)

data class Capture(
    val name: String,
    val platform: String,
    val scale: Double,
    val size: Size,
    val screenshot: File,
    val elements: List<Element> = emptyList(),
    val components: List<Component> = emptyList(),
    /** What the capture knows about itself, such as content it left out (a presented sheet). */
    val notes: List<Note> = emptyList(),
) {
    fun save(directory: File): File {
        directory.mkdirs()
        val data = CaptureJson(
            SCHEMA, platform, scale, listOf(size.width, size.height), screenshot.name,
            elements.map { ElementJson(it.kind.id, it.frame, it.text) }, components, notes.map { NoteJson(it.kind, it.message) },
        )
        return File(directory, "capture.json").apply { writeText(PRETTY.encodeToString(CaptureJson.serializer(), data) + "\n") }
    }

    companion object {
        fun load(path: File): Capture {
            val jsonPath = if (path.isDirectory) File(path, "capture.json") else path
            val dir = jsonPath.absoluteFile.parentFile
            val tree = try {
                Json.parseToJsonElement(jsonPath.readText()).jsonObject
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("$jsonPath: not a JSON object (${e.message})")
            }
            val schema = tree["schema"]
            if ((schema as? JsonPrimitive)?.takeIf { it.isString }?.content != SCHEMA) {
                val shown = (schema as? JsonPrimitive)?.let { if (it.isString) Py.repr(it.content) else it.content } ?: "None"
                throw IllegalArgumentException(
                    "$jsonPath: capture format $shown is not ${Py.repr(SCHEMA)}, the version this twinshot reads; " +
                        "capture both sides again with the capture library of the same twinshot version",
                )
            }
            val data = try {
                LENIENT.decodeFromJsonElement(CaptureJson.serializer(), tree)
            } catch (e: SerializationException) {
                throw IllegalArgumentException("$jsonPath: ${e.message?.lineSequence()?.first()}")
            }
            if (data.size.size != 2) throw IllegalArgumentException("$jsonPath: size needs 2 numbers")
            val elements = data.elements.map { e ->
                val kind = Kind.of(e.kind)
                if (kind == Kind.TEXT && e.text == null) throw IllegalArgumentException("text elements must include a string")
                Element(kind, e.frame, e.text)
            }
            return Capture(
                dir.name, data.platform, data.scale, Size(data.size[0], data.size[1]), File(dir, data.screenshot), elements, data.components,
                data.notes.map { Note(it.kind, it.message) },
            )
        }
    }
}

@Serializable
private data class ElementJson(val kind: String, val frame: Rect, val text: String? = null)

@Serializable
private data class NoteJson(val kind: NoteKind, val message: String)

@Serializable
private data class CaptureJson(
    val schema: String,
    val platform: String,
    val scale: Double,
    val size: List<Double>,
    val screenshot: String,
    val elements: List<ElementJson> = emptyList(),
    @SerialName("components") val components: List<Component> = emptyList(),
    val notes: List<NoteJson> = emptyList(),
)

/** Captures under [path]: the directory itself, or one per subdirectory (sorted by name). */
fun loadScreens(path: File): Map<String, Capture> {
    if (File(path, "capture.json").exists() || path.name.endsWith(".json")) {
        val capture = Capture.load(path)
        return mapOf(capture.name to capture)
    }
    val children = path.listFiles() ?: throw IOException("$path: no such directory")
    val screens = children.sortedBy { it.name }.filter { File(it, "capture.json").exists() }.associate { it.name to Capture.load(it) }
    if (screens.isEmpty()) throw IllegalArgumentException("$path: no capture.json found")
    return screens
}

/** JSON as the reports write it: 2-space indent, absent values left out. */
internal val PRETTY = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
    explicitNulls = false
}

private val LENIENT = Json { ignoreUnknownKeys = true }
