package com.kmab.deft.library.scanner

import com.kmab.deft.core.model.ContentHash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal data class PreparedEdition(
    val hash: ContentHash,
    val converterVersion: Int,
    val variant: String = "",
) {
    // TXT variants come from the finite, validated set of encoding/wrapping options.
    val fileName: String
        get() {
            val suffix = if (variant.isEmpty()) "" else "-$variant"
            return "${hash.hex}-$converterVersion$suffix.epub"
        }
    val locatorVersion: Int
        get() = if (variant.isEmpty()) converterVersion else "$converterVersion:$variant".hashCode().or(Int.MIN_VALUE)
}

class PreparedBook internal constructor(
    val file: File,
    val version: Int,
    private val release: () -> Unit,
) : Closeable {
    private val closed = AtomicBoolean()

    override fun close() {
        if (closed.compareAndSet(false, true)) release()
    }
}

/** Only this process owns this private directory. Publish complete files by same-directory rename. */
@Suppress("TooManyFunctions") // One monitor guards every way a prepared file is published, leased or removed.
class ConversionCache internal constructor(
    private val directory: File,
) {
    private val requests = PreparationRequests()
    internal val preparing get() = requests.preparing
    private val monitor = Any()
    private val leases = mutableMapOf<File, Int>()
    private val cleared = mutableSetOf<File>()
    private var initialized = false
    private var clearGeneration = 0L
    private var trimRevision = 0L
    private var limit = Long.MAX_VALUE
    private var overLimit = false

    internal suspend fun acquire(
        edition: PreparedEdition,
        cacheLimit: suspend () -> Long,
        background: Boolean = false,
        verifyCached: () -> Unit = {},
        write: (File) -> Unit,
    ): PreparedBook {
        val file = File(directory, edition.fileName)
        var lease: PreparedBook? = null
        var delivered = false
        try {
            return withContext(Dispatchers.IO) {
                requests.run(file, background) {
                    val revision = synchronized(monitor) { trimRevision }
                    val limitBytes = cacheLimit()
                    val generation =
                        synchronized(monitor) {
                            initialize()
                            if (revision == trimRevision) limit = limitBytes
                            if (file.isFile) lease = pin(file, edition.locatorVersion, background)
                            if (lease == null) checkSpace(file, background, 1L)
                            clearGeneration
                        }
                    lease?.let { cached ->
                        verifyCached()
                        return@run cached
                    }
                    val part = File.createTempFile("book-", ".part", directory)
                    requests.markPreparing(edition.hash, true)
                    try {
                        write(part)
                        currentCoroutineContext().ensureActive()
                        synchronized(monitor) {
                            checkSpace(file, background, part.length())
                            if (part.length() == 0L || !part.renameTo(file)) {
                                throw IOException("Cannot save prepared book.")
                            }
                            if (generation != clearGeneration) markCleared(file)
                            pin(file, edition.locatorVersion, background).also { lease = it }
                        }
                    } finally {
                        requests.markPreparing(edition.hash, false)
                        part.delete()
                    }
                }
            }.also { delivered = true }
        } finally {
            // Includes verification failures and cancellation during dispatch back to the caller.
            if (!delivered) lease?.close()
        }
    }

    suspend fun sizeBytes(): Long =
        withContext(Dispatchers.IO) {
            synchronized(monitor) {
                initialize()
                directory.preparedFiles().sumOf(File::length)
            }
        }

    suspend fun reclaimableBytes(): Long =
        withContext(Dispatchers.IO) {
            synchronized(monitor) {
                initialize()
                directory.preparedFiles().filterNot(leases::containsKey).sumOf(File::length)
            }
        }

    suspend fun clear() =
        withContext(Dispatchers.IO) {
            synchronized(monitor) {
                initialize()
                clearGeneration++
                directory.preparedFiles().forEach {
                    if (it in leases || !it.delete()) markCleared(it)
                }
            }
        }

    /** Drops every prepared edition of one book; an edition a reader still holds goes when its lease closes. */
    internal suspend fun forget(hash: ContentHash) =
        withContext(Dispatchers.IO) {
            synchronized(monitor) {
                initialize()
                // A conversion still being written for this book must not be published as a keeper.
                if (hash.hex in requests.preparing.value) clearGeneration++
                directory.preparedFiles().filter { it.name.startsWith("${hash.hex}-") }.forEach {
                    if (it in leases || !it.delete()) markCleared(it)
                }
            }
        }

    suspend fun trim(limitBytes: Long) =
        withContext(Dispatchers.IO) {
            synchronized(monitor) {
                initialize()
                trimRevision++
                limit = limitBytes
                evict()
            }
        }

    private fun initialize() {
        if (initialized) return
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create conversion cache.")
        directory.listFiles()?.filter(File::isFile)?.forEach { entry ->
            when (entry.extension) {
                "epub" -> Unit
                "cleared" -> {
                    val book = File(directory, entry.nameWithoutExtension)
                    if (!book.exists() || book.delete()) entry.delete()
                }
                else -> entry.delete()
            }
        }
        initialized = true
    }

    private fun markCleared(file: File) {
        File(directory, "${file.name}.cleared").createNewFile()
        cleared.add(file)
    }

    private fun checkSpace(
        file: File,
        background: Boolean,
        newBytes: Long,
    ) {
        if (!background || requests.hasForeground(file)) return
        if (newBytes > limit - directory.preparedFiles().sumOf(File::length)) {
            throw PreparationSkipped()
        }
    }

    private fun pin(
        file: File,
        version: Int,
        background: Boolean,
    ): PreparedBook {
        leases[file] = leases.getOrDefault(file, 0) + 1
        file.setLastModified(System.currentTimeMillis())
        if (!background || requests.hasForeground(file)) evict()
        return PreparedBook(file, version) {
            synchronized(monitor) {
                val count = leases.getValue(file) - 1
                if (count == 0) {
                    leases.remove(file)
                    if (cleared.remove(file) && file.delete()) {
                        File(directory, "${file.name}.cleared").delete()
                    }
                    if (overLimit) evict()
                } else {
                    leases[file] = count
                }
            }
        }
    }

    private fun evict() {
        val files = directory.preparedFiles()
        var total = files.sumOf(File::length)
        if (total > limit) {
            for (file in files.filterNot { it in leases || requests.hasForeground(it) }.sortedBy(File::lastModified)) {
                val size = file.length()
                if (file.delete()) total -= size
                if (total <= limit) break
            }
        }
        overLimit = total > limit
    }
}

/** Background work may resume on demand if preferences or available space change. */
internal class PreparationSkipped : IOException()

private fun File.preparedFiles() = listFiles()?.filter { it.extension == "epub" && it.isFile }.orEmpty()
