package com.kmab.deft.library.scanner

import kotlinx.coroutines.flow.Flow
import java.io.IOException
import java.io.InputStream

data class DocumentEntry(
    val uri: String,
    val rootUri: String,
    val displayPath: String,
    val name: String,
    val size: Long,
    val lastModified: Long,
)

data class DocumentStamp(
    val size: Long,
    val lastModified: Long,
) {
    fun matches(
        size: Long,
        lastModified: Long,
    ): Boolean = size >= 0 && lastModified > 0 && this.size == size && this.lastModified == lastModified
}

/** Read-only provider seam. Walk emits files lazily and throws if enumeration is incomplete.
 * Exclusions are provider document IDs; adapters resolve ancestry, never URI prefixes.
 */
interface DocumentTree {
    suspend fun isAccessible(rootUri: String): Boolean

    /** True for the same provider document or its descendant. Throw when ancestry cannot be resolved. */
    suspend fun isChild(
        parentRootUri: String,
        childRootUri: String,
    ): Boolean

    fun walk(
        rootUri: String,
        excludedDocumentIds: Set<String>,
    ): Flow<DocumentEntry>

    /** Null means the provider cannot report a reliable fingerprint. */
    fun stamp(uri: String): DocumentStamp? = null

    fun open(uri: String): InputStream

    /** False when the document is gone or Deft no longer holds read access to it. Nothing is read. */
    fun isReadable(uri: String): Boolean =
        try {
            open(uri).close()
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            // Some providers reject a document ID they no longer know.
            false
        }
}
