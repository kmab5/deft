@file:Suppress("MagicNumber") // PalmDOC byte offsets and EXTH identifiers are defined by the file format.

package com.kmab.deft.format.mobi

import com.kmab.deft.core.model.ExtractedMetadata
import com.kmab.deft.core.model.MetadataException
import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset

private const val MAX_HEADER = 4 * 1024 * 1024
private const val MAX_COVER = 16 * 1024 * 1024

/** Palm database offsets are absolute, unsigned, big-endian. Skip text records during a scan. */
internal fun mobiMetadata(input: InputStream): ExtractedMetadata {
    val source = DataInputStream(input.buffered())
    val magic = ByteArray(4).also(source::readFully)
    if (magic.toString(Charsets.ISO_8859_1) in setOf("CONT", "êDRM", "à\u0001\u0000ê")) {
        return ExtractedMetadata.EMPTY.copy(drmProtected = true)
    }
    val header = ByteArray(78)
    magic.copyInto(header)
    source.readFully(header, 4, 74)
    val signature = header.toString(Charsets.ISO_8859_1).substring(60, 68)
    if (signature !in setOf("BOOKMOBI", "TEXtREAd")) throw MetadataException("Unrecognized Kindle container.")
    val title =
        header
            .copyOfRange(0, 32)
            .toString(Charset.forName("windows-1252"))
            .substringBefore('\u0000')
            .trim()
    return PalmRecords(source, header).metadata(title.ifBlank { null })
}

private class PalmRecords(
    private val source: DataInputStream,
    header: ByteArray,
) {
    val count = ByteBuffer.wrap(header).getShort(76).toInt() and 0xffff

    private val offsets =
        LongArray(count) {
            val offset = source.readInt().toLong() and 0xffffffffL
            source.readInt()
            offset
        }
    private var position = 78L + count * 8L

    @Suppress("ReturnCount") // Skip inaccessible or oversized optional cover records.
    fun record(
        index: Int,
        limit: Int,
    ): ByteArray? {
        if (index !in offsets.indices || offsets[index] < position) return null
        val length = if (index == offsets.lastIndex) null else offsets[index + 1] - offsets[index]
        if (length != null && length !in 0L..limit.toLong()) return null
        while (position < offsets[index]) {
            val skipped = source.skip(offsets[index] - position)
            if (skipped > 0) {
                position += skipped
            } else {
                source.readByte()
                position++
            }
        }
        val bytes =
            if (length != null) {
                ByteArray(length.toInt()).also(source::readFully)
            } else {
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
                while (buffer.size() <= limit) {
                    val n = source.read(chunk, 0, minOf(chunk.size, limit + 1 - buffer.size()))
                    if (n < 0) break
                    buffer.write(chunk, 0, n)
                }
                if (buffer.size() > limit) return null
                buffer.toByteArray()
            }
        position += bytes.size
        return bytes
    }

    private fun readHeader(index: Int) =
        PalmHeader(record(index, MAX_HEADER) ?: throw MetadataException("Invalid Kindle header."))

    private fun hasBoundary(index: Int): Boolean {
        val marker = record(index, MAX_HEADER) ?: return false
        return marker.size >= 8 && marker.copyOfRange(0, 8).decodeToString() == "BOUNDARY"
    }

    fun metadata(fallbackTitle: String?): ExtractedMetadata {
        val primary = readHeader(0)
        val secondaryIndex = primary.number(121)?.takeIf { it in 2 until count }
        val primaryCover = primary.coverIndex()
        // Hybrid editions normally share the KF7 resource table, before the KF8 header.
        val earlyCover =
            primaryCover?.takeIf { secondaryIndex != null && it < secondaryIndex }?.let {
                record(
                    it,
                    MAX_COVER,
                )
            }
        // Standalone AZW3 files can retain EXTH 121 from the compound edition they came from.
        // Only a BOUNDARY record immediately before the declared header identifies a genuine second edition.
        val secondary = secondaryIndex?.takeIf { hasBoundary(it - 1) }?.let(::readHeader)
        val preferred = secondary ?: primary
        val cover =
            earlyCover ?: (preferred.coverIndex(primary.imageIndex) ?: primaryCover)?.let { record(it, MAX_COVER) }

        return extracted(primary, preferred, cover, fallbackTitle)
    }
}

private fun extracted(
    primary: PalmHeader,
    preferred: PalmHeader,
    cover: ByteArray?,
    fallbackTitle: String?,
): ExtractedMetadata {
    fun text(tag: Int) = preferred.strings(tag).firstOrNull() ?: primary.strings(tag).firstOrNull()
    val isbn = text(104)?.replace(Regex("[-\\s]"), "")
    return ExtractedMetadata.EMPTY.copy(
        title = text(503) ?: preferred.fullTitle ?: primary.fullTitle ?: fallbackTitle,
        authors = preferred.strings(100).ifEmpty { primary.strings(100) },
        language = text(524) ?: preferred.locale?.let(MobiNative::language),
        publisher = text(101),
        publishedDate = text(106),
        description = text(103),
        isbn10 = isbn?.takeIf { it.length == 10 },
        isbn13 = isbn?.takeIf { it.length == 13 },
        coverImage = cover,
        drmProtected = primary.protected || preferred.protected,
    )
}

private class PalmHeader(
    private val bytes: ByteArray,
) {
    private val data = ByteBuffer.wrap(bytes)
    private val tags = mutableMapOf<Int, MutableList<ByteArray>>()

    private fun int(at: Int) = if (at in 0..(bytes.size - 4)) data.getInt(at) else -1

    private val hasMobi = int(16) == 0x4d4f4249
    private val encoding = if (int(28) == 65001) Charsets.UTF_8 else Charset.forName("windows-1252")
    val protected: Boolean
    val locale = int(92).takeIf { hasMobi && it > 0 }
    val imageIndex = int(108).takeIf { hasMobi && it >= 0 }
    val fullTitle: String?

    init {
        if (bytes.size < 16) throw MetadataException("Truncated PalmDOC header.")
        protected = data.getShort(12).toInt() != 0
        val start = int(84)
        val size = int(88)
        fullTitle =
            if (hasMobi && size > 0 && start in 0..(bytes.size - size)) {
                decode(bytes.copyOfRange(start, start + size))
            } else {
                null
            }
        val mobiSize = int(20)
        if (hasMobi && mobiSize in 0..(bytes.size - 28)) {
            val exth = 16 + mobiSize
            if (int(exth) == 0x45585448) readExth(exth)
        }
    }

    @Suppress("ReturnCount") // Recovery stops at the first incomplete EXTH record.
    private fun readExth(start: Int) {
        val size = int(start + 4)
        if (size !in 12..(bytes.size - start)) return
        val end = start + size
        var pos = start + 12
        val count = int(start + 8)
        repeat(count.coerceAtLeast(0)) {
            if (pos > end - 8) return
            val length = int(pos + 4)
            if (length !in 8..(end - pos)) return
            tags.getOrPut(int(pos)) { mutableListOf() }.add(bytes.copyOfRange(pos + 8, pos + length))
            pos += length
        }
    }

    private fun decode(value: ByteArray) =
        value.toString(encoding).trim('\u0000', ' ', '\n', '\r', '\t').ifBlank { null }

    fun strings(tag: Int) = tags[tag].orEmpty().mapNotNull(::decode)

    fun number(tag: Int) = tags[tag]?.firstOrNull()?.takeIf { it.size == 4 }?.let { ByteBuffer.wrap(it).int }

    fun coverIndex(base: Int? = imageIndex): Int? = base?.let { first -> number(201)?.takeIf { it >= 0 }?.plus(first) }
}
