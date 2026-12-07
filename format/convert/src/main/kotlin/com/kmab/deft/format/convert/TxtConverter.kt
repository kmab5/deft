package com.kmab.deft.format.convert

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ExtractedMetadata
import com.kmab.deft.core.model.FilenameMetadata
import com.kmab.deft.core.model.MetadataException
import com.kmab.deft.core.model.TxtBookConverter
import com.kmab.deft.core.model.TxtOptions
import org.mozilla.universalchardet.UniversalDetector
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset

private const val CONVERSION_REVISION = 3

object TxtConverter : TxtBookConverter {
    override val version = CONVERSION_REVISION
    override val formats = setOf(BookFormat.TXT)

    override fun extract(
        input: InputStream,
        fileName: String,
    ): ExtractedMetadata = FilenameMetadata.parse(fileName)

    override fun convert(
        input: InputStream,
        fileName: String,
        out: File,
        options: TxtOptions,
    ) {
        val stream = input.buffered()
        stream.mark(SAMPLE_SIZE + 1)
        val sample = readSample(stream)
        stream.reset()
        val encoding = options.encoding?.let(::requestedCharset) ?: detectEncoding(sample, sample.size)
        val metadata = extract(input, fileName)
        writePublication(out, metadata) {
            val chapters = TextChapters(this, metadata.title ?: fileName)
            val lines = stream.bufferedReader(encoding).lineSequence()
            for (line in paragraphs(lines, options)) chapters.append(line, options.joinWrappedLines)
            chapters.finish()
        }
    }

    fun preview(
        input: InputStream,
        options: TxtOptions,
    ): String {
        val sample = readSample(input)
        val encoding = options.encoding?.let(::requestedCharset) ?: detectEncoding(sample, sample.size)
        return paragraphs(sample.toString(encoding).lineSequence(), options).joinToString("\n").take(PREVIEW_CHARS)
    }

    private fun paragraphs(
        lines: Sequence<String>,
        options: TxtOptions,
    ): Sequence<String> =
        sequence {
            val pending = StringBuilder()
            var previousIndent = 0
            for (line in joinHeadingNumbers(lines)) {
                val indent = line.takeWhile(Char::isWhitespace).length
                if (!options.joinWrappedLines || line.isBlank() || isHeading(line)) {
                    if (pending.isNotEmpty()) {
                        yield(pending.toString())
                        pending.setLength(0)
                    }
                    yield(line)
                } else {
                    if (pending.isNotEmpty() && (indent > previousIndent || pending.length >= MAX_SECTION)) {
                        yield(pending.toString())
                        pending.setLength(0)
                    }
                    if (pending.isNotEmpty()) pending.append(' ')
                    pending.append(line.trim())
                }
                previousIndent = indent
            }
            if (pending.isNotEmpty()) yield(pending.toString())
        }

    private fun joinHeadingNumbers(lines: Sequence<String>): Sequence<String> =
        sequence {
            var prefix: String? = null
            for ((index, raw) in lines.withIndex()) {
                val line = if (index == 0) raw.removePrefix("\uFEFF") else raw
                val previous = prefix
                prefix = null
                if (previous != null) {
                    val candidate = "$previous ${line.trim()}"
                    if (line.isNotBlank() && isHeading(candidate)) {
                        yield(candidate)
                        continue
                    }
                    yield(previous)
                }
                if (line.trim().lowercase() in headingPrefixes) prefix = line.trim() else yield(line)
            }
            prefix?.let { yield(it) }
        }

    private class TextChapters(
        private val publication: Publication,
        private var title: String,
    ) {
        private val body = StringBuilder()
        private var firstPage = true
        private var readable = false

        fun append(
            line: String,
            joinWrapped: Boolean,
        ) {
            if (line.isNotBlank()) readable = true
            when {
                isHeading(line) -> {
                    flush()
                    firstPage = true
                    title = line.trim()
                    body.append("<h1>${title.xml()}</h1>")
                }
                line.isBlank() -> if (body.isNotEmpty() && !joinWrapped) body.append("<br/>")
                else -> {
                    if (body.length >= MAX_SECTION) flush()
                    body.append("<p>${line.xml()}</p>")
                }
            }
        }

        private fun flush() {
            if (body.isEmpty()) return
            publication.chapter(title, body.toString(), includeInContents = firstPage)
            body.setLength(0)
            firstPage = false
        }

        fun finish() {
            if (!readable) throw MetadataException("The text file contains no readable text")
            flush()
        }
    }

    private val headingPrefixes = setOf("chapter", "part", "book")

    private fun isHeading(line: String) = line.length <= MAX_HEADING && heading.matches(line.trim())

    private fun readSample(input: InputStream): ByteArray {
        val bytes = ByteArray(SAMPLE_SIZE)
        var length = 0
        while (length < bytes.size) {
            val read = input.read(bytes, length, bytes.size - length)
            if (read < 0) break
            length += read
        }
        return bytes.copyOf(length)
    }

    private fun detectEncoding(
        bytes: ByteArray,
        size: Int,
    ): Charset {
        val detector = UniversalDetector(null)
        detector.handleData(bytes, 0, size)
        detector.dataEnd()
        val detected = detector.detectedCharset
        // A sample can end partway through a valid UTF-8 character.
        val utf8 =
            Charsets.UTF_8.newDecoder().decode(
                ByteBuffer.wrap(bytes, 0, size),
                CharBuffer.allocate(size),
                size < SAMPLE_SIZE,
            )
        if (!utf8.isError && (0 until size).none { bytes[it] == 0.toByte() }) return Charsets.UTF_8
        return detected?.takeIf { Charset.isSupported(it) }?.let(Charset::forName) ?: requestedCharset("windows-1252")
    }

    private const val NUMBERS =
        "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|" +
            "sixteen|seventeen|eighteen|nineteen|twenty"
    private val heading =
        Regex("""(?i)(?:(?:chapter|part|book)\s+(?:\d+|[ivxlcdm]+|$NUMBERS)(?:\s*[:.\-–—]\s*.*)?|prologue|epilogue)""")
    private const val PREVIEW_CHARS = 800
    private const val SAMPLE_SIZE = 64 * 1024
    private const val MAX_HEADING = 120
    private const val MAX_SECTION = 128 * 1024
}

internal fun requestedCharset(name: String): Charset =
    try {
        Charset.forName(name)
    } catch (failure: IllegalArgumentException) {
        throw MetadataException("The $name encoding is unavailable. Choose another in text options.", failure)
    }
