package com.kmab.deft.core.database

import androidx.sqlite.db.SupportSQLiteDatabase

internal fun createMetadataTables(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE books ADD COLUMN epubCreditsIndexed INTEGER NOT NULL DEFAULT 0")
    db.execSQL("ALTER TABLE books ADD COLUMN contributorsEdited INTEGER NOT NULL DEFAULT 0")
    db.execSQL(
        "CREATE TABLE book_identifiers (bookId INTEGER NOT NULL, provider TEXT NOT NULL, kind TEXT NOT NULL, " +
            "scope TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(bookId, provider, kind, scope, value), " +
            "FOREIGN KEY(bookId) REFERENCES books(id) ON DELETE CASCADE)",
    )
    db.execSQL(
        "CREATE TABLE book_contributors (bookId INTEGER NOT NULL, position INTEGER NOT NULL, role TEXT NOT NULL, " +
            "name TEXT NOT NULL, PRIMARY KEY(bookId, position), " +
            "FOREIGN KEY(bookId) REFERENCES books(id) ON DELETE CASCADE)",
    )
}
