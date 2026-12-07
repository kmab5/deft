# M9 device checklist · Deft 0.9.0

Install the signed release over 0.8.4. Keep your existing library. For repeatable samples run `python scripts/m9-fixtures.py <new-directory>` and grant that folder in Library settings. The Kindle samples come from the converter test suite. Use a separate test library or device for the restore checks.

## Scan and open

- [ ] Enable the five new reflowable formats and scan. Confirm both FB2 titles, the author Ada Grey, the Coast series and its index. Check the TXT filename author/title and Kindle embedded metadata. Rescan a folder previously indexed by 0.8.4 and verify existing ratings and history survive.
- [ ] Open UTF-16 and legacy TXT, plain FB2, zipped FB2, legacy MOBI, compound AZW and standalone AZW3. For each, read in paged and continuous modes, use Contents and search, save a bookmark and a note, close the reader, and resume. Check that the reading session belongs to the original book and format.
- [ ] In the FB2 samples follow Arrival’s link to Departure and inspect the inline image. In a real illustrated Kindle book check chapters and images across page boundaries.
- [ ] The flagged AZW should show Protected and explain why it cannot be read. Try categorizing and rating it. Open the damaged FB2 and then a healthy neighbor. Verify that a failed preparation creates no reading time.

## Preparation and storage

- [ ] Tap Read on a large unprepared book. Confirm progress appears on Book details, Back remains available and leaving the page never opens the reader over another screen. Tap again while background preparation is in progress and check only one prepared copy is used.
- [ ] In Storage, toggle background preparation, scan with the phone unplugged and then charge it. Confirm queued copies are prepared with healthy storage. Try a smaller limit and open more books. Reopen a recent book and an evicted book.
- [ ] Clear the cache and compare the displayed reclaimable space with usage afterward. Check a previously read book prepares again with its reading position, bookmarks and notes intact. Directly open a converted book from Notes and from Continue reading.
- [ ] Revoke a folder grant or replace a source with different bytes. Try to open the cached book. Re-grant and rescan, then confirm the original book’s history remains associated with the original content.

## Text preferences and passage recovery

- [ ] On a TXT book, preview an explicit character encoding and Join wrapped lines. Confirm accented text and paragraph breaks in the reader match the preview. Cancel an edit and verify the previous settings remain. Change a different TXT book and confirm its preferences are independent.
- [ ] Save a location and highlight before changing text settings. Reopen after reconversion and check your overall position. Confirm unique passages keep their notes and styling. Where a passage cannot be located unambiguously, check its original excerpt remains in Notes, choose Locate passage, select a replacement, and try both cancelling and confirming.
- [ ] Try storage and text controls with Paper and Ink, 150% font size and TalkBack. Check cache usage, selected limit, preview, preparation and errors are understandable.

## Backup and export

- [ ] Back up a converted book’s position, TXT options, annotations and custom cache settings. Verify the archive excludes book files and private generated EPUBs. On restore, re-grant the source folder and check the regenerated book, preferences and notes.
- [ ] Restore an M7 or M8 backup to a test install. Confirm its library and history open, then scan a convertible file with default preparation settings.
- [ ] Export a Reading Profile containing a converted book. Confirm its original format, rating and history are attributed to one book. Check that private passages obey the export choices.

## How does it look?

- [ ] On Book details, check the placement, wording and motion of preparation progress and the TXT preview. Does the Read action stay easy to find?
- [ ] In Storage, can you tell how much space clearing will free and which limit is selected at a glance?
- [ ] In Notes and the reader, can you recognize a passage that needs locating, select its replacement and tell when the change was saved?

Record the file format, device, action and observed result for any failed step. Screenshots are especially helpful for layout or contrast issues.
