# M6 device checklist · Deft 0.6.1

Install the signed `deft-0.6.1.apk` over 0.6.0. The checked items below record the original device review.

## 0.6.1 retest

- [ ] In Stats, switch between week, month, year, all time and a custom range. Compare a quiet week to a busy month. Inspect a calendar day and the distribution values. Check the range, units and selection remain readable in Paper, Ink, landscape and large text.
- [ ] Check goals and records, then open year in review. Move through a populated year, choose an empty year and return to Stats. Try the same controls with TalkBack.
- [ ] Open a book and check the space above time read and below completed reads. Beat a personal record and return to the book. Check the record name and value, dismiss it, and verify it stays dismissed. Finish a book with several records and check the rating controls remain reachable.
- [ ] In reader settings → Page, enable automatic reading. With the reader bars hidden, use the bottom-right control to start. Open the bars or settings, wait, and hide them again. Check that reading pauses and resumes from the same passage. Explicitly pause and check that hiding the bars cannot restart it.
- [ ] Repeat in both scroll and paged modes. Try measured pace and a custom interval. Read across a short chapter boundary, then reach the end of the book. Check the last position, stop control and end behavior.
- [ ] Background the reader or lock the phone during automatic reading. Check it stays paused when you return. Disable automatic reading in Page settings and confirm the floating control disappears.
- [ ] In a book with a suspicious reading speed, compare its estimate after the upgrade. In a fresh session, read normally, jump far ahead with the slider, jump back via Contents, then read normally again. Close and check speed, ETA and fastest-finish records. Repeat with auto-scroll/page turns and confirm they do not count as manually read pages.

## Original 0.6.0 review

## Upgrade and navigation

- [X] Confirm books, sessions, read-throughs, ratings, categories and notes still appear after updating. Open Stats using its tab and by swiping from Notes. Return to Books, send the app to the background, and reopen it.
- [X] Verify the Stats overflow opens settings. Check the layout in Paper and Ink, landscape, and large system text. With TalkBack, select a date range and inspect values in the heatmap and charts.
- [X] In a range with no reading, check that the empty state offers a sensible way forward, settings still open, and no fabricated records or reading speed appear.

## Reading statistics

- [X] Read a few positions manually in an EPUB and close it after the minimum session duration. Check the book's sessions, total, average duration, reading speed and estimated time left. Open a book with little history and check the estimate when overall speed and a book length are available.
- [X] Browse a finished book using **Just browsing**. Verify the session appears in its history and the aggregate reading totals stay the same. Repeat with a visit shorter than the minimum duration.
- [X] Compare week, month, year, all time and an inclusive custom range. Check daily heatmap cells, finishes by period, hour and weekday distributions, format, length, rating, abandoned rate, pages and speed against your own library.
- [X] For any existing session crossing local midnight, compare the two calendar dates and their day totals. Change device time zone, reopen Stats and confirm previous sessions retain their recorded local dates. Restore the original zone.
- [X] Finish a second read-through of a book and check its completed-read count and the period finish count. Ignore and then restore a test book and verify the aggregate adjusts both ways. A missing file should retain its history.
- [X] Check a category, a Series and an author page. Compare finished/total, time read, average book rating and state breakdown with their member books. Try a category with its own rating override.

## Goals, records and year in review

- [X] Open Settings → Goals from Stats. Enable a yearly books target and a daily minutes target, then edit, leave, reopen and restart. Check progress and yearly pace. Turn each goal off independently.
- [X] Change Settings → Tracking → streak threshold. Compare current and longest streaks before and after changing it. Return the threshold to one minute.
- [X] Open **year in review**, choose a calendar year with history, and move through totals, top-rated covers, longest book, most-read author, busiest month and favorite time of day. Try a year without reading. Back should return to Stats.
- [X] After beating a previous reading record, close the reader and inspect the personal-best strip. Check the six records in Stats, including the 100-page minimum for fastest finish.
- [X] Set the yearly goal one above the current finish count. Finish the last unread book of a Series. Check that the series takes precedence, the finish sheet mentions other achievements, and rating/favorite actions still work. Rotate during the celebration and dismiss it.
- [X] With celebrations or system animations off, repeat a milestone. Check the quiet feedback. If your history reaches 7, 30, 100 or 365 qualifying days, check the streak milestone on leaving the reader.

## EPUB auto-scroll

- [X] Switch an EPUB to continuous reading. Open auto-scroll, choose a custom number of seconds per screen, start it and explicitly stop it. Check the custom interval survives reopening. Try an empty value and the allowed limits.
- [X] After qualifying manual reading, start at measured pace. In a book without its own pace, try overall pace. With no measurements, the custom setting should still work. With a measured pace, check time left in the reader progress controls and while previewing a new position.
- [X] Start again and test a touch, manual scroll, selection, a reader overlay, backgrounding, rotation and screen-off. Each should stop movement and require another explicit start.
- [X] Let auto-scroll reach a chapter boundary and the end of a book. Check the position on reopening and verify automated movement cannot keep the idle timer alive, increase your manual pace, or simulate a manual page turn.
- [X] Repeat a normal manual reading session after stopping auto-scroll. Confirm time and manual position changes still count. Recheck ordinary paged reading, text selection, bookmarks and highlights.

## Acceptance

- [ ] M6 accepted for merge into main.

### Feedback

- most of the technical and mathematical stuff works fine, but the design needs work almost all over the newly added items:
-- the entire tab of stats needs work: the filters dont look good or intuitive, the orientation and coloring of EVERYTHING on this tab needs work, same as the reactivity of components
-- move the autoscroll button from above the progress bar into the page settings and make it a toggle, on toggle, on the reading screen, on the bottom right will appear a floating button for the autoscroll control. tapping on the screen should pause the autoscroll (i.e. when the title and progress bar are visible and when the settings are open) and it should resume autoscrolling when the title and progressbar are hidden
-- auto scroll stops automatically on new chapters
-- add auto scroll/page turn for paged mode as well
-- some vertical padding in the book page above "time read" and under "completed reads"
-- the personal best notifications design needs serious work as well
-- there are some ridiculous reading speeds in some books that i believe came from seeking from the progress bar/table of contents
- i have pasted screenshots and screen recordings to help you with the design issues. focus mainly on the screen recording as i tried to capture all the design flaws. most everything needs to be overhauled so make sure to pay attention there
