# M8 device checklist · Deft 0.8.4

Use the signed release APK as an update to your current Deft install. Record the Android version, device, file and physical page with any failure. A screenshot of the open View sheet helps reproduce rendering issues.

For the generated 512-page PDF and RTL comic with a damaged page, run `python scripts/m8-fixtures.py /path/to/output` and copy the two files to a library folder. The PDFium [encrypted PDF fixture](https://raw.githubusercontent.com/ramit9d/pdfium-cmake/72a16918433dbcea43271c8023a463593f31b1d1/testing/resources/encrypted_hello_world_r6.pdf) opens with `hôtel`. The DjVu smoke fixture is `doc/lizard2002.djvu` in the pinned DjVuLibre source archive.

## 0.8.4 device retest

- [X] In fullscreen on the Galaxy S25 FE, tap the middle of a page twice. The Android clock and notifications should appear above the title, then hide with it. Repeat after closing View, after returning from another app and after the toolbar times out.
- [X] Tap a colored note marker and choose Edit. Change its text and color, save, then reopen the marker. With two notes at the same spot, edit just one. Cancel a second edit and confirm that both notes retain the expected text, color and position.
- [X] Disable the reader-wide playback shortcut. Start playback from View, pause using the corner button, then tap the same button to resume at the chosen speed. Repeat with the shortcut enabled.
- [X] In Paged mode, toggle **Page turn animations** and compare swipes, edge taps and timed turns. Try a right-to-left comic and reopen the book to check persistence. In either Continuous direction, confirm the switch disappears and dragging and flinging still work with either saved setting.

## 0.8.3 device retest

- [X] In *Algorithms in a Nutshell*, enter **Side Story** in View, then try it from Navigate → Go to page. Both should lead to file page 19 of 344. Try **Page 16** (the PDF’s embedded label), **file page 19**, a partial contents title and an unknown name. Confirm repeated labels offer distinct destinations and Back to previous position works.
- [\] With fullscreen enabled, tap the center of a fixed-layout page. Check that the Android clock and notifications appear with the title and hide together on the next tap or after timeout. Repeat after closing View, dismissing the keyboard and returning from another app. With fullscreen disabled, check the system bars remain available.
-- not working, i tap, the title bar appears, the notification doesnt.
- [X] Add spot notes in different EPUB highlight colors. Check their dots, tap each, change a color, rotate and reopen. Check an existing note, dark theme, inverted pages, Notes and a backup round trip.
-- add an edit button when displaying notes from the points on the page
- [/] In View, find auto-scroll, change speed, start, pause and resume. On a zoomed text page, try horizontal line-by-line playback in each reading direction. Check the horizontal sweep speed and vertical advance. At normal zoom check normal playback still works.
-- pause button disappears entirely when pausing, it should stay there
- [X] Choose horizontal continuous reading in a multi-page comic. Scroll across a boundary in both reading directions, jump to a page, reopen and compare position. Switch between horizontal, vertical and paged modes.
- [/] Enable and disable scroll animations in View. Compare page changes, confirm direct dragging follows your finger, and check the saved setting after reopening.
-- scroll animations appear on continuous page display? doesnt make sense, there are no animations on continuous displays, only on paged views

## 0.8.2 device retest

Install over 0.8.1 with the same folder grant. The completed checks below retain the results from the Galaxy S25 FE.

- [X] Return to the PDF around chapter 44 from the recording. Scroll slowly until two pages share the screen. Stop at several offsets and check text sharpens across the entire visible area. Repeat after a pinch zoom, after inversion and in a CBZ.
- [X] Open *Classical Mechanics* and visit file pages 2, 4 and 14, then the final page. Compare each result with the previous error screens. In the damaged CBZ fixture, check that a genuinely damaged page still offers Retry and Next.
- [X] In View, switch among fit page, width and height. Tap zoom in and out several times. Check the percentage updates while View stays open. Check the controls on a narrow screen and at 150% font size.
- [/] Type a physical page in the View field and tap the arrow or keyboard Go. Try a printed page label, a repeated label and an invalid entry. Confirm the destination and the return-to-previous-position action.
-- the printed labels and the contents labels arent working but the numbers work (check screenshots), unless i misunderstood what you intended
- [X] Put two notes at distinct points on a PDF, including near a margin. Reopen without selecting a note. Tap each marker, zoom and rotate, and toggle cropping. Check that notes stay with the same content and a whole-page note adds no marker. Try two notes at the same spot and open them with TalkBack.
-- allow putting colors on the notes dots, same as the epub highlighting
- [X] Enable auto-scroll in Reader settings. In a PDF, CBZ and DjVu, use the lower-right play control, select a speed with the slider, and start. Compare slow and fast, pause, try manual navigation, and background the app. Check continuous and paged modes, and that an automatic turn adds no manual pace sample. Check the EPUB speed slider too.
-- put the autoscroll controls in the in-book settings as well
-- im not sure about the concept but for zoomed in books, allow in line scroll? like it scrolls horizontally with its own speed and after it finishes the scroll, it goes down one "line" whose size is determined by the vertical scroll speed? if this is viable and useful (i will trust your judgement), implement it.
-- for continuous form of reading, allow horizontal continuous form (this is esp good for comics)
-- add scroll animations (obviously can be turned off in in-book settings) for scrolled reading
- [X] Open one of the HTML downloads with a PDF extension. Compare the explanation with a copy exported using a browser’s Print → Save as PDF command.
-- tapping the center of the screen to show the title doesnt show the notification bar of the phone, make it do so, when tapping, the title and the notification bar of android should be shown and hidden

## 0.8.1 opening retest

The marks and review notes below record the 0.8.0 test on the Galaxy S25 FE. Start here after installing 0.8.1 over that build.

- [X] With the same folder grant and no rescan, open a previously failing PDF, CBZ and DjVu from Book details. Check that the first page renders, then turn a page.
- [X] Open both supplied scans, *Classical Mechanics* (.djvu) and *Stochastic Methods in Quantum Mechanics* (.djv). Jump farther into each, leave the reader, and reopen from Continue reading.
- [X] Open the password sample, retry an incorrect password, then enter `hôtel`. Move a separate test file away and check that Deft still reports the unavailable file.
-- tried with the pdf in the feedback folder, password is 123abc
- [X] Rescan the folder from the screenshot. Open `C1BxaOC0-IS.pdf` and confirm 92 pages. `Her.pdf` and `Amharic-Proverbs-In-Amharic.pdf` should report a web page saved as a PDF. The Clean Code, 3D for iPhone and Sams Visual C Sharp files should report damaged or undecodable PDF data. Scan again and confirm the same unchanged failures are skipped.
-- and why is it not rendering a webpage saved as a pdf? is it not a pdf at the end of the day?
- [X] Once opening works, run the previously blocked navigation, notes, tracking and recovery checks below.
-- there is some issues with the rendering of pdfs and cbzs, some squares are blurred when scrolling, refer to screenshots and screen recordings.

## Library and opening

- [X] Rescan a folder already indexed by M7 with a PDF or comic. Check its extracted title, author, cover and page count. Existing books retain their ratings, overrides, categories and history. Repeat the scan and check the book count stays stable.
- [X] Open one PDF, one .djvu/.djv scan and one CBZ from Book details. Return to each through Continue reading. Disconnect from the network and repeat. The source files should have their original modification times.
- [X] Open a password-protected PDF. Cancel once, try a wrong password, then unlock it. Reopen after leaving the reader and confirm the password is requested again. An unsupported protection scheme should be labelled Protected.
- [X] Remove the selected file’s SAF access or move it, then try to open. Check the error and Back action, reconnect/rescan, then reopen without losing history.

## Navigation and appearance

- [X] Start a new PDF and DjVu. Both default to continuous fit-width, original colors and uncropped margins. CBZ starts in paged fit-page. Tap to show and hide the toolbar. Find Contents, Notes, View and Fit page without leaving the reader.
- [X] In continuous mode scroll slowly across a boundary. The lower page becomes current when its top edge reaches the center, including with pages of unequal height. Scroll back and repeat after rotation.
- [X] Compare fit width, fit page and fit height. Pinch and double-tap to zoom. At zoom, drag to a page edge, lift and swipe again to turn. At fit-page one swipe turns. Check both reading directions and ensure a newly turned page starts at its reading edge.
-- the zoom in and out could be done on the same line as the fit page... buttons with icons, use adaptive sizes, and it might be better to show the zoom amount in the first place
- [X] In Settings → Reader → Page, change the opening mode and fit for new CBZ books. Open a new comic that declares RTL. Change the global defaults again, then reopen the first comic and check that its own settings and direction survive.
- [X] Enable margin crop on a page with asymmetric white margins and on a nearly blank page. Toggle inversion independently of Paper/Ink. Restore original margins and colors. Close and reopen, and check another book keeps its own settings.
- [X] Stop in a zoomed detail, rotate and reopen. Check the same physical page and recognizable detail remain visible at either orientation.
- [X] In the 512-page fixture, open Contents, jump to the sample and return to the previous position. Try a Roman label, a repeated printed number and a physical page number. Compare the displayed label and file-page count.
-- for the go to page button in the settings, add a input bar right there and clicking the button to the right of the input bar should move to that page, instead of opening its own prompt.
- [\] Scroll and fling through widely separated sections of the large PDF and a scanned DjVu. Inspect small print while zoomed. Check for steady scrolling, clipping, stale tiles, memory failures and visible recovery after a fast jump.
-- i already mentioned blurry and not rendered squares in some parts but this occurs regularly not only on large files or after rapid scrolling, specific scroll points make certain squares blurred and not render
- [X] In the RTL comic, confirm the first three pages have one, two and three stripes. Their archive entry names are 1, 2 and 10. Switch direction manually and reopen. The damaged fourth page should offer Retry and Next page. The fifth must remain readable and keep its number.
-- works fine, however the classical mechanics djvu has a LOT of erroring pages, is it actually that corrupted or is there some issue with the apps rendering

## Notes, tracking and recovery

- [X] Bookmark a physical page. Add one whole-page note and two notes pinned to different spots on that page. Reopen each from Notes. Check the target after zooming, rotating and toggling margin crop. Delete one and verify the others remain.
-- show spots where there are notes on the pdf even without opening the note (like a highlight point, that doesnt interrupt reading but is still visible and the user can open the note from that point)
- [X] Open a fixed-layout book at page 200. Read through to 201. Compare the read-through and Stats. Zoom, pan, revisit Contents, retry a damaged page and return from a jump. Those actions should add zero pages to pace.
- [X] Exercise the fixed-layout idle timeout, resume after idle, switch apps and lock the screen. Verify time spent in the background does not accrue. Finish the book, reopen for browsing and try a separate reread.
- [X] Export a Reading Profile with and without private notes. Check the physical anchor, optional coordinates and per-book view preferences. Restore an M8 backup and reconnect its folder. Check that notes open and settings match.
- [X] Restore a backup made by M7 on an isolated install. Confirm book counts, notes and reading history; open a fixed-layout book and save a new note. Existing EPUB reading, bookmarks and Continue reading should still work.
- [X] Repeat the main controls at 150% text, in Paper and Ink, and with TalkBack. Navigate, zoom/reset and add a whole-page note using labelled controls.

## Review notes

Device and Android version: samsung s25 fe, android 17

File, physical page, action, expected and actual result:
- add autoscroll to each of them, but not based calculated reading speed, based on a scale the user can pick. same pause play button in the bottom right corner, same behavior as the one in the epub reader. also instead of a number input, make it a slider input for the speed.