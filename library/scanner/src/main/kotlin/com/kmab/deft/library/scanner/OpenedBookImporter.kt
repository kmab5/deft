package com.kmab.deft.library.scanner

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.datastore.LibrarySettingsRepository
import com.kmab.deft.library.organization.OrganizationRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Read-only provider seam for documents other apps hand to Deft. */
interface OpenedDocuments {
    fun describe(
        uri: String,
        mimeType: String?,
    ): OpenedDocument

    /** Keeps read access across restarts when the sending app allows it. Never fails. */
    fun keepAccess(uri: String)
}

class ContentOpenedDocuments
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : OpenedDocuments {
        private val resolver = context.contentResolver

        override fun describe(
            uri: String,
            mimeType: String?,
        ): OpenedDocument {
            val document = Uri.parse(uri)
            val documentColumns = DocumentsContract.isDocumentUri(context, document)
            val projection =
                if (documentColumns) {
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, LAST_MODIFIED)
                } else {
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                }
            val described =
                try {
                    resolver.query(document, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            OpenedDocument(
                                uri,
                                cursor.text(OpenableColumns.DISPLAY_NAME),
                                null,
                                cursor.number(OpenableColumns.SIZE, -1),
                                cursor.number(LAST_MODIFIED, 0),
                            )
                        } else {
                            null
                        }
                    }
                } catch (_: IllegalArgumentException) {
                    // A provider that rejects the projection can still be read; the name falls back below.
                    null
                }
            return (described ?: OpenedDocument(uri, null, null)).copy(
                name = described?.name ?: document.lastPathSegment,
                mimeType = mimeType ?: resolver.getType(document),
            )
        }

        override fun keepAccess(uri: String) {
            try {
                resolver.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Many apps grant access only while Deft is open. The file then becomes missing, never forgotten.
            }
        }

        private companion object {
            const val LAST_MODIFIED = DocumentsContract.Document.COLUMN_LAST_MODIFIED
        }
    }

/** Adds a book another app handed to Deft as the scanner would, without copying or writing the file. */
@Singleton
class OpenedBookImporter
    @Inject
    constructor(
        private val documents: OpenedDocuments,
        private val scanner: LibraryScanner,
        private val db: AppDatabase,
        private val settings: LibrarySettingsRepository,
        private val organization: OrganizationRepository,
    ) {
        private val mutex = Mutex()

        /** [onDescribed] receives the file's display name before the content is read. */
        suspend fun open(
            uri: String,
            mimeType: String?,
            onDescribed: (String) -> Unit = {},
        ): OpenedBookResult =
            mutex.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        add(uri, mimeType, onDescribed)
                    } catch (_: IOException) {
                        OpenedBookResult.Failed(UNREADABLE)
                    } catch (_: SecurityException) {
                        OpenedBookResult.Failed(NO_ACCESS)
                    } catch (_: IllegalArgumentException) {
                        OpenedBookResult.Failed(UNREADABLE)
                    } catch (_: SQLiteFullException) {
                        OpenedBookResult.Failed(NO_SPACE)
                    } catch (_: SQLiteException) {
                        OpenedBookResult.Failed(NOT_ADDED)
                    }
                }
            }

        private suspend fun add(
            uri: String,
            mimeType: String?,
            onDescribed: (String) -> Unit,
        ): OpenedBookResult {
            val document = documents.describe(uri, mimeType)
            val format = openedFormat(document.name, document.mimeType) ?: return OpenedBookResult.Unsupported
            val entry = document.entry(format)
            onDescribed(entry.displayPath)
            val opened = scanner.addOpened(entry, format)
            // Take the grant only once the location row exists: a scan releases grants no location uses.
            if (db.bookFileDao().findByUri(uri)?.rootUri == OPENED_FILES_ROOT) documents.keepAccess(uri)
            if (opened.added) organizeSeries()
            val book = db.bookDao().getById(opened.bookId) ?: throw IOException("The book was forgotten meanwhile.")
            return if (book.drmProtected) OpenedBookResult.Protected(book.id) else OpenedBookResult.Ready(book.id)
        }

        private suspend fun organizeSeries() {
            if (!settings.settings.first().seriesAutoFill) return
            try {
                organization.autoFill()
            } catch (_: SQLiteException) {
                // The book is in the library; the next scan organizes series again.
            }
        }

        private companion object {
            const val UNREADABLE = "Deft couldn't read this file. Check that it is still available and try again."
            const val NO_ACCESS = "Deft lost permission to read this file. Open it again from its app."
            const val NOT_ADDED = "Deft couldn't add this book to your library. Try again."
            const val NO_SPACE = "There isn't enough storage to add this book. Free up space and try again."
        }
    }

private fun Cursor.text(column: String): String? =
    getColumnIndex(column)
        .takeIf { it >= 0 && !isNull(it) }
        ?.let(::getString)

private fun Cursor.number(
    column: String,
    unknown: Long,
): Long = getColumnIndex(column).let { if (it < 0 || isNull(it)) unknown else getLong(it) }
