package com.kmab.deft.format.fixed

import com.kmab.deft.core.model.ExtractedMetadata
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class XmpMetadataTest {
    @Test fun dublinCoreListsRetainAllAuthorsAndPreferFirstTitle() {
        val xml =
            """<x xmlns:d="http://purl.org/dc/elements/1.1/" xmlns:r="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                |<d:title><r:Alt><r:li>First</r:li><r:li>Second</r:li></r:Alt></d:title>
                |<d:creator><r:Seq><r:li>One</r:li><r:li>Two</r:li></r:Seq></d:creator>
                |<d:identifier>urn:isbn:978-1-234567-89-7</d:identifier></x>
            """.trimMargin()
        val result = xmpMetadata(xml)
        assertEquals("First", result.title)
        assertEquals(listOf("One", "Two"), result.authors)
        assertEquals("9781234567897", result.isbn13)
    }

    @Test fun malformedAndEntityDocumentsCannotSupplyMetadata() {
        assertEquals(ExtractedMetadata.EMPTY, xmpMetadata("<x><"))
        assertEquals(ExtractedMetadata.EMPTY, xmpMetadata("<!DOCTYPE x [<!ENTITY title 'hidden'>]><x>&title;</x>"))
    }
}
