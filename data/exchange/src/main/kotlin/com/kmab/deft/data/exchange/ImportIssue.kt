package com.kmab.deft.data.exchange

private const val TITLE_PREVIEW = 120
private const val UNREADABLE = "This entry could not be read."

/** One row, entry, category or annotation set the import left out, with a short reason for the reader. */
internal data class ImportIssue(
    /** Where it sits in the file, such as "row 12", "book 3" or "category". */
    val where: String,
    val title: String?,
    val reason: String,
) {
    val label: String
        get() {
            val name = title?.trim()?.takeIf(String::isNotEmpty)?.take(TITLE_PREVIEW)
            return listOfNotNull(where, name).joinToString(" · ")
        }
}

/** The outcome of one applied import: the books that received reading data and everything that was left out. */
internal data class ImportResult(
    val imported: Int,
    val skipped: List<ImportIssue>,
    val emptyCategories: Int = 0,
) {
    val summary: String
        get() {
            val books = "Imported reading data for ${counted(imported, "book")}."
            val applied =
                if (emptyCategories ==
                    0
                ) {
                    books
                } else {
                    "$books Included ${counted(emptyCategories, "empty category", "empty categories")}."
                }
            if (skipped.isEmpty()) return applied
            return "$applied Skipped ${counted(skipped.size, "item")} that could not be read or applied."
        }
}

internal fun counted(
    count: Int,
    one: String,
    many: String = one + "s",
): String = "$count ${if (count == 1) one else many}"

/** One row or entry is malformed. The rest of the file stays readable and the message is shown to the reader. */
internal class UnreadableEntry(
    reason: String,
    cause: Throwable? = null,
) : IllegalArgumentException(reason, cause)

internal fun unreadable(reason: String): Nothing = throw UnreadableEntry(reason)

internal inline fun requireReadable(
    value: Boolean,
    reason: () -> String,
) {
    if (!value) throw UnreadableEntry(reason())
}

/** Reads one row or entry. A malformed one is passed to [skip] with its reason instead of rejecting the file. */
@Suppress("TooGenericExceptionCaught") // Field decoders, java.time and enum lookups fail with unrelated types.
internal fun <T : Any> readEntry(
    skip: (reason: String) -> Unit,
    read: () -> T,
): T? =
    try {
        read()
    } catch (error: RuntimeException) {
        skip((error as? UnreadableEntry)?.message ?: UNREADABLE)
        null
    }

/** Names the unreadable part of an entry with [reason], unless a more specific reason was already given. */
@Suppress("TooGenericExceptionCaught") // JSON accessors, java.time and enum lookups fail with unrelated types.
internal inline fun <T> readPart(
    reason: String,
    read: () -> T,
): T =
    try {
        read()
    } catch (error: RuntimeException) {
        throw error as? UnreadableEntry ?: UnreadableEntry(reason, error)
    }
