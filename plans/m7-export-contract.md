# M7 export contracts

## Reading Profile v1

The [JSON Schema](deft-profile.schema.json) defines the wire format. The [sample](deft-profile.sample.json) shows the default privacy settings. M8 adds optional per-book fixed-layout view preferences and normalized x/y points for exported page notes. A page number is one-based, and both coordinates refer to the original uncropped page. Whole-page notes omit the point. A colored point can include its EPUB palette name in `pinColor`. Disabling notes excludes their text, points and colors. Timestamps use ISO 8601 UTC. Each SHA-256 content hash identifies one book. Use the edition and work identifiers to group related books while preserving their separate histories. Category members reference these hashes. Positions can include fractions.

A profile includes all non-ignored books or the books selected in Books. Missing files and formats the reader cannot open remain eligible. Author names follow the reader’s metadata overrides. A category appears when at least one eligible member is in the export. Its average uses only included rated books. Its optional personal rating appears only when every eligible member is included.

Active time and streaks use Deft’s qualifying finalized sessions, recorded local offsets, minimum daily time and stat reset dates. Each export recalculates those values for its scope. Read-through history includes every retained attempt. The optional review, personal note and quoted passage fields have independent switches. Annotations may include a chapter and one-based page where available. For EPUB, the Readium position supplies an approximate page when the locator has no explicit page. The file excludes locators, filesystem paths, bookmark labels, and annotation context outside those fields.

## Goodreads CSV compatibility check, 2 December 2026

Deft writes the 24 headers specified in §12.2. A reader’s documented November 2026 comparison against their own Goodreads export identified 23 of those columns, with the same spelling and order. That export omitted the historical Average Rating column. Deft leaves this extra column empty to preserve the agreed contract. Goodreads requires sign-in to generate a fresh export. [Published column-by-column inspection](https://read.atharvashah.com/guides/goodreads-csv-columns-explained/) · [Goodreads import/export](https://www.goodreads.com/review/import)

CSV dates use yyyy/MM/dd. Ratings round half up, and zero represents an unrated book. Category names become shelf slugs. Re-reads contribute to Read Count, and the most recent finished read-through supplies Date Read. An abandoned read uses the exclusive shelf did-not-finish. Imported ratings, shelves and exact editions depend on the destination. Rows without an ISBN may be skipped by Goodreads. Title-and-author rows require an explicit opt-in.

StoryGraph documents support for the three standard Goodreads status shelves, did-not-finish, and mapping custom shelves to tags. Hardcover documents its Goodreads import and currently-reading handling. Its public DNF issue records variation by shelf spelling, so check DNF mapping during import. These are documentation checks. Account imports remain device acceptance steps. [StoryGraph import FAQ](https://thestorygraph.com/) · [Hardcover importer changes](https://hardcover.app/blog/hardcover-report-for-october-2026) · [Hardcover DNF issue](https://roadmap.hardcover.app/feature-requests/posts/goodreads-import-recognize-dnf-)

## Historical 0.7.1 device review

**Goodreads and StoryGraph.** Select **Goodreads CSV** in Deft. The author successfully imported the six-row 0.7.0 file into StoryGraph. Goodreads itself still needs an account import test. Deft preserves its 24-column format and leaves Goodreads Book Id empty because an Open Library edition ID belongs to a different catalog.

**Hardcover.** Select **Hardcover CSV** in Deft and **StoryGraph** on Hardcover’s import screen. All six rows from the review had ISBN-10 and ISBN-13 values, but Hardcover’s StoryGraph reader looks for the ISBN under `ISBN/UID` and author names under `Authors`. Several local titles also began with a series number that was absent from the confirmed edition title. This layout writes those named fields, preferring the confirmed edition’s title, authors and ISBN. For explicitly included unmatched books, it uses available embedded ISBNs and local names. Hardcover can still request a manual match when its catalog lacks an edition. A live import of the revised file remains a device check. [Hardcover’s import matching notes](https://hardcover.app/blog/hardcover-report-for-november-2026)

The Hardcover layout follows a reader’s actual StoryGraph export. Dates added and last read use dd/MM/yyyy. Completed read-throughs use yyyy/MM/dd-yyyy/MM/dd, newest first. The CSV retains fractional star ratings, reading status, read count and optional category tags and reviews. Its fixture verifies field order, quoting and date values. [Original StoryGraph export with examples](https://github.com/mateusz-bak/openreads/files/14586824/StoryGraph-reduced.csv) · [Deft regression fixture](../data/exchange/src/test/resources/storygraph.csv)

**Scope and privacy.** All formats can narrow the current library or selection to favorites or finished books. The privacy panel controls review text and category names for each file. Profiles also offer independent choices for personal notes, quotations and edition identifiers. Omitted categories produce an empty array, and turning off edition identifiers omits the optional editionMatch object. Both are valid v1 profiles. Shared files use the same filtered snapshot as their preview.

## 0.7.2 format selection

Save and Share use the format and privacy choices selected when the button is tapped. The filename, Android MIME type and the bytes of the file all follow that selection.

| Deft format | Output | Import destination |
| --- | --- | --- |
| Reading Profile | JSON with the v1 profile schema | Deft-compatible profile readers |
| Goodreads CSV | 24 Goodreads columns | Goodreads or StoryGraph’s Goodreads importer |
| StoryGraph CSV | 23 StoryGraph export columns | Services with a StoryGraph import option |
| Hardcover CSV | 35 Hardcover template columns, beginning with `Title,Author,Status` | Hardcover’s custom CSV importer after onboarding |

Hardcover's case-sensitive headers come directly from its template. Deft fills the confirmed title, authors and ISBN when available. It uses Hardcover status names, ISO dates, private visibility, and optional category tags and review text. Finished attempts have paired start and finish dates. A current or unfinished reread adds its known start date and leaves its finish open. Hardcover book and edition ID cells stay empty because Open Library identifiers belong to a different catalog. The regression fixture covers the entire native header and one completed read. A live account import still needs a device test. [Hardcover template](https://docs.google.com/spreadsheets/d/11QPn6KH3mgdFJRb3p4-tzJnKN8RYbdAIZ6yrpeph188/edit) · [Hardcover fixture](../data/exchange/src/test/resources/hardcover.csv)

StoryGraph currently documents Goodreads-formatted CSV as its supported bulk import. Select Goodreads CSV to import into StoryGraph itself. Select StoryGraph CSV when the receiving application explicitly requests a StoryGraph export. [StoryGraph bulk import instructions](https://thestorygraph.freshdesk.com/support/solutions/articles/79000146300-bulk-import-template)
