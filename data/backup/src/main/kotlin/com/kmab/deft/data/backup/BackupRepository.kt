package com.kmab.deft.data.backup

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.DatabaseModule
import com.kmab.deft.library.scanner.LibraryFolderRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

internal data class RestorePreview(
    val stage: File,
    val info: BackupInfo,
    val currentCount: Int,
    val currentDate: Instant,
)

@Singleton
internal class BackupRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val db: AppDatabase,
        private val preferences: DataStore<Preferences>,
        private val libraryFolders: dagger.Lazy<LibraryFolderRepository>,
    ) {
        private val lock = Mutex()
        private val folderList get() = File(context.filesDir, DEFERRED_FOLDERS)

        suspend fun restoreFailure(): String? =
            withContext(Dispatchers.IO) {
                BackupRecovery.failureNotice(context).takeIf { it.isFile }?.readText()
            }

        suspend fun outstanding() = withContext(Dispatchers.IO) { readFolders(folderList) }

        suspend fun grant(
            folder: RestoreFolder,
            uri: Uri,
        ) = withContext(Dispatchers.IO) {
            lock.withLock {
                if (db.libraryFolderDao().getAll().none { it.treeUri == uri.toString() }) {
                    libraryFolders.get().add(uri, folder.exclusionsFor(uri))
                }
                writeFolders(folderList, readFolders(folderList).filterNot { it.uri == folder.uri })
            }
        }

        suspend fun save(uri: Uri) =
            withContext(Dispatchers.IO) {
                lock.withLock {
                    val tmp = Files.createTempDirectory(context.cacheDir.toPath(), "backup-").toFile()
                    try {
                        val archive = File(tmp, "backup.zip")
                        createArchive(tmp, archive)
                        val digest = MessageDigest.getInstance("SHA-256")
                        val output =
                            context.contentResolver.openOutputStream(uri, "wt")
                                ?: throw IOException("Cannot open backup destination.")
                        output.use { out ->
                            archive.inputStream().use { input ->
                                java.security.DigestInputStream(input, digest).copyTo(out)
                            }
                        }
                        val written = digest.digest()
                        val input =
                            context.contentResolver.openInputStream(uri)
                                ?: throw IOException("Cannot verify saved backup.")
                        val verified = input.use(::sha256)
                        check(written.toHex() == verified) { "The saved backup could not be verified." }
                        verified
                    } finally {
                        tmp.deleteRecursively()
                    }
                }
            }

        private suspend fun createArchive(
            tmp: File,
            archive: File,
        ) {
            val database = File(tmp, "deft.db")
            snapshotDatabase(db, database)
            val staged = DatabaseModule.open(context, database.path)
            val manifest =
                try {
                    val sql = staged.openHelper.writableDatabase
                    val folders = allFolders(sql, readFolders(folderList))
                    writeFolders(File(tmp, DEFERRED_FOLDERS), folders)
                    val appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    JSONObject()
                        .put("schemaVersion", 1)
                        .put("weeklyRetention", retention(context))
                        .put("appVersion", appVersion ?: "development")
                        .put("databaseVersion", sql.version)
                        .put("createdAt", Instant.now().toString())
                        .put("bookCount", sql.bookCount())
                        .put("libraryFolders", JSONArray(folders.map { it.displayPath }))
                } finally {
                    staged.close()
                }
            consolidate(database)
            File(tmp, "manifest.json").writeText(manifest.toString())
            portablePreferences(File(tmp, "settings.pb"), preferences.data.first())
            val entries =
                listOf("manifest.json", "deft.db", "settings.pb", DEFERRED_FOLDERS)
                    .associateWith {
                        File(tmp, it)
                    }.toMutableMap()
            assetDirectories.forEach { directory ->
                File(context.filesDir, directory).listFiles().orEmpty().forEach { file ->
                    val name = "$directory/${file.name}"
                    if (file.isFile && BackupArchive.isAsset(name)) entries[name] = file
                }
            }
            archive.outputStream().use { BackupArchive.write(entries, it) }
        }

        suspend fun inspect(uri: Uri): RestorePreview =
            withContext(Dispatchers.IO) {
                val stage = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "restore-preview-").toFile()
                val newFiles = File(stage, "new").apply { mkdir() }
                var ready = false
                try {
                    val zip = File(stage, "source.zip")
                    val stream =
                        context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read backup.")
                    stream.use { input -> BackupArchive.copySource(input, zip) }
                    val info = BackupArchive.unpack(zip, newFiles)
                    zip.delete()
                    require(
                        info.version <= db.openHelper.readableDatabase.version,
                    ) { "This backup needs a newer version of Deft." }
                    portablePreferences(File(newFiles, "settings.pb"))
                    prepareDatabase(context, newFiles, info)
                    val live = db.openHelper.readableDatabase
                    val path = requireNotNull(live.path)
                    val updated = maxOf(File(path).lastModified(), File(path + "-wal").lastModified())
                    val result = RestorePreview(stage, info, live.bookCount(), Instant.ofEpochMilli(updated))
                    ready = true
                    result
                } finally {
                    if (!ready) stage.deleteRecursively()
                }
            }

        fun confirm(preview: RestorePreview) {
            val pending = BackupRecovery.pending(context)
            check(!pending.exists()) { "Restart Deft to finish the previous restore." }
            preview.stage.atomicMove(pending)
        }
    }

internal fun sha256(input: java.io.InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    java.security.DigestInputStream(input, digest).use { stream ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (stream.read(buffer) >= 0) Unit
    }
    return digest.digest().toHex()
}

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
