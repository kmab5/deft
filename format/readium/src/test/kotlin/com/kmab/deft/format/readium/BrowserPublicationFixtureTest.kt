@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.kmab.deft.format.readium

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.navigator.epub.css.ReadiumCss
import org.readium.r2.navigator.epub.css.UserProperties
import org.readium.r2.shared.util.Url
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

/** Exports production-sanitized content and the dependency's real assets for Chromium verification. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowserPublicationFixtureTest {
    /** Optional local diagnostic; never exports or commits the reader's book content. */
    @Test fun localDiagnosticBookSurvivesNormalizationAndActualReadiumInjection() {
        val path = System.getenv("DEFT_READER_DIAGNOSTIC_EPUB")
        org.junit.Assume.assumeTrue("Optional local EPUB diagnostic", !path.isNullOrBlank())
        val source = File(requireNotNull(path))
        val before =
            java.security.MessageDigest
                .getInstance("SHA-256")
                .digest(source.readBytes())
        var checked = 0
        ZipFile(source).use { archive ->
            archive
                .entries()
                .asSequence()
                .filter {
                    it.name.substringAfterLast('.').lowercase() in setOf("xhtml", "html", "htm")
                }.forEach { entry ->
                    val bytes = archive.getInputStream(entry).use { it.readBytes() }
                    val normalized = PublicationPolicy.sanitizeHtml(bytes)
                    val injected =
                        ReadiumCss(
                            assetsBaseHref = requireNotNull(Url("https://readium_assets/")),
                            userProperties = UserProperties(advancedSettings = true),
                        ).injectHtml(normalized)
                    javax.xml.parsers.DocumentBuilderFactory
                        .newInstance()
                        .newDocumentBuilder()
                        .parse(injected.toByteArray().inputStream())
                    checked++
                }
        }
        assertTrue(checked > 0)
        assertTrue(
            before.contentEquals(
                java.security.MessageDigest
                    .getInstance("SHA-256")
                    .digest(source.readBytes()),
            ),
        )
    }

    @Test fun publisherRootStyleSurvivesReadiumInjectionWithoutDuplicateAttributes() {
        val normalized =
            PublicationPolicy.sanitizeHtml(
                """<html xmlns="http://www.w3.org/1999/xhtml" style="font-size:1.136rem;color:#352010">
                <head><title>Publisher styles</title></head><body><p>Healthy chapter.</p></body></html>""",
            )
        val injected =
            ReadiumCss(
                assetsBaseHref = requireNotNull(Url("https://readium_assets/")),
                userProperties = UserProperties(advancedSettings = true),
            ).injectHtml(normalized)
        val parsed =
            javax.xml.parsers.DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(injected.toByteArray().inputStream())
        assertTrue(parsed.documentElement.textContent.contains("Healthy chapter."))
        assertTrue(injected.contains("font-size:1.136rem"))
        assertTrue(injected.contains("--USER__advancedSettings"))
    }

    @Test fun exportSanitizedPublicationThroughTheActualReadiumCssInjector() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File("build/browser-fixture").apply { mkdirs() }
        copyAssets(context, "readium", File(directory, "assets/readium"))
        File(directory, "__deft_fonts/probe.font").apply {
            parentFile?.mkdirs()
            writeBytes(context.assets.open("readium/fonts/OpenDyslexic-Regular.otf").use { it.readBytes() })
        }
        val original =
            """
            <html xmlns="http://www.w3.org/1999/xhtml" style="font-size:1.136rem"><head><title/><link rel="StyleSheet" href="publisher.css"/>
            <style>@font-face {font-family:Probe;src:url('https://readium_package/__deft_fonts/probe.font')}</style>
            <script>window.bookScriptRan=true</script></head><body onload="window.bookHandlerRan=true">
            <h1>Chapter one</h1><p id="sample">A readable paragraph with a local image.</p>
            <img id="local-image" src="image.svg"/><img id="remote-image" src="https://example.test/tracker.png"/>
            ${(1..40).joinToString("") { "<p>A long chapter paragraph $it for pagination and typography.</p>" }}
            </body></html>
            """.trimIndent()
        val sanitized = PublicationPolicy.sanitizeHtml(original)
        val injected =
            ReadiumCss(
                assetsBaseHref = requireNotNull(Url("https://readium_assets/")),
                userProperties = UserProperties(advancedSettings = true),
            ).injectHtml(sanitized)
                .replace(
                    "</head>",
                    "<script src=\"https://readium_assets/readium/scripts/readium-reflowable.js\"></script></head>",
                )
        File(directory, "publisher.css").writeText("h1 { text-align: center }")
        File(directory, "chapter.xhtml").writeText(injected)
        File(directory, "image.svg").writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"48\" height=\"32\">" +
                "<rect width=\"48\" height=\"32\" fill=\"red\"/></svg>",
        )
        assertTrue(injected.contains("ReadiumCSS-after.css"))
        assertTrue(injected.contains("readium-reflowable.js"))
        assertTrue(File(directory, "assets/readium/scripts/readium-reflowable.js").length() > 1000)
    }

    private fun copyAssets(
        context: Context,
        path: String,
        target: File,
    ) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            context.assets.open(path).use { source -> target.outputStream().use(source::copyTo) }
        } else {
            children.forEach { copyAssets(context, "$path/$it", File(target, it)) }
        }
    }
}
