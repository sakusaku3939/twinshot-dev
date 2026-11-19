package dev.twinshot

import org.tomlj.Toml
import java.io.File

/** Tolerances, optionally read from `twinshot.toml` (section `[tolerance]`). */
data class Tolerance(
    /** Allowed position difference of platform controls, in dp/pt (their intrinsic sizes differ per platform). */
    val position: Double = 2.0,
    /** Allowed position difference of drawn text, in dp/pt. With the shared test font, matching text lands within 0.7dp. */
    val textPosition: Double = 1.0,
    /** Allowed width/height difference of drawn text, in dp/pt. */
    val size: Double = 2.0,
    /** CIELAB ΔE by which a pixel may fall outside the colors within 1dp/pt on the other side. */
    val colorDeltaE: Double = 3.0,
    /** Area of connected differing pixels at which the screen fails, in dp²/pt². */
    val minClusterArea: Double = 6.0,
) {
    companion object {
        fun load(path: File?): Tolerance {
            if (path == null) return Tolerance()
            val toml = Toml.parse(path.toPath())
            toml.errors().firstOrNull()?.let { throw IllegalArgumentException("$path: $it") }
            var tolerance = Tolerance()
            val table = toml.getTable("tolerance")
            for ((key, raw) in table?.toMap().orEmpty()) {
                val value = when (raw) {
                    is Double -> raw
                    is Long -> raw.toDouble()
                    else -> throw IllegalArgumentException("$path: tolerance ${Py.repr(key)} must be a number")
                }
                tolerance = when (key) {
                    "position" -> tolerance.copy(position = value)
                    "text_position" -> tolerance.copy(textPosition = value)
                    "size" -> tolerance.copy(size = value)
                    "color_delta_e" -> tolerance.copy(colorDeltaE = value)
                    "min_cluster_area" -> tolerance.copy(minClusterArea = value)
                    else -> throw IllegalArgumentException("$path: unknown tolerance ${Py.repr(key)}")
                }
            }
            val unknown = toml.keySet().filter { it != "tolerance" }.sorted()
            if (unknown.isNotEmpty()) throw IllegalArgumentException("$path: unknown section(s) [${unknown.joinToString(", ") { Py.repr(it) }}]")
            return tolerance
        }
    }
}
