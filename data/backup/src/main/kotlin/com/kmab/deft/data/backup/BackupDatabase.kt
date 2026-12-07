package com.kmab.deft.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.DatabaseModule
import com.kmab.deft.core.database.dao.REFRESH_BOOK_RATINGS
import java.io.File

internal fun SupportSQLiteDatabase.bookCount(): Int =
    query("SELECT count(*) FROM books").use {
        check(it.moveToFirst())
        it.getInt(0)
    }

/** A reserved writer lock freezes committed WAL frames while copying. Opening the private copy folds its WAL. */
internal fun snapshotDatabase(
    db: AppDatabase,
    destination: File,
) {
    db.runInTransaction {
        val source = File(requireNotNull(db.openHelper.writableDatabase.path))
        source.copyTo(destination)
        val wal = File(source.path + "-wal")
        if (wal.exists()) wal.copyTo(File(destination.path + "-wal"))
    }
    consolidate(destination)
}

internal fun consolidate(file: File) {
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { copy ->
        copy.rawQuery("PRAGMA journal_mode=DELETE", null).use { mode ->
            check(mode.moveToFirst() && mode.getString(0).equals("delete", ignoreCase = true))
        }
    }
}

internal fun prepareDatabase(
    context: Context,
    stage: File,
    info: BackupInfo,
) {
    val file = File(stage, "deft.db")
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
        require(raw.version == info.version && raw.version > 0) { "The backup database version is inconsistent." }
        raw.rawQuery("PRAGMA integrity_check", null).use { result ->
            require(result.moveToFirst() && result.getString(0) == "ok") { "The backup database is damaged." }
        }
        raw.rawQuery("SELECT 1 FROM sqlite_master WHERE type IN ('view','trigger') LIMIT 1", null).use {
            require(!it.moveToFirst()) { "Unexpected database objects in backup." }
        }
        // Make Room validate the actual tables even if the supplied identity hash matches.
        raw.execSQL("DROP TABLE IF EXISTS room_master_table")
    }
    val staged = DatabaseModule.open(context, file.path)
    try {
        val db = staged.openHelper.writableDatabase
        require(db.bookCount() == info.books) { "The backup book count is inconsistent." }
        db.query("PRAGMA foreign_key_check").use { require(!it.moveToFirst()) { "The backup has broken references." } }
        validateRestoredValues(db)
        db.execSQL(REFRESH_BOOK_RATINGS)
        val list = File(stage, DEFERRED_FOLDERS)
        val folders = allFolders(db, readFolders(list))
        writeFolders(list, folders)
        if (folders.isNotEmpty()) File(stage, FOLDER_PROMPT).writeText(folders.size.toString())
        db.execSQL("DELETE FROM library_folders")
        db.execSQL("DELETE FROM pending_root_removals")
        db.execSQL("UPDATE book_files SET missing=1,lastModified=0")
        relocateCovers(db, context.filesDir, "books", "coverPath")
        relocateCovers(db, context.filesDir, "books", "coverOverridePath")
        relocateCovers(db, context.filesDir, "categories", "coverPath")
    } finally {
        staged.close()
    }
    consolidate(file)
}

private fun relocateCovers(
    db: SupportSQLiteDatabase,
    files: File,
    table: String,
    column: String,
) {
    db.query("SELECT id, $column FROM $table WHERE $column IS NOT NULL").use { rows ->
        while (rows.moveToNext()) {
            val path = File(rows.getString(1))
            val name = path.parentFile?.name + "/" + path.name
            val portable = if (BackupArchive.isAsset(name)) File(files, name).absolutePath else null
            db.execSQL("UPDATE $table SET $column=? WHERE id=?", arrayOf<Any?>(portable, rows.getLong(0)))
        }
    }
}
