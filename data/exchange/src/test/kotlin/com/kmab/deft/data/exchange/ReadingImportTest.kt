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

    @Test fun malformedCsvRowsAreSkippedWithTheirRowAndReasonWhileTheOthersAreRead() {
        val csv =
            listOf(
                "Title,Author,Exclusive Shelf,My Rating",
                "Good,A,read,4",
                "Odd shelf,B,shelved-somewhere,3",
                "Short,C",
                "",
                "Also good,D,to-read,0",
                "Bad stars,E,read,many",
            ).joinToString("\n")
        val file = ReadingImportFile.parse(csv.byteInputStream())
        assertEquals(listOf("Good", "Also good"), file.books.map { it.title })
        assertEquals(listOf("row 3 · Odd shelf", "row 4", "row 7 · Bad stars"), file.skipped.map { it.label })
        assertEquals(
            listOf(
                "Unknown reading status: shelved-somewhere.",
                "This row has 2 columns instead of 4.",
                "Invalid CSV rating.",
            ),
            file.skipped.map { it.reason },
        )
    }

    @Test fun unexpectedStoryGraphDatesSkipOnlyTheirRow() {
        val csv =
            listOf(
                "Title,Authors,Read Status,Dates Read",
                "Single day,A,read,2026/12/01",
                "No such month,B,read,2026/13/01-2026/13/02",
                "Fine,C,read,2026/12/01-2026/12/02",
            ).joinToString("\r\n")
        val file = ReadingImportFile.parse(csv.byteInputStream())
        assertEquals("Fine", file.books.single().title)
        assertEquals(
            listOf(
                ImportIssue("row 2", "Single day", "Invalid StoryGraph reading dates."),
                ImportIssue("row 3", "No such month", "Unreadable date: 2026/13/01."),
            ),
            file.skipped,
        )
    }

    @Test fun malformedProfileBooksCategoriesAndMembersAreSkippedIndividually() {
        val kept = "ab".repeat(32)
        val profile =
            """
            {"schemaVersion":1,"books":[
              {"contentHash":"$kept","title":"Kept","authors":[],"format":"PDF","readThroughs":[]},
              {"contentHash":"nope","title":"Bad hash","authors":[],"format":"PDF","readThroughs":[]},
              {"contentHash":"${"cd".repeat(32)}","title":"Bad read","authors":[],"format":"PDF",
               "readThroughs":[{"startedAt":"yesterday","outcome":"FINISHED"}]},
              7],
             "categories":[
              {"name":"Shelf","members":[{"contentHash":"$kept","position":1},{"position":2}]},
              {"members":[]}]}
            """.trimIndent()
        val file = ReadingImportFile.parse(profile.byteInputStream())
        val book = file.books.single()
        assertEquals("Kept", book.title)
        assertEquals(mapOf("Shelf" to 1.0), book.categories)
        assertEquals(
            listOf(
                ImportIssue("category 1", "Shelf", "A category member has no book hash."),
                ImportIssue("category 2", null, "Missing or invalid category name."),
                ImportIssue("book 2", "Bad hash", "Invalid book content hash."),
                ImportIssue("book 3", "Bad read", "Invalid read-through."),
                ImportIssue("book 4", null, "This entry is not a book."),
            ),
            file.skipped,
        )
    }

    @Test fun resultSummaryCountsImportedBooksAndSkippedItems() {
        assertEquals("Imported reading data for 1 book.", ImportResult(1, emptyList()).summary)
        val skipped = List(2) { ImportIssue("row ${it + 2}", null, "Invalid CSV rating.") }
        assertEquals(
            "Imported reading data for 3 books. Skipped 2 items that could not be read or applied.",
            ImportResult(3, skipped).summary,
        )
    }
}
