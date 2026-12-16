# Reading Profile and catalog exchange

Deft exports a UTF-8 JSON Reading Profile for sharing selected reading data. The version 1 [schema](deft-profile.schema.json) defines the fields. The [sample](deft-profile.sample.json) shows a PDF with an optional page note.

## Export privacy

Reviews, notes and quoted passages have independent switches, all off by default. Enabling notes includes note text. Enabling quotes includes selected passages. A notes-only export omits the surrounding book text, including the text originally selected to create a note. Category and edition identifiers can also be omitted. Readers can identify an edition from its SHA-256 content hash even when catalog identifiers are omitted.

When the reader has a supported location for an included annotation, the export also includes an optional `anchor`. It contains an opaque annotation identifier, the source file hash, styling and structural coordinates. A fixed-layout anchor records the page and any pin position. A reflowable anchor records the relative resource name and the start and end of the text range. Raw reader locators, private page-note IDs, filesystem paths and text around the selection are excluded.

## Import and matching

In Settings, open Backup & export, then **import reading data**. Choose a Reading Profile JSON or a Goodreads, StoryGraph or Hardcover library CSV. Review the preview and choose **import selected** to apply it. The importer reads the file locally and updates the library in one transaction.

A row or profile entry that cannot be read, such as one with an unknown status, an unexpected date or the wrong number of columns, is skipped. The preview counts these and lists each with its row and reason. The same applies to a category membership that cannot be applied because several local categories share the name. The notice after importing states how many books were imported and how many items were skipped. A file is rejected as a whole only when it is not UTF-8, exceeds the size or entry limits, or has an unrecognised format or version.

An exact file hash or a unique edition identifier can match a book. When evidence points to different editions, choose the target in the preview. Work and serial identifiers can suggest candidates. Title and author suggestions require a choice. For a profile entry whose exact file is absent, choose **add as unavailable** to restore it immediately. Deft retains its title, format, authors, valid ISBN and selected reading data. Scanning the identical file later attaches it to that entry and refreshes metadata from the book. An unmatched CSV entry can be skipped or assigned manually after scanning the book. The default conflict choice preserves local data. Each selected entry offers a choice to use incoming values for that book.

A profile can restore reading history, main and per-read ratings, favorites, reviews, category membership and list positions. Deft keeps session durations, streaks, reading positions, and reader settings local. For CSVs, supported columns depend on the catalog. Fractional ratings round to the nearest half star. If a shelf needs a new read-through and the file supplies no date, Deft uses the import date. An aggregate count alone cannot reconstruct individual reads.

Anchored annotations can be restored only when the original annotation, the profile entry and the chosen local book share the same file hash. A different edition can receive the other selected reading data. Grouped profiles preserve the source edition on each annotation. Deft skips annotations from other grouped editions and older annotations without portable coordinates. Reimporting the same anchored note preserves its identity, including after a subsequent profile export. A backup remains the format for a full device transfer.

## Partial imports

The export schema describes a full export. Import also accepts a smaller JSON document. Include `schemaVersion: 1` and a `books` or `categories` array. Omit everything you do not want to supply. In the preview, **Choose data types** lets you limit a full profile or catalog CSV to reading history/status, ratings, favorites, reviews, categories/order, or anchored notes/highlights. Read-through ratings travel with their history when both are selected. The other matching and conflict rules above still apply.

For a generated reading list, export your library and give the list maker the titles, authors, and exact `contentHash` values. Ask it to return categories referencing those hashes. This example creates two categories and lists two existing books in reading order. Replace the example hashes with hashes from your export.

```json
{
  "schemaVersion": 1,
  "categories": [
    {
      "name": "Read in sequence",
      "members": [
        { "contentHash": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" },
        { "contentHash": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb" }
      ]
    },
    { "name": "For later", "types": ["Reading list"], "members": [] }
  ]
}
```

Optional category `types` are added to existing types. A category `ratingOverride` fills a missing local category rating. Omit `members` to import just a category definition. Average ratings and statistics are calculated from local data.

Array order supplies positions starting at 1. You can also set a numeric `position` on each member. Manual category sorting displays these positions. New memberships are additive. Existing members retain their positions unless you enable **use file order for existing members** or choose incoming values for individual books. Other category members remain in place. A hash reference alone never creates an unavailable book.

For a single-field update, use e.g. `{"schemaVersion":1,"books":[{"title":"Example title","favorite":true}]}` and confirm the title match. A content hash can replace the title when updating an existing book. Creating an unavailable book requires its title, format and hash. Device settings, reading positions and private backup data still use the backup workflow.

## Review edits to an existing profile

Under **import reading data**, choose **Apply an edited profile**, then choose the edited JSON. For a three-way comparison, also choose **Add original export** and select the file you gave the editor. Deft compares the original, the edited file, and the current library locally. **Add reading data** opens the additive importer for profiles and catalog CSVs. It preserves existing category members. For structured credits and identifiers, the preview lets you keep local values or use the values from the file. Use the edited-profile workflow for field-by-field title, byline and Open Library edition revisions.

Expand a group to inspect individual changes. Select a group or individual rows, then review the selected changes and confirm **Apply changes**. Book edits require an exact content hash. Titles and ordered author credits are stored as overrides and survive rescans. The groups for adding, replacing and clearing Open Library editions can be approved independently. An edition missing from a single file is ignored. When the same book had an edition in the original and omits it in the edited profile, Deft proposes a clear.

For a selected category, supplied member lists replace membership and order, and supplied type lists replace types. An empty list clears that field, and omission preserves it. Unlisted categories survive. In comparison mode, fields identical to the original are left alone. A changed local field is held for review. A duplicate category name or unresolved member holds the category. Removed series members get the same rescan exclusions as manual removals. The optional exported category average is computed locally.

**Undo metadata edits** lists applied title, author and edition edits grouped by field in each import. Expand a group to compare the imported and restore values. Confirm undo for one change or the entire import. A field changed since import is held. Category replacements are outside metadata revert; review membership removals before applying.

## Credits and identifiers

The optional `credits` array records each contributor’s name as credited and role, such as `author`, `translator` or `narrator`. The ordered `authors` field remains available to older readers. Set `authorCreditsHidden` to `true` to carry an intentionally empty author byline. When this conflicts with an existing byline, select file values in the import preview to apply the change. An author credit can carry an `identity` for a linked pen name and `platformNames` for catalog exports. Review suggested identity links before applying them. Identical normalized names share an identity. A rescan can recover a previously merged pen name when the file still contains that credit.

The optional `identifiers` array records `provider`, `kind`, `scope` and `value`. For example, a Hardcover book ID has work scope, a Hardcover edition ID has edition scope, and a Royal Road fiction ID has serial scope. Keep values as strings, including leading zeros. Deft compares these IDs offline. A work or serial ID suggests a book for review. Conflicting edition IDs require you to choose the book. Keeping local values preserves its edition ID. Choosing file values uses the incoming ID for matching and catalog export while retaining the original file metadata and Open Library match history. Turn off edition identifiers in export privacy to omit catalog IDs.

StoryGraph accepts its Goodreads-format bulk import template. Choose the StoryGraph destination to use that layout and the author names saved for StoryGraph. Deft also reads native StoryGraph library exports. [StoryGraph bulk import template](https://thestorygraph.freshdesk.com/support/solutions/articles/79000146300-bulk-import-template)
