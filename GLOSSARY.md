# Deft

Deft is an offline Android reader that records the reader's own reading life: what they read, how long, and how it went.

## Library

**Book**:
One distinct piece of content, identified by the exact contents of its file. Two different files are two different books, even if they are the same title.
_Avoid_: Title, item, edition

**Book file**:
A place on the device where a book's content was found. One book can have several.
_Avoid_: Copy, path

**Opened file**:
A book file another app handed to Deft ("Open with"), outside every library folder. Deft reads it in place and it can go missing like any book file.
_Avoid_: Imported file, copy

**Missing**:
A book none of whose book files can currently be found. It keeps all its history.
_Avoid_: Deleted, removed

**Ignored**:
A book the reader marked as not a book (a manual, a receipt). Hidden everywhere and left out of stats; reversible.
_Avoid_: Hidden, archived

**Forget**:
The only way a book and its history are permanently removed.
_Avoid_: Delete, remove

**Protected**:
A book whose file is locked by DRM. Deft lists it but cannot open it.
_Avoid_: Encrypted, locked

**Excluded folder**:
A subfolder inside a library folder whose files Deft deliberately does not scan.

## Organising

**Category**:
A reader-made collection of books, such as a TBR list or a book club pick. Names may repeat.
_Avoid_: List, shelf, collection, tag

**Type**:
A reader-made label for categories (TBR, Book club…). **Series** is the one built-in type.
_Avoid_: Tag, kind

**Series**:
A category of type Series, whose books have numbered positions (1, 2, 2.5…).

**Author**:
A person credited with authorship. A reader can link pen names for browsing and search while each book retains its credited name.

## Reading

**Reading state**:
Where a book stands: not read, reading, finished, paused or abandoned.
_Avoid_: Status, shelf

**Read-through**:
One attempt at reading a book from start to an outcome. A re-read is a new read-through.
_Avoid_: Read, attempt, cycle

**Session**:
One continuous stretch of active reading inside the reader. Idle time is not part of it.
_Avoid_: Sitting, timer

**Browsing**:
Reading time spent in a finished book without starting a re-read. Recorded, but kept out of stats.

**Idle timeout**:
How long without interaction before a session stops counting time.

**Resolved**:
A book that counts as done for progress: only finished books. Abandoned books are unresolved.

## Notes

**Highlight**:
A marked passage of text, optionally with a note. Choosing no color keeps an explicitly saved note without a visible mark. Selecting text alone saves nothing.

**Note**:
The reader’s own text attached to a saved passage. It may accompany a colored highlight or have no highlight color.

**Bookmark**:
A saved place in a book.

**Page note**:
A note attached to a whole page of a PDF, DjVu or CBZ book.

## Exchange

**Credited name**:
The name attached to a particular book and role. Linking an author's pen name to their other work preserves the credit printed on each book.

**Author identity**:
The names Deft groups together for author browsing and search. Identical normalized names share an identity. A reader can link or unlink other names and choose a preferred name for a catalog.

**Catalog identifier**:
A provider's identifier for a work, a particular edition, or an online serial. Its scope determines which records it can match.

**Edition match**:
The reader-confirmed link between a book and a published edition (ISBN and catalogue IDs).
_Avoid_: Metadata lookup, enrichment

**Reading profile**:
A portable JSON document for exchanging books and selected reading data. Deft can also import a partial profile, such as ordered categories or favorites.
_Avoid_: Profile export, account

**Backup**:
A zip of all Deft data (never the book files) that can restore Deft on another device.

## Moments

**Personal best**:
A reader's own record, such as their longest session or fastest finish. Always shown in purple.
_Avoid_: Record, achievement, badge

**Celebration**:
The animated moment Deft plays when something worth marking happens (a book finished, a goal reached). It can be switched off.
_Avoid_: Reward, achievement, confetti
