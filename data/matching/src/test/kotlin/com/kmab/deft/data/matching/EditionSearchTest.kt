package com.kmab.deft.data.matching

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditionSearchTest {
    private val edition =
        Edition(
            "OL3404981M",
            "OL27448W",
            "The Lord of the Rings",
            listOf("J.R.R. Tolkien"),
            listOf("9780618640157"),
            "2005",
            null,
        )

    @Test fun keepsTheIsbnPairOfTheSelectedPrinting() {
        val dune = edition.copy(isbns = listOf("0441172660", "0441172717", "9780441172665", "9780441172719"))
        assertEquals("0441172717" to "9780441172719", dune.identifiers("9780441172719"))
        assertEquals("0441172717" to "9780441172719", dune.identifiers("0441172717"))
    }

    @Test fun uniqueExactEditionRequiresAgreementAndACompleteSearch() {
        val local = Lookup("The Lord of the Rings", "J. R. R. Tolkien", "9780618640157")
        assertEquals(edition, SearchResult(listOf(edition), true).automatic(local))
        assertNull(SearchResult(listOf(edition), false).automatic(local))
        assertNull(SearchResult(listOf(edition, edition.copy(id = "OL42M")), true).automatic(local))
        assertNull(SearchResult(listOf(edition), true).automatic(local.copy(title = "The Hobbit")))
        assertNull(SearchResult(listOf(edition), true).automatic(local.copy(author = "Another Writer")))
        assertNull(SearchResult(listOf(edition), true).automatic(local.copy(isbn = null)))
    }
}
