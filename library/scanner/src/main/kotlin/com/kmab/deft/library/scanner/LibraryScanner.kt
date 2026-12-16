package com.kmab.deft.library.scanner

import androidx.room.withTransaction
import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.common.TimeSource
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.BookFileEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ContentHash
import com.kmab.deft.core.model.TxtOptions
import com.kmab.deft.core.model.sortTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** Serializes scans on this instance. Files are only ever opened for reading. */
@Suppress("LongParameterList") // Read-only scan inputs and the post-index preparation callback.
class LibraryScanner(
    private val tree: DocumentTree,
    private val hasher: ContentHasher,
    private val registry: MetadataExtractorRegistry,
    private val coverStore: CoverStore,
    private val db: AppDatabase,
    private val time: TimeSource,
    private val enqueuePreparation: suspend (Long) -> Unit = {},
    private val txtDefaults: suspend () -> TxtOptions = { TxtOptions() },
) {
    private val mutex = Mutex()
    private val files get() = db.bookFileDao()
    private val books get() = db.bookDao()

    suspend fun scan(
        roots: List<String>,
        formats: Set<BookFormat>,
        removedRoots: List<String> = emptyList(),
        onProgress: suspend (ScanProgress) -> Unit = {},
        shouldYield: () -> Boolean = { false },
    ): ScanReport =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val selected = roots.distinct()
                val accessible = selected.filter { isAccessible(it) }
                validateRoots(accessible)
                val session =
                    ScanSession(
                        files.getAll(),
                        formats,
                        selected - accessible.toSet(),
                        onProgress,
                        shouldYield,
                        missingMetadata(),
                        txtDefaults(),
                    )
                try {
                    accessible.forEach { session.scanRoot(it) }
                } catch (_: ScanBudgetReached) {
                    session.needsContinuation = true
                }
                session.finish(removedRoots.distinct().filterNot { it in selected })
            }
        }

    /**
     * Adds a file another app handed to Deft, matched by content exactly like a scanned file. It may run beside a
     * scan: both look the content hash up again inside their write transactions, so neither creates a second book.
     * A known book gains this location only when none of its present locations can be read.
     */
    suspend fun addOpened(
        entry: DocumentEntry,
        format: BookFormat,
    ): OpenedBookFile =
        withContext(Dispatchers.IO) {
            val hash = tree.open(entry.uri).use(hasher::hash)
            currentCoroutineContext().ensureActive()
            val existing = files.findByUri(entry.uri)
            // The same document may already be listed under a library folder; keep it there.
            val located =
                existing
                    ?.takeIf { it.rootUri != OPENED_FILES_ROOT }
                    ?.let { entry.copy(rootUri = it.rootUri, displayPath = it.displayPath) }
                    ?: entry
            val known = books.findByHash(hash.hex)
            if (known != null && attachOpened(known, located)) {
                OpenedBookFile(known.id, added = false)
            } else {
                val session =
                    ScanSession(emptyList(), setOf(format), emptyList(), {}, { false }, mutableSetOf(), txtDefaults())
                val id = session.extractBook(located, format, hash, files.findByUri(entry.uri))
                OpenedBookFile(id, added = id != known?.id)
            }
        }

    /** False when [known] was forgotten meanwhile, so the caller adds the file as a new book. */
    private suspend fun attachOpened(
        known: BookEntity,
        entry: DocumentEntry,
    ): Boolean {
        val available =
            files
                .getForBook(known.id)
                .filter { !it.missing && it.uri != entry.uri }
                .any { tree.isReadable(it.uri) }
        val attached =
            db.withTransaction {
                val present = books.getById(known.id) != null
                val same = files.findByUri(entry.uri)
                if (present && (!available || same?.bookId == known.id)) saveFile(same, entry, known.id)
                present
            }
        if (attached && !available) queueIfConvertible(known)
        return attached
    }

    /**
     * Re-checks files opened from other apps where a scan re-checks its folders: an unreadable one becomes missing.
     * Once its book can be read from a library folder, the opened location is redundant and is dropped.
     */
    private suspend fun refreshOpenedFiles(refresh: suspend (BookFileEntity) -> Unit) {
        for (file in files.getForRoot(OPENED_FILES_ROOT)) {
            currentCoroutineContext().ensureActive()
            val inLibrary =
                files
                    .getForBook(file.bookId)
                    .filter { it.rootUri != OPENED_FILES_ROOT && !it.missing }
                    .any { tree.isReadable(it.uri) }
            if (inLibrary) {
                files.deleteById(file.id)
            } else {
                val readable = tree.isReadable(file.uri)
                if (readable == file.missing) files.setMissing(file.id, missing = !readable)
                if (readable) refresh(file)
            }
        }
    }

    private suspend fun missingMetadata(): MutableSet<Long> =
        books.fixedBooksWithoutMetadata().toMutableSet().apply {
            addAll(books.booksMissingFileCredits())
            addAll(db.metadataDao().pendingEpubCredits())
            for (converter in registry.converters) {
                addAll(books.booksNeedingConverterMetadata(converter.formats, converter.version))
            }
        }

    private suspend fun queueIfConvertible(book: BookEntity) {
        if (book.converterMetadataVersion != null && !book.drmProtected && book.metadataError == null) {
            enqueuePreparation(book.id)
        }
    }

    private suspend fun isAccessible(root: String): Boolean =
        try {
            tree.isAccessible(root)
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }

    private suspend fun validateRoots(roots: List<String>) {
        // Provider relationship failures propagate before any database writes.
        for ((index, root) in roots.withIndex()) {
            for (other in roots.drop(index + 1)) {
                require(!tree.isChild(root, other) && !tree.isChild(other, root)) {
                    "Subfolders are already included; select non-overlapping folders"
                }
            }
        }
    }

    private inner class ScanSession(
        before: List<BookFileEntity>,
        private val formats: Set<BookFormat>,
        unavailableRoots: List<String>,
        private val onProgress: suspend (ScanProgress) -> Unit,
        private val shouldYield: () -> Boolean,
        private val needsMetadata: MutableSet<Long>,
        private val txtStart: TxtOptions,
    ) {
        private val existingFiles = before.associateBy { it.uri }
        private val indexedBooks = before.mapTo(mutableSetOf()) { it.bookId }
        private val presentBefore = before.filterNot { it.missing }.groupBy { it.bookId }
        private val candidates = mutableMapOf<Long, Int>()
        private val created = mutableSetOf<Long>()
        private var added = 0
        private var updated = 0
        private var unchanged = 0
        private var errors = 0
        private val unavailable = unavailableRoots.toMutableList()
        private val incomplete = mutableListOf<String>()
        private val details = linkedSetOf<String>()
        private val observedBooks = mutableSetOf<Long>()
        private val namedDetails = ScanDetailRecorder()
        private val candidateEntries = mutableMapOf<Long, MutableList<DocumentEntry>>()
        private var processed = 0
        private var skipped = 0
        private var duplicates = 0
        private var fallbacks = 0
        private var failed = 0
        var needsContinuation = false

        private fun recordError(
            path: String,
            reason: String,
        ) {
            errors++
            if (details.size < MAX_ERROR_DETAILS) {
                details += "${path.take(MAX_ERROR_PATH_CHARS)}: ${reason.take(MAX_ERROR_REASON_CHARS)}"
            }
        }

        suspend fun scanRoot(root: String) {
            currentCoroutineContext().ensureActive()
            if (!isAccessible(root)) {
                unavailable += root
                return
            }
            val exclusions =
                db
                    .libraryFolderDao()
                    .observeExclusions(root)
                    .first()
                    .map { it.documentId }
                    .toSet()
            val seen = mutableSetOf<String>()
            val enumerated = mutableSetOf<String>()
            var complete = true
            try {
                tree.walk(root, exclusions).collect { entry ->
                    if (shouldYield()) throw ScanBudgetReached()
                    require(entry.rootUri == root) { "Document entry belongs to another root" }
                    if (!enumerated.add(entry.uri)) return@collect
                    val format = BookFormat.fromFileName(entry.name)
                    if (format != null && format in formats) {
                        if (scanEntry(entry, format)) seen += entry.uri
                        processed++
                    } else {
                        skipped++
                        val reason =
                            if (format ==
                                null
                            ) {
                                "Unsupported file type"
                            } else {
                                "${format.name} is disabled in library settings"
                            }
                        namedDetails.file(entry, ScanDetailOutcome.SKIPPED, reason)
                    }
                    onProgress(ScanProgress(processed, skipped, namedDetails.drain(), snapshotReport()))
                }
            } catch (_: IOException) {
                recordError("Library folder", "Folder listing incomplete. Check access and rescan.")
                incomplete += root
                complete = false
            } catch (_: SecurityException) {
                recordError("Library folder", "Folder access was revoked. Select the folder again.")
                incomplete += root
                complete = false
            }
            currentCoroutineContext().ensureActive()
            val missingFiles = existingFiles.values.any { it.rootUri == root && !it.missing && it.uri !in seen }
            if (complete && missingFiles) {
                files.markMissingUnderRootsExcept(listOf(root), seen)
            }
        }

        private suspend fun scanEntry(
            entry: DocumentEntry,
            format: BookFormat,
        ): Boolean {
            currentCoroutineContext().ensureActive()
            val existing = existingFiles[entry.uri]
            val refresh = existing?.bookId in needsMetadata && registry.supports(format)
            if (existing != null && !refresh && fingerprintMatches(existing, entry)) {
                useUnchanged(existing, entry)
                if (existing.missing && registry.converter(format) != null) {
                    books.getById(existing.bookId)?.let { queueIfConvertible(it) }
                }
                return true
            }
            return try {
                indexFile(entry, format, existing)
                true
            } catch (_: IOException) {
                failed++
                recordError(entry.displayPath, "File could not be read. Check access and rescan.")
                namedDetails.file(entry, ScanDetailOutcome.ERROR, "File could not be read. Check access and rescan.")
                existing?.missing == false
            } catch (_: SecurityException) {
                failed++
                recordError(entry.displayPath, "Permission to read this file was revoked.")
                namedDetails.file(entry, ScanDetailOutcome.ERROR, "Permission to read this file was revoked.")
                existing?.missing == false
            }
        }

        private suspend fun useUnchanged(
            existing: BookFileEntity,
            entry: DocumentEntry,
        ) {
            if (existing.missing || existing.rootUri != entry.rootUri || existing.displayPath != entry.displayPath) {
                db.withTransaction { saveFile(existing, entry, existing.bookId) }
            }
            if (existing.missing) candidates.merge(existing.bookId, 1, Int::plus) else unchanged++
            val duplicate = !observedBooks.add(existing.bookId)
            if (duplicate) duplicates++
            val outcome =
                when {
                    existing.missing -> ScanDetailOutcome.RESTORED
                    duplicate -> ScanDetailOutcome.DUPLICATE
                    else -> ScanDetailOutcome.UNCHANGED
                }
            val reason =
                when (outcome) {
                    ScanDetailOutcome.RESTORED -> "Existing book restored with its history"
                    ScanDetailOutcome.DUPLICATE -> "Same content as another book file"
                    else -> "Already indexed; content unchanged"
                }
            namedDetails.file(entry, outcome, reason)
        }

        private suspend fun indexFile(
            entry: DocumentEntry,
            format: BookFormat,
            existing: BookFileEntity?,
        ) {
            val hash = tree.open(entry.uri).use(hasher::hash)
            currentCoroutineContext().ensureActive()
            val known = books.findByHash(hash.hex)
            val bookId =
                if (known == null) {
                    extractBook(entry, format, hash, existing)
                } else {
                    if (known.id !in indexedBooks || known.hasStaleMetadata(format, needsMetadata, registry)) {
                        extractBook(entry, format, hash, existing, known.id)
                        needsMetadata.remove(known.id)
                    } else {
                        db.withTransaction { saveFile(existing, entry, known.id) }
                        if (presentBefore[known.id].isNullOrEmpty() && known.id !in created) queueIfConvertible(known)
                    }
                    known.id
                }
            indexedBooks += bookId
            when {
                existing != null -> updated++
                known == null && bookId in created -> added++
                bookId in created -> unchanged++
                else -> candidates.merge(bookId, 1, Int::plus)
            }
            if (!observedBooks.add(bookId)) duplicates++
            namedDetails.indexed(entry, changed = existing != null, newBook = known == null)
            if (known != null && existing == null) candidateEntries.getOrPut(bookId) { mutableListOf() }.add(entry)
        }

        suspend fun extractBook(
            entry: DocumentEntry,
            format: BookFormat,
            hash: ContentHash,
            existing: BookFileEntity?,
            previousId: Long? = null,
        ): Long {
            val (metadata, metadataError) = tree.open(entry.uri).use { registry.extract(format, it, entry.name) }
            if (metadataError != null) {
                fallbacks++
                recordError(entry.displayPath, "Using filename details: $metadataError")
                namedDetails.file(entry, ScanDetailOutcome.FALLBACK, "Using filename details: $metadataError")
            }
            val cover =
                try {
                    metadata.coverImage?.let { coverStore.save(hash, it) }
                } catch (_: IOException) {
                    recordError(entry.displayPath, "Cover could not be saved; book is included.")
                    namedDetails.file(entry, ScanDetailOutcome.ERROR, "Cover could not be saved; book is included.")
                    null
                }
            val title = metadata.title ?: entry.name
            val entity =
                BookEntity(
                    contentHash = hash.hex,
                    format = format,
                    title = title,
                    sortTitle = sortTitle(title),
                    language = metadata.language,
                    publisher = metadata.publisher,
                    publishedDate = metadata.publishedDate,
                    description = metadata.description,
                    isbn10 = metadata.isbn10,
                    isbn13 = metadata.isbn13,
                    pageCount = metadata.pageCount,
                    coverPath = cover,
                    extractedSeriesName = metadata.seriesName,
                    extractedSeriesIndex = metadata.seriesIndex,
                    drmProtected = metadata.drmProtected,
                    metadataError = metadataError,
                    converterMetadataVersion = registry.converter(format)?.version,
                    addedAt = time.now(),
                    readerPrefsJson = if (format == BookFormat.TXT) txtStart.toJson(null) else null,
                )
            val (id, inserted) =
                db.withTransaction {
                    // A profile import can commit while SAF metadata is being read outside the transaction.
                    val previous = previousId ?: books.findByHash(hash.hex)?.id
                    val id =
                        if (previous == null) {
                            books.insert(entity)
                        } else {
                            updateExtracted(previous, entity)
                            previous
                        }
                    if (previous == null || metadataError == null) db.authorDao().setBookAuthors(id, metadata.authors)
                    if (format == BookFormat.EPUB && metadataError == null) {
                        db.metadataDao().indexEpubCredits(id, metadata.contributors)
                    }
                    saveFile(existing, entry, id)
                    id to (previous == null)
                }
            if (inserted) created += id
            queueIfConvertible(entity.copy(id = id))
            return id
        }

        private suspend fun updateExtracted(
            previousId: Long,
            entity: BookEntity,
        ) {
            val previous = requireNotNull(books.getById(previousId))
            if (entity.format == BookFormat.EPUB && !previous.epubCreditsIndexed && entity.metadataError != null) {
                books.update(previous.copy(metadataError = entity.metadataError))
                return
            }
            books.update(
                previous.copy(
                    format = entity.format,
                    title = entity.title,
                    sortTitle = sortTitle(previous.titleOverride ?: entity.title),
                    language = entity.language,
                    publisher = entity.publisher,
                    publishedDate = entity.publishedDate,
                    description = entity.description,
                    isbn10 = entity.isbn10,
                    isbn13 = entity.isbn13,
                    pageCount = entity.pageCount,
                    coverPath = entity.coverPath ?: previous.coverPath,
                    extractedSeriesName = entity.extractedSeriesName,
                    extractedSeriesIndex = entity.extractedSeriesIndex,
                    drmProtected = entity.drmProtected,
                    metadataError = entity.metadataError,
                    converterMetadataVersion = entity.converterMetadataVersion,
                    readerPrefsJson = previous.readerPrefsJson ?: entity.readerPrefsJson,
                ),
            )
        }

        private suspend fun refreshOpenedEpub(file: BookFileEntity) {
            val book = books.getById(file.bookId) ?: return
            if (book.format != BookFormat.EPUB || book.epubCreditsIndexed || !registry.supports(book.format)) return
            val entry =
                DocumentEntry(
                    file.uri,
                    file.rootUri,
                    file.displayPath,
                    file.displayPath.substringAfterLast('/'),
                    file.size,
                    file.lastModified,
                )
            scanEntry(entry, book.format)
        }

        suspend fun finish(removedRoots: List<String>): ScanReport {
            currentCoroutineContext().ensureActive()
            if (!needsContinuation) {
                refreshOpenedFiles { file ->
                    if (file.bookId in needsMetadata && BookFormat.EPUB in formats) refreshOpenedEpub(file)
                }
                db.withTransaction {
                    removedRoots.forEach { files.markMissingForRoot(it) }
                    files.pruneMissingWherePresentCopyExists()
                }
            }
            val after = files.getAll().filterNot { it.missing }.groupBy { it.bookId }
            var reattached = 0
            for ((id, count) in candidates) {
                val oldUris = presentBefore[id].orEmpty().map { it.uri }.toSet()
                val movedOrRestored = after[id].orEmpty().none { it.uri in oldUris }
                if (movedOrRestored) {
                    reattached++
                    unchanged += count - 1
                    candidateEntries[id].orEmpty().forEach {
                        namedDetails.file(it, ScanDetailOutcome.RESTORED, "Existing book restored with its history")
                    }
                } else {
                    unchanged += count
                }
            }
            val folderNames = db.libraryFolderDao().getAll().associate { it.treeUri to it.displayName }
            (unavailable + incomplete).distinct().forEach { root ->
                val reason =
                    if (root in
                        unavailable
                    ) {
                        "Folder unavailable. Grant access again."
                    } else {
                        "Folder listing incomplete; unseen books kept present."
                    }
                namedDetails.folder(root, folderNames[root] ?: "Library folder", reason)
            }
            val report = snapshotReport(reattached, presentBefore.keys.count { it !in after }, complete = true)
            onProgress(ScanProgress(processed, skipped, namedDetails.drain(), report))
            return report
        }

        private fun snapshotReport(
            reattached: Int = 0,
            markedMissing: Int = 0,
            complete: Boolean = false,
        ) = ScanReport(
            added,
            updated,
            unchanged,
            reattached,
            markedMissing,
            errors,
            unavailable,
            processed,
            skipped,
            duplicates,
            fallbacks,
            failed,
            incomplete,
            details.toList(),
            needsContinuation,
            scanDetails = if (complete) namedDetails.snapshot() else ScanDetails(),
            interrupted = !complete,
        )
    }

    private class ScanBudgetReached : RuntimeException()

    private companion object {
        const val MAX_ERROR_DETAILS = 8
        const val MAX_ERROR_PATH_CHARS = 120
        const val MAX_ERROR_REASON_CHARS = 160
    }

    private fun fingerprintMatches(
        file: BookFileEntity,
        entry: DocumentEntry,
    ): Boolean = DocumentStamp(entry.size, entry.lastModified).matches(file.size, file.lastModified)

    private suspend fun saveFile(
        existing: BookFileEntity?,
        entry: DocumentEntry,
        bookId: Long,
    ) {
        val file =
            BookFileEntity(
                id = existing?.id ?: 0,
                bookId = bookId,
                rootUri = entry.rootUri,
                uri = entry.uri,
                displayPath = entry.displayPath,
                size = entry.size,
                lastModified = entry.lastModified,
                missing = false,
                lastSeenAt = time.now(),
            )
        if (existing == null) files.insert(file) else files.update(file)
    }
}

private fun BookEntity.hasStaleMetadata(
    detected: BookFormat,
    stale: Set<Long>,
    extractors: MetadataExtractorRegistry,
): Boolean = id in stale && format == detected && extractors.supports(detected)
