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

    @Test fun suggestedEditionIsTheOnlyExactIsbnHitThatAgreesOnTitleAndAuthor() {
        val local = Lookup("The Lord of the Rings", "J. R. R. Tolkien", "9780618640157")
        val other = edition.copy(id = "OL42M", title = "The Fellowship of the Ring")
        assertEquals(edition, listOf(edition).suggested(local))
        assertEquals(edition, listOf(other, edition).suggested(local))
        assertEquals(edition, listOf(edition).suggested(local.copy(author = null)))
        assertNull(listOf(edition, edition.copy(id = "OL42M")).suggested(local))
        assertNull(listOf(edition).suggested(local.copy(title = "The Hobbit")))
        assertNull(listOf(edition).suggested(local.copy(author = "Another Writer")))
        assertNull(listOf(edition).suggested(local.copy(isbn = null)))
        assertNull(listOf(edition.copy(isbns = listOf("9780441172719"))).suggested(local))
    }
}
