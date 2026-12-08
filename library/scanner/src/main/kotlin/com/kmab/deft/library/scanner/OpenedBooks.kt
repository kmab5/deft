package com.kmab.deft.library.scanner

import com.kmab.deft.core.model.BookFormat

/**
 * Root of book files that another app handed to Deft ("Open with") outside every library folder. It is not a
 * content URI, so it can never equal a selected folder, and no folder edit, removal or walk ever touches it.
 */
const val OPENED_FILES_ROOT = "deft:opened"

/** What the provider reports about a document another app handed to Deft. Nothing is copied. */
data class OpenedDocument(
    val uri: String,
    val name: String?,
    val mimeType: String?,
    val size: Long = -1,
    val lastModified: Long = 0,
)

data class OpenedBookFile(
    val bookId: Long,
    val added: Boolean,
)

sealed interface OpenedBookResult {
    data class Ready(
        val bookId: Long,
    ) : OpenedBookResult

    /** Listed and labelled like a scanned protected book; the reader is not opened. */
    data class Protected(
        val bookId: Long,
    ) : OpenedBookResult

    data object Unsupported : OpenedBookResult

    data class Failed(
        val message: String,
    ) : OpenedBookResult
}

private val formatsByMimeType =
    mapOf(
        "application/epub+zip" to BookFormat.EPUB,
        "application/pdf" to BookFormat.PDF,
        "image/vnd.djvu" to BookFormat.DJVU,
        "image/x-djvu" to BookFormat.DJVU,
        "image/djvu" to BookFormat.DJVU,
        "application/x-cbz" to BookFormat.CBZ,
        "application/vnd.comicbook+zip" to BookFormat.CBZ,
        "application/x-mobipocket-ebook" to BookFormat.MOBI,
        "application/vnd.amazon.ebook" to BookFormat.AZW,
        "application/vnd.amazon.mobi8-ebook" to BookFormat.AZW3,
        "application/x-mobi8-ebook" to BookFormat.AZW3,
        "application/x-fictionbook+xml" to BookFormat.FB2,
        "application/x-fictionbook" to BookFormat.FB2,
        "text/x-fb2+xml" to BookFormat.FB2,
        "text/plain" to BookFormat.TXT,
    )

/**
 * The file name decides, as it does for scanned files. A book MIME type is the fallback; generic types such as
 * application/octet-stream or application/zip identify nothing on their own.
 */
fun openedFormat(
    name: String?,
    mimeType: String?,
): BookFormat? =
    name?.let(BookFormat::fromFileName)
        ?: mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.let(formatsByMimeType::get)

internal fun OpenedDocument.entry(format: BookFormat): DocumentEntry {
    val shown = name?.takeIf { it.isNotBlank() } ?: "book"
    // Converters and filename metadata expect the format's extension.
    val named = if (BookFormat.fromFileName(shown) == format) shown else "$shown.${format.extensions.first()}"
    return DocumentEntry(uri, OPENED_FILES_ROOT, shown, named, size, lastModified)
}
