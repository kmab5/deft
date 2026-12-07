package com.kmab.deft.library.scanner

import android.database.SQLException
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.model.ContentHash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The replaceable private files Deft derived from a book: its cover thumbnails and converted editions. */
interface DerivedBookFiles {
    /** Called after [book] has left the database. Never fails: leftovers are only wasted space. */
    suspend fun remove(book: BookEntity)

    object None : DerivedBookFiles {
        override suspend fun remove(book: BookEntity) = Unit
    }
}

/** [covers] and the [cache] directory are app-private. Nothing outside them, and no source book, is touched. */
internal class PrivateDerivedBookFiles(
    private val db: AppDatabase,
    private val covers: File,
    private val cache: ConversionCache,
) : DerivedBookFiles {
    override suspend fun remove(book: BookEntity) {
        // The history is already gone, so finish even if the screen that asked has closed.
        withContext(NonCancellable + Dispatchers.IO) {
            setOfNotNull(book.coverPath, book.coverOverridePath).forEach { path -> bestEffort { removeCover(path) } }
            bestEffort { contentHash(book.contentHash)?.let { cache.forget(it) } }
        }
    }

    private suspend fun removeCover(path: String) {
        val file = File(path)
        val owned = file.canonicalFile.parentFile == covers.canonicalFile
        // Another book or a category may show the same image.
        if (owned && file.isFile && !db.matchingDao().usesCover(path)) file.delete()
    }

    private fun contentHash(value: String): ContentHash? =
        try {
            ContentHash(value)
        } catch (_: IllegalArgumentException) {
            null
        }

    /** Leftover derived files are harmless, so a failed removal never fails the forgetting. */
    private inline fun bestEffort(action: () -> Unit): Boolean =
        try {
            action()
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: SQLException) {
            false
        }
}
