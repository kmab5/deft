package com.kmab.deft.data.backup

/** Only verified, previously created documents are eligible. A replaced or edited file loses ownership. */
internal data class OwnedBackup(
    val uri: String,
    val digest: String,
)

internal fun retainBackups(
    created: List<OwnedBackup>,
    keep: Int,
    checksum: (String) -> String?,
    delete: (String) -> Unit,
): List<OwnedBackup> {
    require(keep > 0)
    created.dropLast(keep).forEach { backup ->
        if (checksum(backup.uri) == backup.digest) delete(backup.uri)
    }
    return created.takeLast(keep)
}
