package dev.twinshot.annotations

/**
 * Marks a @Preview function as the twinshot capture of [screen]. The iOS
 * preview it is compared with is marked `.twinshot("<screen>")`.
 *
 * Kept in the class files like @Preview, and read from them when previews
 * are scanned.
 */
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class Twinshot(val screen: String)
