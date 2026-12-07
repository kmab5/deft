package com.kmab.deft.library.scanner

import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.database.entity.BookFileEntity
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.datastore.ConversionSettingsRepository
import com.kmab.deft.core.model.ContentHash
import com.kmab.deft.core.model.TxtBookConverter
import com.kmab.deft.core.model.TxtOptions
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import javax.inject.Inject

class BookPreparation
    @Inject
    constructor(
        private val registry: MetadataExtractorRegistry,
        private val cache: ConversionCache,
        private val tree: DocumentTree,
        private val settings: ConversionSettingsRepository,
    ) {
        val preparing get() = cache.preparing

        suspend fun acquire(
            book: BookDetails,
            background: Boolean = false,
        ): PreparedBook {
            if (book.book.drmProtected) throw IOException("This book is protected.")
            val converter = registry.converter(book.book.format) ?: throw IOException("Unsupported book format.")
            val hash = ContentHash(book.book.contentHash)
            val options = if (converter is TxtBookConverter) TxtOptions.fromJson(book.book.readerPrefsJson) else null
            val edition = PreparedEdition(hash, converter.version, options?.variant.orEmpty())
            return cache.acquire(
                edition,
                cacheLimit = { cacheLimit(background) },
                background = background,
                verifyCached = { verifyCached(book, hash) },
            ) { output ->
                val source = File.createTempFile("source-", ".part", output.parentFile)
                try {
                    val name =
                        withSource(book) { stream, file ->
                            copyVerified(stream, source, hash)
                            file.displayPath.substringAfterLast('/')
                        }
                    source.inputStream().buffered().use {
                        if (converter is TxtBookConverter && options != null) {
                            converter.convert(it, name, output, options)
                        } else {
                            converter.convert(it, name, output)
                        }
                    }
                } finally {
                    source.delete()
                }
            }
        }

        private suspend fun cacheLimit(background: Boolean): Long {
            val preferences = settings.preferences.first()
            if (background && !preferences.prepareInBackground) throw PreparationSkipped()
            return preferences.limitMiB * BYTES_PER_MIB
        }

        private fun verifyCached(
            book: BookDetails,
            hash: ContentHash,
        ) {
            withSource(book) { stream, file ->
                if (tree.stamp(file.uri)?.matches(file.size, file.lastModified) != true &&
                    ContentHasher().hash(stream) != hash
                ) {
                    throw IOException(CHANGED_SOURCE)
                }
            }
        }

        private fun copyVerified(
            stream: InputStream,
            source: File,
            hash: ContentHash,
        ) {
            val digest = MessageDigest.getInstance("SHA-256")
            val verified = DigestInputStream(stream, digest)
            source.outputStream().use { verified.copyTo(it) }
            if (digest.digest().joinToString("") { "%02x".format(it) } != hash.hex) throw IOException(CHANGED_SOURCE)
        }

        private fun <T> withSource(
            book: BookDetails,
            read: (InputStream, BookFileEntity) -> T,
        ): T {
            var failure: IOException? = null
            for (file in book.files.filterNot { it.missing }) {
                try {
                    return tree.open(file.uri).use { read(it, file) }
                } catch (error: IOException) {
                    failure = error
                } catch (error: SecurityException) {
                    failure = IOException("Permission to read this file was revoked.", error)
                }
            }
            throw failure ?: IOException("This book file is missing. Restore folder access and rescan.")
        }

        private companion object {
            const val CHANGED_SOURCE = "This book file has changed. Rescan its folder."
            const val BYTES_PER_MIB = 1024L * 1024L
        }
    }
