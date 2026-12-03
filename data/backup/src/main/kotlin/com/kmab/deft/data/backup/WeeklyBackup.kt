package com.kmab.deft.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

internal data class WeeklyOptions(
    val folder: Uri?,
    val keep: Int,
    val error: String?,
)

@Singleton
internal class WeeklyBackup
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val backups: BackupRepository,
    ) {
        private val prefs = context.getSharedPreferences("weekly-backup", Context.MODE_PRIVATE)
        private val work = WorkManager.getInstance(context)

        fun options() =
            WeeklyOptions(
                prefs.getString("folder", null)?.let(Uri::parse),
                retention(context),
                prefs.getString("error", null),
            )

        fun configure(
            folder: Uri?,
            keep: Int,
        ) {
            require(keep > 0) { "Keep at least one backup." }
            if (folder != null) {
                context.contentResolver.takePersistableUriPermission(
                    folder,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            check(
                prefs
                    .edit()
                    .putString("folder", folder?.toString())
                    .putInt("keep", keep)
                    .remove("error")
                    .commit(),
            )
            val saved = java.io.File(context.filesDir, WEEKLY_RETENTION)
            java.io.File(context.filesDir, "$WEEKLY_RETENTION.tmp").apply {
                writeText(keep.toString())
                atomicMove(saved)
            }
            if (folder == null) {
                work.cancelUniqueWork(WORK)
            } else {
                val request =
                    PeriodicWorkRequestBuilder<WeeklyBackupWorker>(WEEK_DAYS, TimeUnit.DAYS)
                        .setInitialDelay(WEEK_DAYS, TimeUnit.DAYS)
                        .build()
                work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
        }

        suspend fun run() =
            withContext(Dispatchers.IO) {
                val settings = options()
                val tree = settings.folder ?: return@withContext
                val directory =
                    DocumentFile.fromTreeUri(context, tree) ?: throw IOException("Weekly folder is unavailable.")
                val document =
                    directory.createFile("application/zip", "deft-backup-${LocalDate.now()}.zip")
                        ?: throw IOException("Cannot create weekly backup.")
                var complete = false
                val digest =
                    try {
                        backups.save(document.uri).also { complete = true }
                    } finally {
                        if (!complete) document.delete()
                    }
                val key = "created:$tree"
                val archived = JSONArray(prefs.getString(key, "[]"))
                val documents =
                    (0 until archived.length()).map {
                        val entry = archived.getJSONObject(it)
                        OwnedBackup(entry.getString("uri"), entry.getString("digest"))
                    } + OwnedBackup(document.uri.toString(), digest)
                check(prefs.edit().putString(key, encodeLedger(documents)).commit())
                val owned = retainBackups(documents, settings.keep, ::checksum, ::deleteOwned)
                check(
                    prefs
                        .edit()
                        .putString(key, encodeLedger(owned))
                        .remove("error")
                        .commit(),
                )
            }

        private fun checksum(document: String): String? =
            try {
                context.contentResolver.openInputStream(Uri.parse(document))?.use(::sha256)
            } catch (_: java.io.FileNotFoundException) {
                null
            }

        private fun deleteOwned(document: String) {
            if (DocumentFile.fromSingleUri(context, Uri.parse(document))?.delete() != true) {
                throw IOException("Cannot remove an expired weekly backup.")
            }
        }

        private fun encodeLedger(owned: List<OwnedBackup>) =
            JSONArray(
                owned.map {
                    org.json
                        .JSONObject()
                        .put("uri", it.uri)
                        .put("digest", it.digest)
                },
            ).toString()

        fun report(failure: Exception) {
            prefs.edit().putString("error", failure.message ?: "Weekly backup failed. Check its folder.").apply()
        }

        private companion object {
            const val WEEK_DAYS = 7L

            const val WORK = "deft-weekly-local-backup"
        }
    }

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WeeklyBackupEntryPoint {
    fun weeklyBackup(): WeeklyBackup
}

class WeeklyBackupWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    @Suppress("TooGenericExceptionCaught") // Providers, SQLite and DataStore expose different failure types.
    override suspend fun doWork(): Result {
        val backup =
            EntryPointAccessors
                .fromApplication(
                    applicationContext,
                    WeeklyBackupEntryPoint::class.java,
                ).weeklyBackup()
        return try {
            backup.run()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            backup.report(failure)
            Result.retry()
        }
    }
}

internal const val WEEKLY_RETENTION = "weekly-retention"
private const val DEFAULT_KEEP = 4

internal fun retention(context: Context): Int {
    val prefs = context.getSharedPreferences("weekly-backup", Context.MODE_PRIVATE)
    if (prefs.contains("folder")) return prefs.getInt("keep", DEFAULT_KEEP)
    return java.io
        .File(context.filesDir, WEEKLY_RETENTION)
        .takeIf { it.isFile }
        ?.readText()
        ?.toIntOrNull()
        ?: prefs.getInt("keep", DEFAULT_KEEP)
}
