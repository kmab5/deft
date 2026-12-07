# Reading Profile and catalog exchange

Deft exports a UTF-8 JSON Reading Profile for sharing selected reading data. The version 1 [schema](deft-profile.schema.json) defines the fields. The [sample](deft-profile.sample.json) shows a PDF with an optional page note.

## Export privacy

Reviews, notes and quoted passages have independent switches, all off by default. Enabling notes includes note text. Enabling quotes includes selected passages. A notes-only export omits the surrounding book text, including the text originally selected to create a note. Category and edition identifiers can also be omitted. Readers can identify an edition from its SHA-256 content hash even when catalog identifiers are omitted.

When the reader has a supported location for an included annotation, the export also includes an optional `anchor`. It contains an opaque annotation identifier, the source file hash, styling and structural coordinates. A fixed-layout anchor records the page and any pin position. A reflowable anchor records the relative resource name and the start and end of the text range. Raw reader locators, private page-note IDs, filesystem paths and text around the selection are excluded.

## Import and matching

In Settings, open Backup & export, then **import reading data**. Choose a Reading Profile JSON or a Goodreads, StoryGraph or Hardcover library CSV. Review the preview and choose **import selected** to apply it. The importer reads the file locally and updates the library in one transaction.

A row or profile entry that cannot be read, such as one with an unknown status, an unexpected date or the wrong number of columns, is skipped. The preview counts these and lists each with its row and reason. The same applies to a category membership that cannot be applied because several local categories share the name. The notice after importing states how many books were imported and how many items were skipped. A file is rejected as a whole only when it is not UTF-8, exceeds the size or entry limits, or has an unrecognised format or version.

A unique file hash takes priority, followed by a unique Open Library edition ID or valid ISBN. Title and author suggestions require a choice. For a profile entry whose exact file is absent, choose **add as unavailable** to restore it immediately. Deft retains its title, format, authors, valid ISBN and selected reading data. Scanning the identical file later attaches it to that entry and refreshes metadata from the book. An unmatched CSV entry can be skipped or assigned manually after scanning the book. The default conflict choice preserves local data. Each selected entry offers a choice to use incoming values for that book.

A profile can restore reading history, main and per-read ratings, favorites, reviews, category membership and list positions. Deft keeps session durations, streaks, reading positions, reader settings, category types and category ratings local. For CSVs, supported columns depend on the catalog. Fractional ratings round to the nearest half star. If a shelf needs a new read-through and the file supplies no date, Deft uses the import date. An aggregate count alone cannot reconstruct individual reads.

Anchored annotations can be restored only when the original annotation, the profile entry and the chosen local book share the same file hash. A different edition can receive the other selected reading data. Grouped profiles preserve the source edition on each annotation. Deft skips annotations from other grouped editions and older annotations without portable coordinates. Reimporting the same anchored note preserves its identity, including after a subsequent profile export. A backup remains the format for a full device transfer.
