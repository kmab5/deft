package com.kmab.deft.format.mobi

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class KindleChaptersTest {
    @Test fun recoversNamedChapterTargetsWhenTheIndexPointsEverywhereAtOneFootnote() {
        val markup = """
            <div><p><a href="#note">Chapter One</a></p><p><a href="#note">Chapter Two</a></p>
            <p><a name="one">Chapter One</a></p><p>First paragraph.</p>
            <p><a name="two">Chapter Two</a></p><p>Second paragraph.</p><aside id="note">Note</aside></div>
            """
        val toc =
            """<li><a href="book.html#note">Chapter One</a></li>""" +
                """<li><a href="book.html#note">Chapter Two</a></li>"""
        convert(markup, toc) { sections, links ->
            assertEquals(3, sections.size)
            assertEquals(listOf("Chapter One", "Chapter Two"), links.map { it.text() })
            val destinations = links.map { it.attr("href") }
            assertEquals(destinations, sections.first().select("a[href]").map { it.attr("href") })
            assertEquals(listOf("book-2.xhtml#one", "book-3.xhtml#two"), destinations)
            assertFalse(sections[1].text().contains("Second paragraph."))
            assertEquals("Chapter Two", sections[2].getElementById("two")!!.text())
        }
    }

    @Test fun repeatedLabelsUseTheirDistinctNamedHeadingsInReadingOrder() {
        val toc = """<li><a href="book.html#bad">Prologue</a></li>"""
        val markup = """
            <a id="first">Prologue</a><p>Book one.</p>
            <a id="second">Prologue</a><p>Book two.</p><aside id="bad">Note</aside>
            """
        convert(markup, toc + toc) { _, links ->
            assertEquals(listOf("book.html#first", "book-2.xhtml#second"), links.map { it.attr("href") })
        }
    }

    @Test fun usesStyledTitlesAfterExplicitPageBreaksWhenTheBookHasNoIndex() {
        val markup = """
            <p>Title page</p><mbp:pagebreak/><a></a><br/><p align="center"><b>Arrival</b></p><p>Near land.</p>
            <mbp:pagebreak/><p align="center"><b>Departure</b></p><p>At sea.</p>
            """
        convert(markup, "") { sections, links ->
            assertEquals(listOf("Arrival", "Departure"), links.map { it.text() })
            assertEquals(3, sections.size)
        }
    }

    @Test fun legacyParagraphsAndChapterBreaksUseReflowableSpacing() {
        val markup = """<a id="one"></a><p width="1em" height="0pt">One</p><mbp:pagebreak/>
            <a id="two"></a><br/><br/><br/><br/><br/><p>Chapter 2</p><pre>line one
            line two</pre>"""
        val toc = """<li><a href="book.html#one">One</a></li><li><a href="book.html#two">Two</a></li>"""
        convert(markup, toc) { sections, _ ->
            assertTrue(
                sections
                    .first()
                    .selectFirst("p")!!
                    .attr("style")
                    .contains("margin-top:0pt"),
            )
            assertTrue(
                sections
                    .first()
                    .selectFirst("p")!!
                    .attr("style")
                    .contains("text-indent:1em"),
            )
            assertTrue(sections.first().select(".deft-pagebreak").isEmpty())
            assertTrue(sections.last().select("br").size <= 1)
            assertTrue(
                sections
                    .last()
                    .selectFirst("pre")!!
                    .wholeText()
                    .contains('\n'),
            )
        }
    }

    @Test fun keepsLinkTargetsOnTrimmedPageBreaksAndLines() {
        val markup = """
            <p><a href="#marker">Second</a> <a href="#line">Line</a></p>
            <mbp:pagebreak id="marker"/><br id="line"/><p>Start here.</p>
            """
        val toc = """<li><a href="book.html">First</a></li><li><a href="book.html#marker">Second</a></li>"""
        convert(markup, toc) { sections, _ ->
            assertEquals(2, sections.size)
            assertEquals(
                listOf("book-2.xhtml#marker", "book-2.xhtml#line"),
                sections.first().select("a[href]").map { it.attr("href") },
            )
            assertTrue(sections.last().getElementById("marker") != null)
            assertTrue(sections.last().getElementById("line") != null)
        }
    }

    @Test fun derivesMissingNavigationFromThePublishersLinkedContents() {
        val markup = """<guide><reference type="toc" href="#contents"/></guide><a id="contents"></a>
            <p><a href="#one">Arrival</a></p><p><a href="#two">Departure</a></p><mbp:pagebreak/>
            <a id="one"></a><p>We came ashore.</p><mbp:pagebreak/><a id="two"></a><p>We went to sea.</p>"""
        convert(markup, "") { sections, links ->
            assertEquals(listOf("Arrival", "Departure"), links.map { it.text() })
            assertEquals(3, sections.size)
        }
    }

    private fun convert(
        markup: String,
        toc: String,
        verify: (List<org.jsoup.nodes.Document>, List<org.jsoup.nodes.Element>) -> Unit,
    ) {
        val dir = Files.createTempDirectory("kindle-test").toFile()
        try {
            dir.resolve("book.html").writeText(markup)
            val chapters = KindleChapters(dir, "Book")
            val list = Jsoup.parse("<ol>$toc</ol>").selectFirst("ol")!!
            chapters.prepare("book.html", list, true)
            val docs = mutableListOf<org.jsoup.nodes.Document>()
            chapters.write { _, doc -> docs += doc }
            val links = list.select("a").onEach { it.attr("href", chapters.destination("", it.attr("href"))) }
            verify(docs, links)
        } finally {
            dir.deleteRecursively()
        }
    }
}
