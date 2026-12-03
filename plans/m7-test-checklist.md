# M7 device checklist · Deft 0.7.3

The author accepted M7 after the 0.7.2 retest. The final category actions are listed below.

Install the signed release over your existing Deft installation. Use a spare Android profile or emulator for the fresh-install and restore-interruption checks. Keep a separate copy of any backup you intend to keep.

## Matching

- [X] Open a book → ⋮ → match edition. Before the first lookup, check the provider name, data sent and links to Open Library’s policies. Back out, then return. Opening the screen alone should make no lookup.
- [X] Look up a book with an ISBN, then one with a title and author only. Compare editions, year and identifiers. Pick one and return to the book. Its local title, authors and cover should still match what you saw before.
- [X] Replace a match. Apply just the title, then just the authors, comparing the preview each time. Download a cover separately and check it after restarting.
- [X] Long-press books → ⋮ → match selected. Include an exact ISBN, conflicting metadata, ambiguous results and a missing file. Check the matched, review and unchecked counts. Stop halfway and resume explicitly after reopening.
- [X] Try matching offline. Retry after reconnecting. Compare this with a successful lookup that finds nothing. Read an EPUB and browse Stats in airplane mode.
-- make the offline message explicit and on its own, use the custom toast notification we were using in other places where errors happened (like the export successful notification)

## Exports

- [X] Open Settings → backup & export. Preview a Goodreads CSV for a mixture of matched and unmatched books. Check the counts and opt in to title/author fallback. From Books, try exporting only unmatched selections and then matching from the preview.
- [X] Save or share the CSV. Inspect a title containing a comma and a review containing quotation marks. Check shelves, last finish date, reread count and rounded rating. Reviews should be absent by default.
- [/] If you use Goodreads, StoryGraph or Hardcover, try the CSV in its import preview using a small selection. Compare edition, shelf, rating and finished date before confirming any changes to that account.
-- it worked partially. the csv i exported was successfully imported into storygraph but not hardcover when i selected Goodreads format. when importing the same csv in the story graph format, it worked but only 1 book was ported over successfully and the others werent found in hardcover. i havent tried Goodreads yet
- [X] Export a Reading Profile with default privacy options. Check the preview counts against the JSON and verify that it contains no file paths, quoted passages, private notes or reviews.
-- there is no way to select any other privacy options?
- [X] Select two files of the same work plus a missing or non-EPUB book. Export only that selection. Check separate book hashes, included authors and category memberships, scoped totals and streaks. A partially included category should omit its personal rating override.
- [X] Toggle notes, quoted passages and reviews independently. In a notes-only export, look for the reader’s own words and chapter/page context. Check the system share sheet and cancel once to confirm the selection survives.

## Backup and restore

- [X] Create a manual ZIP in a folder you control. Record its book count. Include a custom font, a custom cover, a category, a goal, an annotation, a saved position and a matched edition. Inspect the archive for those assets and the absence of original ebooks.
- [X] On the spare installation, select the backup and compare its date and count with the current library. Cancel. Try a damaged ZIP and one from an unsupported newer version. The current library should remain usable.
- [X] Restore with the safety copy enabled. Cancel or deny the safety destination once and confirm you can retry or explicitly proceed. Complete restore and reopen the app. Compare settings, notes, goals, ratings, identifiers, reading positions, library organization and custom assets against the original.
-- add a better way to notify the user to reconnect primary book folders etc on restore
- [X] Re-grant only one source folder and defer another. Resume through Library settings, assign a moved folder, and rescan. Confirm books reconnect by content hash and unreadable or missing books keep their history.
- [X] On the spare installation, interrupt restore and reopen. Check the entire set of values from either before or after restore. A mix of the two is a failure.
- [X] Enable weekly backup to a dedicated folder and choose retention. Check that scheduled ZIPs rotate, unrelated files remain, and turning it off stops future runs.

## Layout and accessibility

- [X] Repeat matching, export preview and restore confirmation with large text in both themes. Check tap targets, labels, scroll access, system Back and rotation, especially while reviewing a selection or choosing a file.

## Author feedback

Record the section, observed behavior, expected behavior and screenshot or recording where helpful.

- the design of the majority of the new items need work, i will put screenshots of the areas that need work. i will write some but not all of the areas that need design work below:
-- on the match edition page: the links arent intuitive or properly organized, hierarchized, the spacing of buttons, the way of showing the matched, review and uncheck ones, the lookup progress, the your book display before lookup and after lookup (add a mini display of the original cover), the comparison confirm buttons, orientation and spacing and placing of the info, on the top, the Open Library section, as we will be adding Google Books and Hardcover api down the line, make it a toggle/radio kind of selection area where the user can select the provider they want to use (it wont be pick one only, they can pick multiple for better overlap selection), the preview cover, the apply fields,
-- the matched editions that were selected arent being displayed on the book page (under edition, add a section that says matched edition that contains all the selected matched info)
-- orientation/placing of buttons in backup and export settings (why are create backup and restore from backup taking two entire lines? put them on the same line), same with the weekly backup off/on toggle, no hierarchy, nothing intuitive
-- export page buttons (like match remaining books)
-- the loading screens
-- the replace library screen
- allow a way to revert from selected metadata from matched editions to original book metadata
- allow a way to match all books/remaining books from the
- add more options and customization in the export page


## 0.7.1 · Review fixes to retest

- [X] From Books → ⋮ → match library, try all books and then only unmatched books. Check the same choices from Settings → Matching. Opening either screen should stay offline until you start a lookup.
- [X] Check provider selection, policy links, counts and progress. In airplane mode try a new lookup and look for a standalone bottom notice. Reconnect, stop a bulk lookup, then resume.
- [X] Compare a long title and multiple candidates with the original thumbnail. Confirm a match and reopen Book details. Under Edition, compare the matched title, authors, year and available identifiers with the chosen result.
- [X] Apply the matched title, authors or cover. Restore the original metadata and check it after reopening the book. The edition link and reading history should remain.
- [-] Open export from Settings and from a selection. Check the available options for each format. Save with each privacy option separately and inspect which private fields appear in the file.
-- not much private details so couldnt test extensively, assume it passed
- [\] Choose **Hardcover CSV** in Deft and **StoryGraph** in Hardcover. Try one book whose ISBN you know it lists and one title-only fallback. Record the selected import format, books matched, and any row skipped. Recheck StoryGraph and, if available, Goodreads with **Goodreads CSV**.
-- all three forms of export (Reading Profile, Goodreads CSV and Hardcover CSV) export just the reading profile json. they dont export csvs.
-- have a specific export type for Hardcover CSV (https://docs.google.com/spreadsheets/d/11QPn6KH3mgdFJRb3p4-tzJnKN8RYbdAIZ6yrpeph188/edit?usp=sharing and refer to the screenshot) and one for storygraph itself. Hardcover CSV errors on import saying that it is missing a required column: Status. A Hardcover csv must include at least three case-sensitive columns: Title, Author, Status.
- [X] Create a backup and start restore. Compare the progress screen, replacement summary, safety copy choice, and cancellation at normal and large text sizes.
- [X] Restore and reopen Deft. Choose Later in the folder prompt and reopen again to check the prompt stays dismissed. Reconnect one primary book folder and defer a second. Reopen Library settings, finish reconnecting, then rescan and verify that both files open with their existing history.


- in the batch matching page, allow the removal of items from the selection along with bulk select actions.
- allow opening the book page by tapping the book from matching page
- in the matching, pdf files dont seem to be working. Error message says "OpenLibrary returned an unreadable response" (for example, on the Algorithm.pdf (i dont know exactly what pdf it is because i cant open the book page from the matching page)), and freezing/erroring on one book stops the lookup entirely, it should skip over it and try the next one instead of keeping the rest unchecked
- allow exporting from selection from author or category page
- tell me what is needed to include the google books api and hardcover api for the lookups. some sources i found, dont limit yourself to these, look up your own sources:
-- https://developers.google.com/books/docs/overview
-- https://developers.google.com/books/docs/v1/getting_started
-- https://docs.hardcover.app/api/getting-started/
-- https://docs.hardcover.app/api/oauth/
-- https://hardcover.app/account/developer-apps
- also tell me what we require if we were to implement online platforms support through parser? for example, the chrome/firefox extension, WebToEpub, has parsers for most of the famous online platform where it can extract the main content of the online serial, what would it take to integrate these things to our app while supporting reading stats, chapters update, author notes, any edits/updates to chapters fetched live, etc.?

The [provider and online serial research](m7-provider-and-serial-options.md) answers the questions above.

## 0.7.2 retest

- [X] In Settings → Backup & export, save one file for each format. Check the name in Android’s picker, the extension and the actual first line. Only Reading Profile should be JSON. Repeat with Share and switch back to a previously chosen format.
- [X] Open Hardcover’s **Hardcover CSV** importer and upload Deft’s **Hardcover CSV**. Check a known ISBN and a title-only book. Compare the status, dates and any unmatched rows. Check StoryGraph’s own import using its documented Goodreads bulk-import option.
- [X] From an author’s book list, long-press a book, tap another, and export. Repeat from both category list and grid, including Select all, deselecting one book and Back. Verify the resulting file contains exactly the selected books.
-- as you've already added the book selection for categories, add a remove from category bulk action for selected books in categories
-- selection of multiple categories is already allowed for (add types, remove types, merge categories and delete categories actions), add export capability for all the books in selected categories straight from the categories tab by selecting categories themselves
- [X] Open matching from a book selection. Tap a book’s identity to inspect Book details and return. Select several items, remove them from the batch, then resume. Verify the books, confirmed editions and reading history remain in the library.
- [X] Put a PDF with a generic title such as Algorithm in a batch beside a known book. Check that usable editions can appear and an individual bad record or failed book allows other lookups to finish. Try a whole-device outage separately, then resume and review the queue.

## 0.7.3 category actions

- [ ] Select overlapping categories on the Categories tab and choose **export books**. Check that the preview counts each book once and omits unselected books.
- [ ] In a category, select several books. Cancel removal and verify the selection survives. Confirm removal and check that the books keep their other memberships and their reading history.
