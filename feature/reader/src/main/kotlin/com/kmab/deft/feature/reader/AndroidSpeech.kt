package com.kmab.deft.feature.reader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.io.IOException
import java.util.Locale
import java.util.UUID

/** The selected installed Android voice owns synthesis. Book text never goes to an online voice. */
internal class AndroidSpeech(
    context: Context,
    onFocusLost: () -> Unit,
) : Closeable {
    private val ready = CompletableDeferred<Boolean>()
    private val engine = TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    private val focus =
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change -> if (change < 0) onFocusLost() }
            .build()

    suspend fun start(language: String?) {
        if (withTimeoutOrNull(ENGINE_START_TIMEOUT_MS) { ready.await() } != true) {
            throw IOException("Android speech could not start. Check your text-to-speech settings.")
        }
        selectVoice(language)
        engine.setAudioAttributes(attributes)
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            throw IOException("Audio is in use. Try read-aloud again.")
        }
    }

    private fun selectVoice(language: String?) {
        val languageCode = language?.let(Locale::forLanguageTag)?.language?.takeIf { it.isNotBlank() && it != "und" }
        val voices =
            engine.voices.orEmpty().filter { voice ->
                !voice.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()
            }
        val preferred = engine.defaultVoice
        val eligible = voices.filter { languageCode == null || it.locale.language == languageCode }
        val voice =
            eligible.firstOrNull { it.name == preferred?.name }
                ?: eligible.firstOrNull { it.locale.language == Locale.getDefault().language }
                ?: eligible.maxByOrNull { it.quality }
                ?: throw IOException("Install an offline voice for this language in Android’s text-to-speech settings.")
        if (engine.setVoice(voice) !=
            TextToSpeech.SUCCESS
        ) {
            throw IOException("Android could not select the offline voice.")
        }
    }

    suspend fun speak(text: String) {
        val completed = CompletableDeferred<Boolean>()
        val id = UUID.randomUUID().toString()
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    if (utteranceId == id) completed.complete(true)
                }

                @Deprecated("Android engines may report a synthesis error through this callback.")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == id) completed.complete(false)
                }

                override fun onStop(
                    utteranceId: String?,
                    interrupted: Boolean,
                ) {
                    if (utteranceId == id) completed.complete(false)
                }
            },
        )
        if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS || !completed.await()) {
            throw IOException("Android could not read this passage aloud.")
        }
    }

    override fun close() {
        engine.stop()
        audio.abandonAudioFocusRequest(focus)
        engine.shutdown()
    }
}

private const val ENGINE_START_TIMEOUT_MS = 10_000L
