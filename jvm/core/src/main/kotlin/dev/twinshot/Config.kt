package dev.twinshot

import org.tomlj.Toml
import org.tomlj.TomlTable
import java.io.File

/** Tolerances, optionally read from `twinshot.toml`. */
class Tolerance(
    /** Allowed position difference of platform controls, in dp/pt (their intrinsic sizes differ per platform). */
    var position: Double = 2.0,
    /** Allowed position difference of drawn text, in dp/pt. With the shared test font, matching text lands within 0.7dp. */
    var textPosition: Double = 1.0,
    /** Allowed width/height difference of drawn text, in dp/pt. */
    var size: Double = 2.0,
    /** CIELAB ΔE by which a pixel may fall outside the colors within 1dp/pt on the other side. */
    var colorDeltaE: Double = 3.0,
    /** Area of connected differing pixels at which the screen fails, in dp²/pt². */
    var minClusterArea: Double = 6.0,
) {
    companion object {
        private val KEYS = listOf("position", "text_position", "size", "color_delta_e", "min_cluster_area")

        fun load(path: File?): Tolerance {
            val tolerance = Tolerance()
            if (path == null) return tolerance
            val result = Toml.parse(path.toPath())
            if (result.hasErrors()) throw IllegalArgumentException("$path: ${result.errors().first()}")
            val unknownSections = result.keySet().filter { it != "tolerance" }.sorted()
            val table: TomlTable? = result.getTable("tolerance")
            if (table != null) {
                for (key in table.keySet()) {
                    if (key !in KEYS) throw IllegalArgumentException("$path: unknown tolerance ${Py.repr(key)}")
                    val raw = table.get(key)
                    val value = when (raw) {
                        is Double -> raw
                        is Long -> raw.toDouble()
                        is Boolean -> if (raw) 1.0 else 0.0
                        is String -> raw.trim().toDoubleOrNull() ?: throw IllegalArgumentException("could not convert string to float: ${Py.repr(raw)}")
                        else -> throw IllegalArgumentException("$path: tolerance ${Py.repr(key)} must be a number")
                    }
                    when (key) {
                        "position" -> tolerance.position = value
                        "text_position" -> tolerance.textPosition = value
                        "size" -> tolerance.size = value
                        "color_delta_e" -> tolerance.colorDeltaE = value
                        "min_cluster_area" -> tolerance.minClusterArea = value
                    }
                }
            }
            if (unknownSections.isNotEmpty()) {
                throw IllegalArgumentException("$path: unknown section(s) [${unknownSections.joinToString(", ") { Py.repr(it) }}]")
            }
            return tolerance
        }
    }
}
