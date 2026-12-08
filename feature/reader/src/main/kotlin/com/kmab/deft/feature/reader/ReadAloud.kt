@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package com.kmab.deft.feature.reader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.Content
import org.readium.r2.shared.publication.services.content.content
import java.io.Closeable
import java.io.IOException

/** The voice that speaks a book. It exists only while read-aloud is playing. */
internal interface SpeechEngine : Closeable {
    suspend fun start(language: String?)

    suspend fun speak(text: String)
}

internal class ReadAloud(
    context: Context,
    private val scope: CoroutineScope,
    private val publication: Publication,
    private val notice: (String) -> Unit,
    private val listening: (Boolean) -> Unit = {},
    private val engine: (onFocusLost: () -> Unit) -> SpeechEngine = { AndroidSpeech(context, it) },
) {
    var playing by mutableStateOf(false)
        private set
    private var job: Job? = null
    private var speech: SpeechEngine? = null
    private var iterator: Content.Iterator? = null
    private var pending: Iterator<String> = emptyList<String>().iterator()
    private var current: String? = null
    private var audible = false

    fun play(
        from: Locator?,
        follow: (Locator) -> Unit,
    ) {
        if (playing) return
        playing = true
        job =
            scope.launch {
                try {
                    val speaker = engine(::pause)
                    speech = speaker
                    speaker.start(publication.metadata.languages.firstOrNull())
                    markAudible(true)
                    val text =
                        iterator ?: publication.content(from)?.iterator()
                            ?: throw IOException("This book has no readable text.")
                    iterator = text
                    while (true) {
                        ensureActive()
                        val words = current ?: nextWords(text, follow) ?: break
                        current = words
                        speaker.speak(words)
                        current = null
                    }
                    reset()
                } catch (failure: IOException) {
                    notice(failure.localizedMessage ?: "Read-aloud stopped.")
                    pause()
                } catch (failure: SecurityException) {
                    notice(failure.localizedMessage ?: "Android denied access to the speech engine.")
                    pause()
                }
            }
    }

    private suspend fun nextWords(
        text: Content.Iterator,
        follow: (Locator) -> Unit,
    ): String? {
        while (!pending.hasNext()) {
            val element = text.nextOrNull() ?: return null
            if (element is Content.TextElement && element.text.isNotBlank()) {
                pending = speechChunks(element.text).iterator()
                follow(element.locator)
            }
        }
        return pending.next()
    }

    /** Tracking counts listening only while the voice holds the speech engine and audio focus. */
    private fun markAudible(value: Boolean) {
        if (audible == value) return
        audible = value
        listening(value)
    }

    fun pause() {
        playing = false
        markAudible(false)
        job?.cancel()
        job = null
        speech?.close()
        speech = null
    }

    fun reset() {
        pause()
        iterator = null
        pending = emptyList<String>().iterator()
        current = null
    }
}

private const val MAX_SPOKEN_CHARS = 280

internal fun speechChunks(text: String): Sequence<String> =
    sequence {
        val breaks = java.text.BreakIterator.getSentenceInstance()
        breaks.setText(text)
        var start = breaks.first()
        var end = breaks.next()
        while (end != java.text.BreakIterator.DONE) {
            while (end - start > MAX_SPOKEN_CHARS) {
                var cut = start + MAX_SPOKEN_CHARS
                if (Character.isLowSurrogate(text[cut])) cut--
                val space = text.lastIndexOf(' ', cut)
                if (space > start) cut = space
                text
                    .substring(start, cut)
                    .trim()
                    .takeIf(String::isNotEmpty)
                    ?.let { yield(it) }
                start = cut
            }
            text
                .substring(start, end)
                .trim()
                .takeIf(String::isNotEmpty)
                ?.let { yield(it) }
            start = end
            end = breaks.next()
        }
    }
