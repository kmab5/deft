package com.kmab.deft.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadAloudTest {
    @Test fun splitsLongPassagesWithoutLosingWords() {
        val words = List(170) { "word$it" }
        val chunks = speechChunks(words.joinToString(" ")).toList()
        assertTrue(chunks.all { it.length <= 280 })
        assertEquals(words, chunks.flatMap { it.split(" ") })
    }

    @Test fun preservesUnspacedTextAndSurrogatePairs() {
        val text = "文😀".repeat(300)
        val chunks = speechChunks(text).toList()
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() })
        assertTrue(speechChunks("  \n  ").none())
    }
}
