@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package com.kmab.deft.feature.reader

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.model.ReaderThemes
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Manifest
import org.readium.r2.shared.publication.Metadata
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.Content
import org.readium.r2.shared.publication.services.content.ContentService
import org.readium.r2.shared.publication.services.content.contentServiceFactory
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.resource.SingleResourceContainer
import org.readium.r2.shared.util.resource.StringResource
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadAloudSwitchTest {
    @get:Rule val compose = createComposeRule()
    private val enabled = mutableStateOf(true)
    private val engines = mutableListOf<FakeSpeechEngine>()
    private val listening = mutableListOf<Boolean>()
    private var created = 0
    private var speech: ReadAloud? = null

    @Test fun switchedOffShowsNoButtonAndCreatesNoSpeech() {
        enabled.value = false
        val publication = publication()
        try {
            show(publication)
            compose.onNodeWithText("Read aloud").assertDoesNotExist()
            compose.onNodeWithText("Pause read-aloud").assertDoesNotExist()
            compose.runOnIdle {
                assertNull(speech)
                assertEquals(0, created)
                assertTrue(engines.isEmpty())
                assertTrue(listening.isEmpty())
            }
        } finally {
            publication.close()
        }
    }

    @Test fun switchingOffWhileSpeakingStopsTheVoiceAndEndsListening() {
        val publication = publication()
        try {
            show(publication)
            compose.onNodeWithText("Read aloud").assertIsDisplayed()
            compose.runOnIdle { assertTrue(engines.isEmpty()) }
            compose.onNodeWithText("Read aloud").performClick()
            compose.onNodeWithText("Pause read-aloud").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(listOf("The moon rose."), engines.single().spoken)
                assertEquals(listOf(true), listening)
            }

            compose.runOnIdle { enabled.value = false }
            compose.onNodeWithText("Read aloud").assertDoesNotExist()
            compose.onNodeWithText("Pause read-aloud").assertDoesNotExist()
            compose.runOnIdle {
                assertNull(speech)
                assertTrue(engines.single().closed)
                assertEquals(listOf(true, false), listening)
            }

            compose.runOnIdle { enabled.value = true }
            compose.onNodeWithText("Read aloud").assertIsDisplayed()
            compose.runOnIdle {
                assertNotNull(speech)
                assertEquals(2, created)
                assertEquals(1, engines.size)
                assertEquals(listOf(true, false), listening)
            }
        } finally {
            publication.close()
        }
    }

    private fun show(publication: Publication) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            val scope = rememberCoroutineScope()
            val current =
                rememberSpeech(LocalLifecycleOwner.current.lifecycle, publication, enabled.value) { book ->
                    created++
                    ReadAloud(context, scope, book, {}, { listening += it }) {
                        FakeSpeechEngine().also(engines::add)
                    }
                }
            speech = current
            ReaderTheme(ReaderThemes.builtIn.first()) {
                SpeechControls(current, chrome = true, rendered = true) { it.play(null) {} }
            }
        }
    }

    private fun publication(): Publication {
        val href = requireNotNull(Url("chapter.xhtml"))
        val link = Link(href, mediaType = MediaType.XHTML, title = "Night")
        return Publication(
            Manifest(metadata = Metadata(), readingOrder = listOf(link)),
            SingleResourceContainer(href, StringResource("<html><body><p>The moon rose.</p></body></html>")),
            Publication.ServicesBuilder().apply {
                contentServiceFactory = { SpokenText(Locator(href, MediaType.XHTML), listOf("The moon rose.")) }
            },
        )
    }
}

/** Speaks without Android's engine and holds each passage until read-aloud is stopped. */
private class FakeSpeechEngine : SpeechEngine {
    val spoken = mutableListOf<String>()
    var closed = false

    override suspend fun start(language: String?) = Unit

    override suspend fun speak(text: String) {
        spoken += text
        awaitCancellation()
    }

    override fun close() {
        closed = true
    }
}

private class SpokenText(
    private val locator: Locator,
    private val passages: List<String>,
) : ContentService {
    override fun content(start: Locator?): Content =
        object : Content {
            override fun iterator(): Content.Iterator =
                object : Content.Iterator {
                    private var index = 0

                    override suspend fun hasPrevious() = false

                    override fun previous(): Content.Element = throw NoSuchElementException()

                    override suspend fun hasNext() = index < passages.size

                    override fun next(): Content.Element {
                        if (index >= passages.size) throw NoSuchElementException()
                        return Content.TextElement(
                            locator,
                            Content.TextElement.Role.Body,
                            listOf(Content.TextElement.Segment(locator, passages[index++], emptyList())),
                            emptyList(),
                        )
                    }
                }
        }
}
