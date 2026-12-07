package com.kmab.deft.format.convert

import com.kmab.deft.core.model.MetadataException
import com.kmab.deft.core.model.TxtOptions
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

class ConversionTest {
    @TempDir lateinit var dir: File

    private fun ZipFile.read(path: String) = getInputStream(getEntry(path)).bufferedReader().use { it.readText() }

    @Test
    fun txtEncodingChaptersAndDeterministicPublication() {
        val source = "Chapter I\r\nCafé & <river>\r\nChapter one began quietly.\r\n\r\nCHAPTER TWO\r\nFinish."
        for (encoding in listOf("UTF-8", "UTF-16", "windows-1252")) {
            val data = source.toByteArray(charset(encoding))
            val file = File(dir, "book.epub")
            val name = "Ada Lane - River.txt"
            val metadata = TxtConverter.extract(data.inputStream(), name)
            assertEquals(listOf("Ada Lane"), metadata.authors)
            TxtConverter.convert(data.inputStream(), name, file)
            val first = file.readBytes()
            TxtConverter.convert(data.inputStream(), name, file)
            assertArrayEquals(first, file.readBytes())
            ZipFile(file).use { zip ->
                assertEquals("mimetype", zip.entries().nextElement().name)
                assertEquals(ZipEntry.STORED, zip.getEntry("mimetype").method)
                assertEquals("application/epub+zip", zip.read("mimetype"))
                val pages = zip.publicationPages()
                assertEquals(2, pages.size)
                assertTrue(pages.first().contains("Café &amp; &lt;river&gt;"))
                assertTrue(zip.read("EPUB/nav.xhtml").contains("CHAPTER TWO"))
                assertTrue(zip.read("EPUB/package.opf").contains("Ada Lane"))
            }
        }
    }

    @Test
    fun correctedTextPreviewMatchesSavedChaptersAndRetainsBlankLines() {
        val data = "Chapter 1\nПривет\nмир\n\nДальше".toByteArray(charset("windows-1251"))
        val options = TxtOptions("windows-1251", true)
        assertEquals("Chapter 1\nПривет мир\n\nДальше", TxtConverter.preview(data.inputStream(), options))
        assertEquals(
            "Chapter 1\nПривет\nмир\n\nДальше",
            TxtConverter.preview(data.inputStream(), options.copy(joinWrappedLines = false)),
        )
        val file = File(dir, "joined.epub")
        TxtConverter.convert(data.inputStream(), "book.txt", file, options)
        ZipFile(file).use { assertTrue(it.publicationPages().single().contains("<p>Привет мир</p><p>Дальше</p>")) }
        val json = options.toJson("""{"existing":true}""")
        assertTrue(json.contains("existing"))
        assertEquals(options, TxtOptions.fromJson(json))
        assertEquals(TxtOptions(), TxtOptions.fromJson(null))
        assertTrue(options.variant != options.copy(joinWrappedLines = false).variant)
    }

    @Test
    fun printedChapterNumbersAndInternalPageChunksKeepOneContentsEntryPerChapter() {
        val out = File(dir, "chapters.epub")
        val body = "A line of body text.\n".repeat(9_000)
        val source = "\nChapter\n  1\n\n$body\nChapter\n  2\nArrival."
        TxtConverter.convert(source.byteInputStream(), "Novel.txt", out)
        ZipFile(out).use { zip ->
            val nav = zip.read("EPUB/nav.xhtml")
            assertEquals(2, Regex("<li>").findAll(nav).count())
            assertTrue(nav.contains(">Chapter 1</a>") && nav.contains(">Chapter 2</a>"))
            assertTrue(zip.publicationPages().size > 2)
        }
    }

    @Test
    fun joiningPrintedLinesPreservesIndentedParagraphStarts() {
        val text = "    The first line\ncontinues here.\n    Next paragraph\nends here."
        val out = File(dir, "print.epub")
        TxtConverter.convert(text.byteInputStream(), "Novel.txt", out, TxtOptions(joinWrappedLines = true))
        ZipFile(out).use {
            assertTrue(
                it.publicationPages().single().contains(
                    "<p>The first line continues here.</p><p>Next paragraph ends here.</p>",
                ),
            )
        }
    }

    private fun ZipFile.publicationPages(): List<String> {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        entries()
            .asSequence()
            .filter {
                it.name.endsWith(".xhtml") || it.name.endsWith(".opf") ||
                    it.name.endsWith(".xml")
            }.forEach { getInputStream(it).use(xml::parse) }
        return entries()
            .asSequence()
            .filter {
                it.name.endsWith(".xhtml") && !it.name.endsWith("/nav.xhtml")
            }.map { read(it.name) }
            .toList()
    }

    @Test
    fun plainAndZippedFictionBooksKeepImagesNotesAndMetadata() {
        val source = javaClass.getResourceAsStream("/journey.fb2")!!.use { it.readBytes() }
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use {
            it.putNextEntry(ZipEntry("book/journey.fb2"))
            it.write(source)
        }
        for (data in listOf(source, bytes.toByteArray())) {
            val md = Fb2Converter.extract(data.inputStream(), "journey.fb2")
            assertEquals("River & Sea", md.title)
            assertEquals(listOf("Ada Lane"), md.authors)
            assertEquals("Journeys", md.seriesName)
            assertEquals(2.0, md.seriesIndex)
            assertNotNull(md.coverImage)
            val file = File(dir, "journey.epub")
            Fb2Converter.convert(data.inputStream(), "journey.fb2", file)
            ZipFile(file).use { zip ->
                val pages = zip.publicationPages()
                assertEquals(2, pages.size)
                assertTrue(pages[0].contains("<em>the map</em>"))
                assertTrue(pages[0].contains("Across the river."))
                assertTrue(pages[0].contains("Wind from <em>the sea</em>"))
                assertTrue(zip.read("EPUB/nav.xhtml").contains("Crossing"))
                val link = Regex("""href="([^"]+\.xhtml)#([^"]+)"""").find(pages[0])!!
                assertTrue(zip.read("EPUB/" + link.groupValues[1]).contains("""id="${link.groupValues[2]}""""))
                assertTrue(zip.read("EPUB/package.opf").contains("cover-image"))
                val src = Regex("""src="([^"]+)"""").find(pages[0])!!.groupValues[1]
                assertArrayEquals(md.coverImage, zip.getInputStream(zip.getEntry("EPUB/$src")).readBytes())
            }
        }
    }

    @Test
    fun nestedFictionBookChaptersAndInlineImagesRemainNavigable() {
        val image = javaClass.getResourceAsStream("/harbor.png")!!.use { it.readBytes() }
        val binary =
            java.util.Base64
                .getEncoder()
                .encodeToString(image)
        val book =
            """<FictionBook><body><section><title><p>Coast</p></title>
               <section><title><p>Arrival</p><p>at sea</p></title>
               <section><title><p>The lighthouse</p></title><image href="#view"/></section>
               </section></section></body>
               <binary id="view" content-type="Image/PNG">$binary</binary></FictionBook>"""
        val out = File(dir, "coast.epub")
        Fb2Converter.convert(book.byteInputStream(), "coast.fb2", out)
        ZipFile(out).use { zip ->
            val nav = zip.read("EPUB/nav.xhtml")
            assertTrue(nav.contains("Arrival at sea</a><ol><li>"))
            val chapter = zip.publicationPages().single()
            val src = Regex("""<img[^>]* src="([^"]+)"""").find(chapter)!!.groupValues[1]
            assertArrayEquals(image, zip.getInputStream(zip.getEntry("EPUB/$src")).readBytes())
        }
    }

    @Test
    fun emptySourcesReportAReadableConversionFailure() {
        val out = File(dir, "empty.epub")
        for (empty in listOf("", "  \n ")) {
            assertThrows(MetadataException::class.java) {
                TxtConverter.convert(empty.byteInputStream(), "empty.txt", out)
            }
        }
        for (body in listOf("", "<section><p> </p></section>")) {
            val book = "<FictionBook><body>$body</body></FictionBook>"
            assertThrows(MetadataException::class.java) {
                Fb2Converter.convert(book.byteInputStream(), "empty.fb2", out)
            }
        }
    }

    @Test
    fun unavailableTextEncodingExplainsHowToCorrectIt() {
        val failure = assertThrows(MetadataException::class.java) { requestedCharset("x-unavailable-deft-charset") }
        assertTrue(failure.message.orEmpty().contains("text options"))
    }

    @Test
    fun fictionBookCitationsKeepOnlyNavigableWebAddresses() {
        val book =
            """<FictionBook><body><section><p>
                <a href="https://example.org/a?x=1&amp;y=2">Source</a>
                <a href="http://example.org/">Archive</a>
                <a href="file:///secret">Unsafe</a>
                <a href="https://">Incomplete</a>
            </p></section></body></FictionBook>"""
        val out = File(dir, "cited.epub")
        Fb2Converter.convert(book.byteInputStream(), "cited.fb2", out)
        ZipFile(out).use {
            val text = it.publicationPages().single()
            assertTrue(text.contains("""href="https://example.org/a?x=1&amp;y=2">Source"""))
            assertTrue(text.contains("""href="http://example.org/">Archive"""))
            assertTrue(text.contains("<a>Unsafe</a>"))
            assertTrue(text.contains("<a>Incomplete</a>"))
        }
    }

    @Test
    fun malformedAndDoctypeBooksFailOnScan() {
        for (text in listOf("<html/>", "<!DOCTYPE FictionBook><FictionBook/>")) {
            assertThrows(MetadataException::class.java) { Fb2Converter.extract(text.byteInputStream(), "book.fb2") }
        }
    }
}
