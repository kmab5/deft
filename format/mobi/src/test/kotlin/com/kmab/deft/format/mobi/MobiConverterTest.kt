package com.kmab.deft.format.mobi

import com.kmab.deft.core.model.MetadataException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

@Suppress("NestedBlockDepth") // Each fixture owns its temporary archive and opened streams.
class MobiConverterTest {
    private fun sample(name: String) = javaClass.getResource("/mobi/sample-$name.mobi")!!.readBytes()

    @Test fun scansBothEditionsOfCompoundBookAndRefusesAnEncryptedSecondEdition() {
        val data = sample("ncx")
        val meta = MobiConverter.extract(data.inputStream(), "book.azw")
        assertFalse(meta.drmProtected)
        assertFalse(meta.title.isNullOrBlank())
        assertEquals("en", meta.language)
        val directory = ByteBuffer.wrap(data)
        val kf8 = directory.getInt(78 + 12 * 8)
        directory.putShort(kf8 + 12, 17)
        assertTrue(MobiConverter.extract(data.inputStream(), "book.azw").drmProtected)
        val target = File.createTempFile("deft-protected", ".epub")
        try {
            assertThrows(
                MetadataException::class.java,
            ) { MobiConverter.convert(data.inputStream(), "book.azw", target) }
            assertEquals(0, target.length())
        } finally {
            target.delete()
        }
    }

    @Test fun convertsLegacyCompoundAndStandaloneKf8WithSpineAndLocalNavigation() {
        for (name in listOf("cp1252", "ncx", "obfuscated-fonts")) {
            val target = File.createTempFile("deft-kindle", ".epub")
            try {
                MobiConverter.convert(sample(name).inputStream(), "$name.azw", target)
                java.util.zip.ZipFile(target).use { zip ->
                    val first = zip.entries().nextElement()
                    assertEquals("mimetype", first.name)
                    assertEquals(java.util.zip.ZipEntry.STORED, first.method)

                    fun doc(path: String) =
                        zip.getInputStream(zip.getEntry("OEBPS/$path")).use {
                            javax.xml.parsers.DocumentBuilderFactory
                                .newInstance()
                                .apply { isNamespaceAware = true }
                                .newDocumentBuilder()
                                .parse(it)
                        }
                    val pkg = doc("content.opf")
                    assertEquals("3.0", pkg.documentElement.getAttribute("version"))
                    val refs = pkg.getElementsByTagName("itemref")
                    assertTrue(refs.length > 0)
                    val nav = doc("nav.xhtml")
                    val links = nav.getElementsByTagName("a")
                    assertTrue(links.length > 0)
                    val chapter = (links.item(0) as org.w3c.dom.Element).getAttribute("href").substringBefore('#')
                    assertTrue(
                        doc(chapter)
                            .getElementsByTagName("body")
                            .item(0)
                            .textContent
                            .isNotBlank(),
                    )
                    if (name == "ncx") assertTrue("compound book preserves its chapter links", links.length > 1)
                }
            } finally {
                target.delete()
            }
        }
    }

    @Test fun eachKindleContentsDestinationHasItsOwnReadingOrderItem() {
        for (name in listOf("ncx", "cp1252")) {
            val target = File.createTempFile("kindle-chapters", ".epub")
            try {
                MobiConverter.convert(sample(name).inputStream(), name, target)
                java.util.zip.ZipFile(target).use { zip ->
                    fun read(path: String) =
                        zip.getInputStream(zip.getEntry("OEBPS/$path")).bufferedReader().use { it.readText() }
                    val nav = org.jsoup.Jsoup.parse(read("nav.xhtml"))
                    val paths = nav.select("a").map { it.attr("href").substringBefore('#') }
                    assertEquals("Distinct sections in $name", paths.size, paths.distinct().size)
                    for (anchor in nav.select("a")) {
                        val href = anchor.attr("href")
                        val section = org.jsoup.Jsoup.parse(read(href.substringBefore('#')))
                        assertTrue(!href.contains('#') || section.getElementById(href.substringAfter('#')) != null)
                    }
                    if (name == "cp1252") {
                        val first = org.jsoup.Jsoup.parse(read(paths.first()))
                        val codeLink = first.selectFirst("p a")!!.attr("href")
                        assertEquals(paths.last(), codeLink.substringBefore('#'))
                        assertTrue(
                            org.jsoup.Jsoup
                                .parse(read(paths.last()))
                                .select("pre")
                                .isNotEmpty(),
                        )
                    }
                }
            } finally {
                target.delete()
            }
        }
    }

    @Test fun ignoresAStaleCompoundPointerWithoutItsBoundaryMarker() {
        val data = sample("ncx")
        val directory = ByteBuffer.wrap(data)
        data[directory.getInt(78 + 11 * 8)] = 0
        directory.putShort(directory.getInt(78 + 12 * 8) + 12, 17)
        assertFalse(MobiConverter.extract(data.inputStream(), "standalone.azw3").drmProtected)
    }

    @Test fun recognizesKfxEvenWithAnAzwExtension() {
        for (magic in listOf("CONT", "\u00eaDRMION\u00ee", "\u00e0\u0001\u0000\u00ea")) {
            val meta = MobiConverter.extract(magic.toByteArray(Charsets.ISO_8859_1).inputStream(), "book.azw")
            assertTrue(meta.drmProtected)
        }
    }
}
