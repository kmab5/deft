# M8 device checklist · Deft 0.8.1

Use the signed release APK as an update to your current Deft install. Record the Android version, device, file and physical page with any failure. A screenshot of the open View sheet helps reproduce rendering issues.

For the generated 512-page PDF and RTL comic with a damaged page, run `python scripts/m8-fixtures.py /path/to/output` and copy the two files to a library folder. The PDFium [encrypted PDF fixture](https://raw.githubusercontent.com/ramit9d/pdfium-cmake/72a16918433dbcea43271c8023a463593f31b1d1/testing/resources/encrypted_hello_world_r6.pdf) opens with `hôtel`. The DjVu smoke fixture is `doc/lizard2002.djvu` in the pinned DjVuLibre source archive.

## 0.8.1 opening retest

The marks and review notes below record the 0.8.0 test on the Galaxy S25 FE. Start here after installing 0.8.1 over that build.

- [ ] With the same folder grant and no rescan, open a previously failing PDF, CBZ and DjVu from Book details. Check that the first page renders, then turn a page.
- [ ] Open both supplied scans, *Classical Mechanics* (.djvu) and *Stochastic Methods in Quantum Mechanics* (.djv). Jump farther into each, leave the reader, and reopen from Continue reading.
- [ ] Open the password sample, retry an incorrect password, then enter `hôtel`. Move a separate test file away and check that Deft still reports the unavailable file.
- [ ] Rescan the folder from the screenshot. Open `C1BxaOC0-IS.pdf` and confirm 92 pages. `Her.pdf` and `Amharic-Proverbs-In-Amharic.pdf` should report a web page saved as a PDF. The Clean Code, 3D for iPhone and Sams Visual C Sharp files should report damaged or undecodable PDF data. Scan again and confirm the same unchanged failures are skipped.
- [ ] Once opening works, run the previously blocked navigation, notes, tracking and recovery checks below.

## Library and opening

- [X] Rescan a folder already indexed by M7 with a PDF or comic. Check its extracted title, author, cover and page count. Existing books retain their ratings, overrides, categories and history. Repeat the scan and check the book count stays stable.
- [\] Open one PDF, one .djvu/.djv scan and one CBZ from Book details. Return to each through Continue reading. Disconnect from the network and repeat. The source files should have their original modification times.
- [-] Open a password-protected PDF. Cancel once, try a wrong password, then unlock it. Reopen after leaving the reader and confirm the password is requested again. An unsupported protection scheme should be labelled Protected.
- [-] Remove the selected file’s SAF access or move it, then try to open. Check the error and Back action, reconnect/rescan, then reopen without losing history.

## Navigation and appearance

- [\] Start a new PDF and DjVu. Both default to continuous fit-width, original colors and uncropped margins. CBZ starts in paged fit-page. Tap to show and hide the toolbar. Find Contents, Notes, View and Fit page without leaving the reader.
- [-] In continuous mode scroll slowly across a boundary. The lower page becomes current when its top edge reaches the center, including with pages of unequal height. Scroll back and repeat after rotation.
- [-] Compare fit width, fit page and fit height. Pinch and double-tap to zoom. At zoom, drag to a page edge, lift and swipe again to turn. At fit-page one swipe turns. Check both reading directions and ensure a newly turned page starts at its reading edge.
- [-] In Settings → Reader → Page, change the opening mode and fit for new CBZ books. Open a new comic that declares RTL. Change the global defaults again, then reopen the first comic and check that its own settings and direction survive.
- [-] Enable margin crop on a page with asymmetric white margins and on a nearly blank page. Toggle inversion independently of Paper/Ink. Restore original margins and colors. Close and reopen, and check another book keeps its own settings.
- [-] Stop in a zoomed detail, rotate and reopen. Check the same physical page and recognizable detail remain visible at either orientation.
- [-] In the 512-page fixture, open Contents, jump to the sample and return to the previous position. Try a Roman label, a repeated printed number and a physical page number. Compare the displayed label and file-page count.
- [-] Scroll and fling through widely separated sections of the large PDF and a scanned DjVu. Inspect small print while zoomed. Check for steady scrolling, clipping, stale tiles, memory failures and visible recovery after a fast jump.
- [-] In the RTL comic, confirm the first three pages have one, two and three stripes. Their archive entry names are 1, 2 and 10. Switch direction manually and reopen. The damaged fourth page should offer Retry and Next page. The fifth must remain readable and keep its number.

## Notes, tracking and recovery

- [-] Bookmark a physical page. Add one whole-page note and two notes pinned to different spots on that page. Reopen each from Notes. Check the target after zooming, rotating and toggling margin crop. Delete one and verify the others remain.
- [-] Open a fixed-layout book at page 200. Read through to 201. Compare the read-through and Stats. Zoom, pan, revisit Contents, retry a damaged page and return from a jump. Those actions should add zero pages to pace.
- [-] Exercise the fixed-layout idle timeout, resume after idle, switch apps and lock the screen. Verify time spent in the background does not accrue. Finish the book, reopen for browsing and try a separate reread.
- [-] Export a Reading Profile with and without private notes. Check the physical anchor, optional coordinates and per-book view preferences. Restore an M8 backup and reconnect its folder. Check that notes open and settings match.
- [-] Restore a backup made by M7 on an isolated install. Confirm book counts, notes and reading history; open a fixed-layout book and save a new note. Existing EPUB reading, bookmarks and Continue reading should still work.
- [-] Repeat the main controls at 150% text, in Paper and Ink, and with TalkBack. Navigate, zoom/reset and add a whole-page note using labelled controls.

## Review notes

Device and Android version: samsung s25 fe, android 17

File, physical page, action, expected and actual result:
- Nothing could work as the reader wasnt working at all. on rescanning library, the cover pages loaded but actually opening any file caused an error. refer to screenshots for details. i tried with various pdfs, djvus, and cbzs