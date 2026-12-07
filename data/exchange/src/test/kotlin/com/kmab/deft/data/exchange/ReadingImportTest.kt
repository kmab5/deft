package com.kmab.deft.data.exchange

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ReadingImportTest {
    @Test fun actualExporterFixturesAreRecognized() {
        for (name in listOf("profile-v1.json", "goodreads.csv", "storygraph.csv", "hardcover.csv")) {
            val file = javaClass.getResourceAsStream("/$name")!!.use(ReadingImportFile::parse)
            assertEquals(1, file.books.size)
            val book = file.books.single()
            assertEquals(if (name == "goodreads.csv") 4.0 else 3.5, book.rating)
            if (name == "profile-v1.json") assertEquals("ab".repeat(32), book.hash)
            if (name == "hardcover.csv" || name == "storygraph.csv") {
                assertEquals(
                    "2026-12-02",
                    book.attempts
                        .single()
                        .endedAt
                        ?.atZone(java.time.ZoneId.systemDefault())
                        ?.toLocalDate()
                        .toString(),
                )
            }
        }
    }

    @Test fun quotedNewlinesAndEscapedQuotesRemainOneCsvField() {
        val file = "Title,Author,Exclusive Shelf,My Rating,My Review\r\nA,B,to-read,0,\"One\n\"\"two\"\"\""
        val book = ReadingImportFile.parse(file.byteInputStream()).books.single()
        assertNull(book.rating)
        assertEquals("One\n\"two\"", book.review)
    }

    @Test fun isbnMatchingChecksTheDigitAndNormalizesGoodreadsSpreadsheetQuoting() {
        assertEquals("9780306406157", isbnKey("=\"0-306-40615-2\""))
        assertEquals("9780306406157", isbnKey("9780306406157"))
        assertNull(isbnKey("9780306406158"))
        assertNull(isbnKey("0123456780"))
    }

    @Test fun incompleteCsvAndUnsupportedProfilesAreRejectedBeforePreview() {
        for (bad in listOf(
            "Title,Author,Exclusive Shelf\nA,B,\"read",
            """{"schemaVersion":99,"books":[]}""",
            "Title,Author\nA,B",
        )) {
            assertThrows(IllegalArgumentException::class.java) { ReadingImportFile.parse(bad.byteInputStream()) }
        }
    }
}
