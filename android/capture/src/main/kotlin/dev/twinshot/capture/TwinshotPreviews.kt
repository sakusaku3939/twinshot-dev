package dev.twinshot.capture

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview
import dev.twinshot.annotations.Twinshot as TwinshotMark
import java.io.File
import java.lang.reflect.Proxy

/** A preview to capture, and the screen name its capture is written under. */
class TwinshotPreview(val screen: String, internal val preview: ComposablePreview<AndroidPreviewInfo>) {
    override fun toString() = screen
}

/**
 * Captures the app's @Preview composables.
 *
 * A preview function marked `@Twinshot("<screen>")` is captured as
 * `<screen>`, and compared with the iOS preview marked `.twinshot("<screen>")`.
 *
 * Paths come from system properties set on the test task: `twinshot.out`
 * (where captures are written), `twinshot.fonts` (the test font directory)
 * and optionally `twinshot.sources` (the app's source directory, to name
 * findings after composables).
 */
object TwinshotPreviews {
    /**
     * The previews under [packages] marked with @Twinshot. Of a marked
     * function's @Preview annotations, the one without settings is captured
     * (the others are its dark, large font, ... variants).
     *
     * With [all], every preview without settings is returned, unmarked ones
     * named after their function (`CartKt.CartPreview[default]`), for
     * `twinshot pair` to suggest which previews to mark.
     */
    fun scan(vararg packages: String, all: Boolean = false): List<TwinshotPreview> {
        val previews = AndroidComposablePreviewScanner().scanPackageTrees(*packages).includePrivatePreviews()
            .includeAnnotationInfoForAllOf(TwinshotMark::class.java).getPreviews()
        val selected = mutableListOf<TwinshotPreview>()
        for ((screen, group) in previews.groupBy(::markedScreen)) {
            val plain = group.filter { unsupportedSettings(it.previewInfo).isEmpty() }
            if (screen == null) {
                if (all) plain.mapTo(selected) { TwinshotPreview(identity(it), it) }
                continue
            }
            val functions = group.map { "${it.declaringClass.substringAfterLast('.')}.${it.methodName}" }.distinct()
            require(functions.size == 1) { "@Twinshot(\"$screen\") marks more than one function: ${functions.joinToString()}" }
            require(screen.isNotEmpty() && '/' !in screen) { "${functions.single()}: invalid twinshot screen name" }
            require(plain.size == 1) {
                "${functions.single()}: @Twinshot needs exactly one @Preview without ${SETTINGS.joinToString()}; found ${plain.size}"
            }
            selected.add(TwinshotPreview(screen, plain.single()))
        }
        return selected
    }

    private fun markedScreen(preview: ComposablePreview<AndroidPreviewInfo>): String? =
        preview.otherAnnotationsInfo?.get(TwinshotMark::class.java.name)?.parameterValues?.getValue("screen") as String?

    /**
     * Renders [preview] with every font replaced by the test font and writes
     * its capture. Fails, writing nothing, when the preview draws characters
     * the test font has no glyph for. [wrap] puts each preview inside what
     * the app's previews need around them (for example a CompositionLocal
     * the screen reads).
     */
    fun capture(
        rule: AndroidComposeTestRule<*, out ComponentActivity>,
        preview: TwinshotPreview,
        wrap: @Composable (@Composable () -> Unit) -> Unit = { it() },
    ) {
        val out = File(requireNotNull(System.getProperty("twinshot.out")) { "set the system property twinshot.out" }, preview.screen)
        val fonts = File(requireNotNull(System.getProperty("twinshot.fonts")) { "set the system property twinshot.fonts" })
        val sources = System.getProperty("twinshot.sources")?.let(::File)
        val font = FontFamily(
            Font(File(fonts, "NotoSansTwinshot-Regular.ttf"), FontWeight.Normal),
            Font(File(fonts, "NotoSansTwinshot-SemiBold.ttf"), FontWeight.SemiBold),
            Font(File(fonts, "NotoSansTwinshot-Bold.ttf"), FontWeight.Bold),
        )
        Twinshot.capture(rule, out, sources, TestFontGlyphs(fonts)) {
            CompositionLocalProvider(
                LocalFontFamilyResolver provides testFontResolver(LocalFontFamilyResolver.current, font),
                LocalInspectionMode provides true,
            ) { wrap { preview.preview() } }
        }
    }

    private fun identity(preview: ComposablePreview<AndroidPreviewInfo>): String {
        val name = preview.previewInfo.name
        val index = preview.previewIndex?.let { "#$it" }.orEmpty()
        return "${preview.declaringClass.substringAfterLast('.')}.${preview.methodName}" + (if (name.isEmpty()) "" else "[$name]") + index
    }

    private val SETTINGS = listOf("widthDp", "heightDp", "locale", "fontScale", "uiMode", "device")

    /** Preview settings that would change the rendering; captures use the test's configuration instead. */
    private fun unsupportedSettings(info: AndroidPreviewInfo): List<String> = listOfNotNull(
        "widthDp".takeIf { info.widthDp != -1 },
        "heightDp".takeIf { info.heightDp != -1 },
        "locale".takeIf { info.locale.isNotEmpty() },
        "fontScale".takeIf { info.fontScale != 1f },
        "uiMode".takeIf { info.uiMode != 0 },
        "device".takeIf { info.device.isNotEmpty() },
    )

    /**
     * Resolves every font family, the default included, to the test font, so
     * that apps need no font switch for tests. Resolver is sealed for Kotlin
     * but a plain interface on the JVM, so it is implemented with a proxy.
     */
    internal fun testFontResolver(base: FontFamily.Resolver, font: FontFamily): FontFamily.Resolver =
        Proxy.newProxyInstance(base.javaClass.classLoader, arrayOf(FontFamily.Resolver::class.java)) { _, method, args ->
            val replaced = arrayOf<Any?>(*args.orEmpty())
            if (replaced.isNotEmpty() && (replaced[0] == null || replaced[0] is FontFamily)) replaced[0] = font
            try {
                method.invoke(base, *replaced)
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw e.targetException
            }
        } as FontFamily.Resolver
}
