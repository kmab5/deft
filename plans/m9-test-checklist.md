# M9 device checklist · Deft 0.9.1

Install over 0.9.0. Keep the existing library so these checks also cover upgrading and reopening previously prepared books.

## 0.9.1 feedback retest

- [ ] Open the *Complete Works (13 books)* TXT again. In Contents, check that the numbered chapters from the first volume appear after Prologue. Jump to two and confirm their opening headings. With **Join wrapped lines** enabled, verify the original indented paragraphs still start separately.
- [ ] Open *Ghostwater* in paged and scrolling modes. Compare the spacing at Prologue and Chapter 3 with the review screenshots. In *Advent*, choose Chapter 26 from Contents and verify the reader lands in that chapter and names it correctly. Check that bookmarks and notes from the earlier conversion still belong to the original book.
- [ ] In a Kindle edition whose previous Contents only displayed its title, try a middle chapter. In the legacy MOBI test sample, open the public header link and check that long code lines fit the screen.
- [ ] Use the updated **0.9.1 sample ZIP** or run `python scripts/m9-fixtures.py m9-tests-091` in a fresh folder. Open *The Harbor* and *Return to the Harbor* from this folder. Under Arrival, check the lighthouse illustration in both modes and follow the Departure link. The 0.9.0 source files contain the original one-pixel image. The revised Harbor TXT contains two distinct chapters.
- [ ] Open the *Thriller* anthology. Check that the cover and Read action fit together. Open the full author list, scroll to the last author and select them. Check that a solo author's link still opens directly.
- [ ] Tap Read on an unprepared book. Verify the preparation indicator stays in the book panel, you can go Back, and finishing preparation never opens a reader over a different screen.
- [ ] From the app's **Settings → Reader → Page → Defaults for new books**, choose different opening modes for EPUB and AZW3 and open a new book of each type. Check TXT encoding and wrapping on a newly scanned file. Check the PDF, DjVu and CBZ fit/playback choices. Reopen a book with saved settings and confirm it keeps its own choices.

Backup, restore, Reading Profile privacy, and cache eviction are covered locally. The original device review follows, including the checks you deferred.

## 0.9.0 device review

Install the signed release over 0.8.4. Keep your existing library. For repeatable samples run `python scripts/m9-fixtures.py <new-directory>` and grant that folder in Library settings. The Kindle samples come from the converter test suite. Use a separate test library or device for the restore checks.

## Scan and open

- [X] Enable the five new reflowable formats and scan. Confirm both FB2 titles, the author Ada Grey, the Coast series and its index. Check the TXT filename author/title and Kindle embedded metadata. Rescan a folder previously indexed by 0.8.4 and verify existing ratings and history survive.
- [X] Open UTF-16 and legacy TXT, plain FB2, zipped FB2, legacy MOBI, compound AZW and standalone AZW3. For each, read in paged and continuous modes, use Contents and search, save a bookmark and a note, close the reader, and resume. Check that the reading session belongs to the original book and format.
-- the file processing bar needs some design work
-- some line spacing issues in some mobi
-- most of the books show issues with table of content and chapter separation
-- the design when there are a lot of author names is a bit iffy
-- i have a screen recording of me testing each book, some of them have issues, look through the video and fix the issues shown
-- some iffy rendering issue with the mobi sample
- [\] In the FB2 samples follow Arrival’s link to Departure and inspect the inline image. In a real illustrated Kindle book check chapters and images across page boundaries.
-- no image displayed
- [X] The flagged AZW should show Protected and explain why it cannot be read. Try categorizing and rating it. Open the damaged FB2 and then a healthy neighbor. Verify that a failed preparation creates no reading time.

## Preparation and storage

- [X] Tap Read on a large unprepared book. Confirm progress appears on Book details, Back remains available and leaving the page never opens the reader over another screen. Tap again while background preparation is in progress and check only one prepared copy is used.
- [X] In Storage, toggle background preparation, scan with the phone unplugged and then charge it. Confirm queued copies are prepared with healthy storage. Try a smaller limit and open more books. Reopen a recent book and an evicted book.
-- didnt really test this because i dont have a lot of that big books but it seems to be functional
- [X] Clear the cache and compare the displayed reclaimable space with usage afterward. Check a previously read book prepares again with its reading position, bookmarks and notes intact. Directly open a converted book from Notes and from Continue reading.
- [X] Revoke a folder grant or replace a source with different bytes. Try to open the cached book. Re-grant and rescan, then confirm the original book’s history remains associated with the original content.

## Text preferences and passage recovery

- [X] On a TXT book, preview an explicit character encoding and Join wrapped lines. Confirm accented text and paragraph breaks in the reader match the preview. Cancel an edit and verify the previous settings remain. Change a different TXT book and confirm its preferences are independent.
- [X] Save a location and highlight before changing text settings. Reopen after reconversion and check your overall position. Confirm unique passages keep their notes and styling. Where a passage cannot be located unambiguously, check its original excerpt remains in Notes, choose Locate passage, select a replacement, and try both cancelling and confirming.
- [X] Try storage and text controls with Paper and Ink, 150% font size and TalkBack. Check cache usage, selected limit, preview, preparation and errors are understandable.

## Backup and export

- [X] Back up a converted book’s position, TXT options, annotations and custom cache settings. Verify the archive excludes book files and private generated EPUBs. On restore, re-grant the source folder and check the regenerated book, preferences and notes.
- [X] Restore an M7 or M8 backup to a test install. Confirm its library and history open, then scan a convertible file with default preparation settings.
- [X] Export a Reading Profile containing a converted book. Confirm its original format, rating and history are attributed to one book. Check that private passages obey the export choices.
-- havent tested these but confirm through local tests, i wont conduct these tests on my phone

## How does it look?

- [/] On Book details, check the placement, wording and motion of preparation progress and the TXT preview. Does the Read action stay easy to find?
- [X] In Storage, can you tell how much space clearing will free and which limit is selected at a glance?
- [X] In Notes and the reader, can you recognize a passage that needs locating, select its replacement and tell when the change was saved?
-- some design issues already mentioned

Record the file format, device, action and observed result for any failed step. Screenshots are especially helpful for layout or contrast issues.

- add default for new books for all types in the general settings page (the general page should have all the settings in the app in that one place)
