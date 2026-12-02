# M7 export contracts

## Reading Profile v1

The [JSON Schema](deft-profile.schema.json) defines the wire format. The [sample](deft-profile.sample.json) shows the default privacy settings. Timestamps use ISO 8601 UTC. Each SHA-256 content hash identifies one book. Use the edition and work identifiers to group related books while preserving their separate histories. Category members reference these hashes. Positions can include fractions.

A profile includes all non-ignored books or the books selected in Books. Missing files and formats the reader cannot open remain eligible. Author names follow the reader’s metadata overrides. A category appears when at least one eligible member is in the export. Its average uses only included rated books. Its optional personal rating appears only when every eligible member is included.

Active time and streaks use Deft’s qualifying finalized sessions, recorded local offsets, minimum daily time and stat reset dates. Each export recalculates those values for its scope. Read-through history includes every retained attempt. The optional review, personal note and quoted passage fields have independent switches. Annotations may include a chapter and one-based page where available. For EPUB, the Readium position supplies an approximate page when the locator has no explicit page. The file excludes locators, filesystem paths, bookmark labels, and annotation context outside those fields.

## Goodreads CSV compatibility check, 2 December 2026

Deft writes the 24 headers specified in §12.2. A reader’s documented November 2026 comparison against their own Goodreads export identified 23 of those columns, with the same spelling and order. That export omitted the historical Average Rating column. Deft leaves this extra column empty to preserve the agreed contract. Goodreads requires sign-in to generate a fresh export. [Published column-by-column inspection](https://read.atharvashah.com/guides/goodreads-csv-columns-explained/) · [Goodreads import/export](https://www.goodreads.com/review/import)

CSV dates use yyyy/MM/dd. Ratings round half up, and zero represents an unrated book. Category names become shelf slugs. Re-reads contribute to Read Count, and the most recent finished read-through supplies Date Read. An abandoned read uses the exclusive shelf did-not-finish. Imported ratings, shelves and exact editions depend on the destination. Rows without an ISBN may be skipped by Goodreads. Title-and-author rows require an explicit opt-in.

StoryGraph documents support for the three standard Goodreads status shelves, did-not-finish, and mapping custom shelves to tags. Hardcover documents its Goodreads import and currently-reading handling. Its public DNF issue records variation by shelf spelling, so check DNF mapping during import. These are documentation checks. Account imports remain device acceptance steps. [StoryGraph import FAQ](https://thestorygraph.com/) · [Hardcover importer changes](https://hardcover.app/blog/hardcover-report-for-october-2026) · [Hardcover DNF issue](https://roadmap.hardcover.app/feature-requests/posts/goodreads-import-recognize-dnf-)
