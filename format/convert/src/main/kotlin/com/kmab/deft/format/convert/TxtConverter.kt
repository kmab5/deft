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

object TxtConverter : TxtBookConverter {
    override val version = 2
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
            var title = metadata.title ?: fileName
            val body = StringBuilder()
            var readable = false

            fun flush() {
                if (body.isNotEmpty()) chapter(title, body.toString())
                body.setLength(0)
            }
            val lines = stream.bufferedReader(encoding).lineSequence()
            for (line in paragraphs(lines, options)) {
                if (line.isNotBlank()) readable = true
                if (isHeading(line)) {
                    flush()
                    title = line
                    body.append("<h1>${line.xml()}</h1>")
                } else {
                    if (body.length >= MAX_SECTION) flush()
                    if (line.isEmpty()) {
                        if (!options.joinWrappedLines) body.append("<br/>")
                    } else {
                        body.append("<p>${line.xml()}</p>")
                    }
                }
            }
            if (!readable) throw MetadataException("The text file contains no readable text")
            flush()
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
            for ((index, raw) in lines.withIndex()) {
                val line = if (index == 0) raw.removePrefix("\uFEFF") else raw
                if (!options.joinWrappedLines || line.isBlank() || isHeading(line)) {
                    if (pending.isNotEmpty()) {
                        yield(pending.toString())
                        pending.setLength(0)
                    }
                    yield(line)
                } else {
                    if (pending.length >= MAX_SECTION) {
                        yield(pending.toString())
                        pending.setLength(0)
                    }
                    if (pending.isNotEmpty()) pending.append(' ')
                    pending.append(line.trim())
                }
            }
            if (pending.isNotEmpty()) yield(pending.toString())
        }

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
