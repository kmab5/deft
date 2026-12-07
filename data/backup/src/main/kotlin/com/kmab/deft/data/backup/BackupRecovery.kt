package com.kmab.deft.data.backup

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal val assetDirectories = listOf("covers", "category-covers", "reader-fonts")
internal const val DEFERRED_FOLDERS = "restore-folders.json"

internal fun File.atomicMove(to: File) {
    to.parentFile?.mkdirs()
    Files.move(toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
}

object BackupRecovery {
    internal fun failureNotice(context: Context) = File(context.noBackupFilesDir, "restore-message.txt")

    internal fun pending(context: Context) = File(context.noBackupFilesDir, "pending-restore")

    /** Called before providers, workers, Room or DataStore open any live file. */
    fun applyPending(context: Context) {
        val pending = pending(context)
        File(pending.parentFile, "finished-restore").deleteRecursively()
        val rollback = File(pending.parentFile, "abandoned-restore")
        // A preview survives rotation in the same process. A fresh process cannot confirm it.
        pending.parentFile?.listFiles { file -> file.name.startsWith("restore-preview-") }?.forEach {
            it.deleteRecursively()
        }
        if (!pending.isDirectory && !rollback.isDirectory) return
        val db = context.getDatabasePath("deft.db")
        val files = context.filesDir
        val targets = assetDirectories.associateWith { File(files, it) }.toMutableMap()
        targets["deft.db"] = db
        listOf("-wal", "-shm", "-journal").forEach { targets["deft.db$it"] = File(db.path + it) }
        targets[WEEKLY_RETENTION] = File(files, WEEKLY_RETENTION)
        targets["settings.pb"] = File(files, "datastore/library.preferences_pb")
        targets[DEFERRED_FOLDERS] = File(files, DEFERRED_FOLDERS)
        targets[FOLDER_PROMPT] = File(files, FOLDER_PROMPT)
        targets["converted-books"] = File(context.noBackupFilesDir, "converted-books")
        targets["scan-reports"] = File(files, "scan-reports")
        targets["scan-continuation.xml"] = File(context.applicationInfo.dataDir, "shared_prefs/scan-continuation.xml")
        if (rollback.isDirectory) {
            restorePrevious(rollback, targets)
            failureNotice(context).writeText("Restore was interrupted. Your previous library is available.")
        } else {
            try {
                restoreSwitch(pending, targets)
                failureNotice(context).delete()
            } catch (_: java.io.IOException) {
                pending.atomicMove(rollback)
                restorePrevious(rollback, targets)
                failureNotice(context).writeText("Restore failed. Your previous library is available.")
            }
        }
    }
}

/** Old-file/absence markers distinguish an installed replacement from an untouched original. */
internal fun restoreSwitch(
    pending: File,
    targets: Map<String, File>,
) {
    val previous = File(pending, "old").apply { mkdirs() }
    val absent = File(pending, "absent").apply { mkdirs() }
    for ((name, live) in targets) {
        val old = File(previous, name)
        val missing = File(absent, name)
        if (!old.exists() && !missing.exists()) {
            if (live.exists()) live.atomicMove(old) else missing.createNewFile()
        }
        val next = File(File(pending, "new"), name)
        if (next.exists()) next.atomicMove(live)
    }
    // Retire the entire journal before deleting any marker.
    val retired = File(pending.parentFile, "finished-restore")
    retired.deleteRecursively()
    pending.atomicMove(retired)
    retired.deleteRecursively()
}

/** If installing a staged file failed, resume reinstating the complete previous generation. */
internal fun restorePrevious(
    journal: File,
    targets: Map<String, File>,
) {
    for ((name, live) in targets) {
        val old = File(File(journal, "old"), name)
        val absent = File(File(journal, "absent"), name)
        if (old.exists() || absent.exists()) {
            if (live.exists()) live.atomicMove(File(journal, "discard-$name"))
            if (old.exists()) old.atomicMove(live)
        }
    }
    val retired = File(journal.parentFile, "finished-restore")
    retired.deleteRecursively()
    journal.atomicMove(retired)
    retired.deleteRecursively()
}
