# M7 device checklist · Deft 0.7.0

Install the signed release over your existing Deft installation. Use a spare Android profile or emulator for the fresh-install and restore-interruption checks. Keep a separate copy of any backup you intend to keep.

## Matching

- [ ] Open a book → ⋮ → match edition. Before the first lookup, check the provider name, data sent and links to Open Library’s policies. Back out, then return. Opening the screen alone should make no lookup.
- [ ] Look up a book with an ISBN, then one with a title and author only. Compare editions, year and identifiers. Pick one and return to the book. Its local title, authors and cover should still match what you saw before.
- [ ] Replace a match. Apply just the title, then just the authors, comparing the preview each time. Download a cover separately and check it after restarting.
- [ ] Long-press books → ⋮ → match selected. Include an exact ISBN, conflicting metadata, ambiguous results and a missing file. Check the matched, review and unchecked counts. Stop halfway and resume explicitly after reopening.
- [ ] Try matching offline. Retry after reconnecting. Compare this with a successful lookup that finds nothing. Read an EPUB and browse Stats in airplane mode.

## Exports

- [ ] Open Settings → backup & export. Preview a Goodreads CSV for a mixture of matched and unmatched books. Check the counts and opt in to title/author fallback. From Books, try exporting only unmatched selections and then matching from the preview.
- [ ] Save or share the CSV. Inspect a title containing a comma and a review containing quotation marks. Check shelves, last finish date, reread count and rounded rating. Reviews should be absent by default.
- [ ] If you use Goodreads, StoryGraph or Hardcover, try the CSV in its import preview using a small selection. Compare edition, shelf, rating and finished date before confirming any changes to that account.
- [ ] Export a Reading Profile with default privacy options. Check the preview counts against the JSON and verify that it contains no file paths, quoted passages, private notes or reviews.
- [ ] Select two files of the same work plus a missing or non-EPUB book. Export only that selection. Check separate book hashes, included authors and category memberships, scoped totals and streaks. A partially included category should omit its personal rating override.
- [ ] Toggle notes, quoted passages and reviews independently. In a notes-only export, look for the reader’s own words and chapter/page context. Check the system share sheet and cancel once to confirm the selection survives.

## Backup and restore

- [ ] Create a manual ZIP in a folder you control. Record its book count. Include a custom font, a custom cover, a category, a goal, an annotation, a saved position and a matched edition. Inspect the archive for those assets and the absence of original ebooks.
- [ ] On the spare installation, select the backup and compare its date and count with the current library. Cancel. Try a damaged ZIP and one from an unsupported newer version. The current library should remain usable.
- [ ] Restore with the safety copy enabled. Cancel or deny the safety destination once and confirm you can retry or explicitly proceed. Complete restore and reopen the app. Compare settings, notes, goals, ratings, identifiers, reading positions, library organization and custom assets against the original.
- [ ] Re-grant only one source folder and defer another. Resume through Library settings, assign a moved folder, and rescan. Confirm books reconnect by content hash and unreadable or missing books keep their history.
- [ ] On the spare installation, interrupt restore and reopen. Check the entire set of values from either before or after restore. A mix of the two is a failure.
- [ ] Enable weekly backup to a dedicated folder and choose retention. Check that scheduled ZIPs rotate, unrelated files remain, and turning it off stops future runs.

## Layout and accessibility

- [ ] Repeat matching, export preview and restore confirmation with large text in both themes. Check tap targets, labels, scroll access, system Back and rotation, especially while reviewing a selection or choosing a file.

## Author feedback

Record the section, observed behavior, expected behavior and screenshot or recording where helpful.
