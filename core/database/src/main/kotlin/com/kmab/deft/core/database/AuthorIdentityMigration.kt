package com.kmab.deft.core.database

import androidx.sqlite.db.SupportSQLiteDatabase

internal object AuthorIdentityMigration {
    fun create(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE authors ADD COLUMN identityId INTEGER")
        db.execSQL("CREATE INDEX index_authors_identityId ON authors(identityId)")
        db.execSQL("ALTER TABLE book_authors ADD COLUMN creditName TEXT")
        db.execSQL(
            "UPDATE book_authors SET creditName = (SELECT name FROM authors WHERE id = book_authors.authorId) " +
                "WHERE overridden = 1 OR authorId NOT IN (SELECT authorId FROM author_aliases)",
        )
        db.execSQL("ALTER TABLE author_aliases ADD COLUMN recoverOnScan INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE author_aliases SET recoverOnScan = 1")
        db.execSQL(
            "CREATE TABLE author_catalog_names (authorId INTEGER NOT NULL, catalog TEXT NOT NULL, " +
                "name TEXT NOT NULL, PRIMARY KEY(authorId, catalog), " +
                "FOREIGN KEY(authorId) REFERENCES authors(id) ON DELETE CASCADE)",
        )
    }
}
