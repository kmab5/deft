# M6 device checklist · Deft 0.6.2

Install the signed `deft-0.6.2.apk` over 0.6.1.

## 0.6.2 retest

- [ ] In Stats, find a day you finished a book. Tap once to see its titles and reading totals in the info bar. Double-tap to inspect the day's books, hours and pages. Try a day with several finishes and a day without reading. Open Today and another date using the accessible controls.
- [ ] Tap each overview metric. Check that the selected metric becomes the large card and its icon, value and unit match. Compare the streak with the badge beside Books search before and after qualifying today.
- [ ] Finish a book and inspect the personal bests at large text. The achieved values should stand out from their labels.
- [ ] In Settings → Tracking → Reset statistics, select a counter and cancel. Confirm its value survives. Reset one counter and verify the others survive a restart. With disposable history, try Select all. Check historical session entries, book statuses and goal targets, then read again to start the counters.
- [ ] In both EPUB modes, enter an interval above five minutes. Start, wait for the pause button to fade, show and hide the bars, and check the button moves above the slider and remains reachable. Seek and use the compact return action. Try large text and TalkBack.
- [ ] Open year in review. Customize the featured metric and optional sections, change year, rotate, and reopen. Share the recap as an image and compare the year, totals, theme, and visible sections to the screen. Back should return to Stats.

## 0.6.1 retest

- [X] In Stats, switch between week, month, year, all time and a custom range. Compare a quiet week to a busy month. Inspect a calendar day and the distribution values. Check the range, units and selection remain readable in Paper, Ink, landscape and large text.
- [X] Check goals and records, then open year in review. Move through a populated year, choose an empty year and return to Stats. Try the same controls with TalkBack.
- [X] Open a book and check the space above time read and below completed reads. Beat a personal record and return to the book. Check the record name and value, dismiss it, and verify it stays dismissed. Finish a book with several records and check the rating controls remain reachable.
- [X] In reader settings → Page, enable automatic reading. With the reader bars hidden, use the bottom-right control to start. Open the bars or settings, wait, and hide them again. Check that reading pauses and resumes from the same passage. Explicitly pause and check that hiding the bars cannot restart it.
- [X] Repeat in both scroll and paged modes. Try measured pace and a custom interval. Read across a short chapter boundary, then reach the end of the book. Check the last position, stop control and end behavior.
- [X] Background the reader or lock the phone during automatic reading. Check it stays paused when you return. Disable automatic reading in Page settings and confirm the floating control disappears.
- [X] In a book with a suspicious reading speed, compare its estimate after the upgrade. In a fresh session, read normally, jump far ahead with the slider, jump back via Contents, then read normally again. Close and check speed, ETA and fastest-finish records. Repeat with auto-scroll/page turns and confirm they do not count as manually read pages.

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

- on the reading calendar, stylize days a book is finished on differently, and on tap, show what book was finished in the extra descriptions
- tapping once on the reading calendar shows the details of that day underneath the calendar, put it in its own stylized info bar, and if there is other info to be shown, put it there like that
- double tapping a day opens the specific stat details of that day (allow the Today and view of specific days)
- stylize the current streak in the stats tab and put a streak counter on the top bar of the books tab next to the search that is stylized when the streak is extended
- on completion of a book, the post completion prompt asking for a rating and showing the personal bests, in the personal bests sections, the text underneath has no distinction between the stat and the value (unlike in the reading stats in a book page or the personal bests in the stats tab where they are designed well)
- in the reading overview, give some separation between the time read and the other stats underneath it, maybe put them all in their own elevated cards? and when tapping the stats, the main highlighted one switches place with the selected one in a smooth animation, and for each of them, they will have a special design for the main highlighted spot with some custom icon/animation for each that corresponds with what they represent
- allow a way to reset stats in settings, allow the reseting of specific stats or all at once
- while auto scrolling, allow longer durations/speed for auto scroll
- while auto scrolling, after a bit, fade out the pause button on the bottom right corner, it hides some of the content of the Page
- when navigating with the progress bar, there is a huge gap above the "go back to where i was", decrease it
- when tapping the screen and bringing the progress bar, push the auto scroll pause button above the progress bar smoothly, then when it goes down, push back it down, make it responsive to the presence of the progress bar
- i like the new style and design of the year in review but you can stand to style it more and make it even more customizable and responsive. also make it full screen, also add a share button on top right to export the year review as a picture
