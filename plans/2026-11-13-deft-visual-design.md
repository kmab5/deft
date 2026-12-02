# Deft — Visual Design

*Status: agreed 2026-11-13. **Living document:** everything here can change after the author sees it on a device. Record every change in the Decision log (§20) of `plans/2026-11-13-deft-design.md`.*

Companion to the product spec `plans/2026-11-13-deft-design.md`. The visual reference is `plans/design/preview.html`; when the preview and this doc disagree, this doc wins and the preview gets fixed.

M1–M6 are accepted. Use the [device-reviewed design system](design-system.md) for current interaction patterns, examples and superseding feedback. Dated sections and early sketches preserve the design history. See the [roadmap](2026-11-13-deft-roadmap.md) for milestone status.

---

## 1. Identity in one paragraph

Deft is a kmab product with its own face. From **kmab-brand** (github.com/kmab5/kmab-brand) it takes the ink-dark neutrals, Space Grotesk and Space Mono, square-capped line icons, lowercase labels, and the rule that **colour carries meaning** (kmab's F1-timing tiers). Its own identity comes from what kmab doesn't have: **paper** (a warm light mode), **its own mark** (a closed book with a ribbon), a lighter purple, and a reader with a full shelf of book fonts. The app itself is sans throughout; serifs live in the reader. The result should read as quiet, typographic and precise, with one loud moment: finishing a book.

## 2. Colour

### 2.1 Meaning
Purple is Deft's accent **and** the colour of reading. kmab's tiers map onto reading states:

| Reading state | Colour | kmab meaning |
|---|---|---|
| reading | purple | personal best, current effort |
| finished | green | solid |
| paused | amber | side quest |
| abandoned | muted grey | — |
| not read | dim outline only | — |

These colours drive state chips, the bar under each cover, progress-bar segments, and stats. Purple also marks **personal bests** in stats. Use nothing else for state; never use these colours for decoration.

Material You dynamic colour is **off**, with no toggle.

### 2.2 Tokens
App Appearance defaults to System and also allows Light or Dark.

| Token | Dark (ink) | Light (paper) | Use |
|---|---|---|---|
| `bg` | `#0E0E11` | `#F4F1EA` | screen background |
| `surface` | `#17171B` | `#FBF9F4` | cards, sheets, bars |
| `surface2` | `#1E1E24` | `#EDE9DF` | pressed, inputs, chips |
| `line` | `#2A2A31` | `#DDD8CC` | dividers, outlines |
| `line2` | `#3A3A44` | `#C9C3B5` | strong outlines, not-read outline |
| `text` | `#EDEBE4` | `#17171B` | primary text |
| `muted` | `#9A9AA6` | `#5E5E68` | secondary text, abandoned |
| `dim` | `#66666F` | `#8A8A93` | tertiary text, disabled |
| `accent` / `reading` | `#C373FF` (purple-400) | `#B24BFF` (purple-500) | accent fills, bars, reading, PB, focus |
| `accentText` | `#C373FF` | `#9940DB` (purple-600) | purple text and icons |
| `onAccent` | `#0E0E11` | `#0E0E11` | text on accent fills |
| `finished` | `#3DE08A` | `#2B9D61` (text: `#21794B`) | finished |
| `paused` | `#F5C451` | `#AC8939` (text: `#846A2C`) | paused |
| `abandoned` | `#9A9AA6` | `#5E5E68` | abandoned |
| `error` | `#FF6B6B` | `#C2413A` | errors only |
| `scrim` | `#0E0E11` @ 85% | `#17171B` @ 60% | modal scrims, celebration |

Full kmab tint/shade scales (50–900) for purple, green and amber live in `core/designsystem/Palette.kt`. Values are in the kmab `design-tokens.css`: primary `#B24BFF`, secondary `#3DE08A`, tertiary `#F5C451`. The accent is deliberately one step lighter than kmab's base (author feedback 2026-11-14). In light mode, state colours use shades 600–700 for fills and bars and 700–800 for text.

Contrast: body text ≥ 4.5:1, bars and icons ≥ 3:1 on their background. Verify every pair in a unit test (`ContrastTest`).

### 2.3 Reader themes (separate from app chrome, spec §10.1)
| Theme | Background | Text | Link/accent |
|---|---|---|---|
| light | `#FBF9F4` | `#1B1B1F` | `#7D34B2` |
| sepia | `#F1E7D0` | `#4A3B28` | `#7D34B2` |
| dark | `#17171B` | `#D8D5CC` | `#C373FF` |
| black | `#000000` | `#B8B6AE` | `#C373FF` |

Black theme text is deliberately dimmer to avoid glare on OLED. The reader's bars, sheets and panels take their colours from the **current reader theme**, never from the app theme.

## 3. Typography

| Role | Font | Use |
|---|---|---|
| UI | **Space Grotesk** (400, 500, 600) | **all** interface text, including book titles in the app and celebration words |
| Telemetry | **Space Mono** (400, 700) | numbers, times, percentages, chips, badges, eyebrows, stats |

The app is sans only. Serif type appears only inside the reader. Both are SIL OFL. Bundle them as `res/font` resources, subset to Latin, Latin Extended, Greek and Cyrillic. Other scripts fall back to Android's system fonts.

### 3.1 Scale (sp; line height in brackets)
| Token | Font | Size | Weight |
|---|---|---|---|
| `celebrate` | Space Grotesk | 52 (52), tracking −3% | 600 |
| `display` | Space Grotesk | 32 (38) | 600 |
| `headline` | Space Grotesk | 22 (28) | 600 |
| `title` | Space Grotesk | 17 (24) | 600 |
| `body` | Space Grotesk | 14 (21) | 400 |
| `label` | Space Grotesk | 13 (18) | 500 |
| `cardTitle` | Space Grotesk | 12 (16) | 500, 1 line |
| `mono` | Space Mono | 11 (15) | 400 |
| `monoSmall` | Space Mono | 10 (13) | 400 |
| `statLarge` | Space Mono | 24 (28) | 700 |
| `statMedium` | Space Mono | 17 (22) | 700 |

The scale is deliberately small (author feedback: smaller type); generous spacing carries the hierarchy instead.

Respect system font scaling everywhere in the app chrome. Use tabular figures for all numbers (Space Mono is monospaced already).

### 3.2 Reader fonts (spec §10.1)
Offered, in this order: **original** (the book's own fonts, i.e. publisher default), **Literata** (default), **Source Serif 4**, **PT Serif**, **EB Garamond**, **Crimson Pro**, **Bitter** (slab), **Lato**, **Open Sans**, **Inter**, **Atkinson Hyperlegible**, **OpenDyslexic**, plus any TTF/OTF the user imports. All OFL. Ship regular, italic and bold only (variable files where smaller); subset as in §3. Budget: **≤ 3 MB** for all reader fonts combined (author: as small as possible), checked by a Gradle size assertion. If a font breaks the budget, drop its italics before dropping the font, and say so in the Decision log.

## 4. Shape, space, elevation

- **Corners:** 2dp covers; 4dp chips, inputs, buttons, small badges; 8dp cards, sheets, dialogs. **No pill shapes** anywhere (buttons included).
- **Spacing:** 4dp base. Screen gutter 16dp; grid gap 12dp; section gap 24dp.
- **Elevation:** mostly flat. The author's 2026-11-18 device feedback explicitly gives library book cards a subtle 1dp lift plus a 1dp `line` border, 8dp corners and 8–12dp inner padding. Other settings surfaces use borders/tonal separation. Celebration covers retain their expressive lift (§8).
- **Touch targets:** ≥ 48dp, even where the drawn element is smaller.

## 5. Iconography

- **Material Outlined** vectors from AndroidX Compose Material Icons (Apache-2.0), at 24dp. Use shared aliases in `core/designsystem/icons/` and auto-mirrored directional variants. Do not handcraft action icons. R8 retains only referenced vectors. This replaces the earlier redrawn Lucide grammar following device feedback.
- Outline only. Don't mix filled and outline icons in one group. The single exception: the **favourite heart fills** when on.
- Sizes 16, 20, 24. Pair any icon whose meaning isn't obvious with a label.
- Icon colour follows meaning: `accent` for active/current, `finished` for success, `paused` for non-critical; otherwise `muted`.

## 6. The mark and app icon

- The Deft mark is **(b), a closed book with a ribbon on top**, chosen by the author on 2026-11-14. Geometry on a 128 grid: book outline 66×82 (≈1 : 1.2, a little taller than wide), stroke 11, corner radius 7 (softened, not round), spine line 17 units in from the left edge, optically centred. A filled ribbon (18 wide) hangs from the top edge right of centre, poking 7 units above the top and ending in a notched tail. At 48dp and below, use stroke 12–13 so it holds up.
- Colour (final): **off-white book strokes (`#EDEBE4`) and a purple ribbon (`#C373FF`) on ink (`#0E0E11`)**. On paper: ink strokes (`#17171B`), ribbon `#B24BFF`.
- App icon: adaptive icon (ink background, off-white book, purple ribbon), plus a **monochrome layer** for Android 13+ themed icons. Wordmark: "deft" in Space Grotesk 600, lowercase, set beside the mark only in About and on the landing page.

## 7. Components

| Component | Spec |
|---|---|
| **Top app bar** | `bg` colour, title lowercase in `section`; no elevation; a 1dp `line` appears on scroll |
| **Bottom navigation** | 64dp, `surface`, 1dp top `line`. Five items: books · categories · authors · notes · stats. 24dp outline icon plus `monoSmall` lowercase label. Active item: icon and label in `accent`, plus a **2dp `accent` bar along the item's top edge** that slides between items (smooth, §9). No Material pill indicator. |
| **Buttons** | Primary: `accent` fill, `onAccent` label, 4dp corners, 44dp tall (48dp touch). Secondary: 1dp `line2` outline, `text` label. Text button: `accent` label. Labels lowercase `label`. |
| **State chip** | 4dp corners, `surface2`, a 6dp square dot in the state colour, lowercase `mono` label. Selected: 1dp outline in the state colour. |
| **Filter chip** | Same shape; selected = `accent` outline + `accent` text. |
| **Book cover (grid)** | 2:3, 2dp corners, 1dp `line` outline. Under it: a **2dp bar in the state colour, filled to progress** for books with reading progress. Omit the empty track on unread books. Allow up to two title lines and put the author in muted UI type directly below the actual title. |
| **Generated cover** | When a book has no cover: a block in a tint picked from the title's hash (one of 8 muted kmab tints, stable per book), title in Space Grotesk 600 and author in Space Mono, both left-aligned with 10dp padding. |
| **Badges** | "missing" and "protected": `monoSmall` lowercase on a `scrim`-coloured 4dp tag in the cover's top-left corner. "protected" adds a 12dp lock icon. |
| **Book row (list)** | 56×84dp cover, title (`title`, 1 line), authors (`mono`), state chip, progress as % in `mono`, time read. |
| **Progress bar (detail)** | 6dp, `surface2` track, 2dp corners. Book: one segment. Category/author/series: stacked segments in state colours (finished, reading+paused, abandoned), with a `mono` legend. |
| **Rating** | Ten half-star hit areas over five outline stars; filled portions in `accent`. Number beside it in `mono` ("4.5"). |
| **Sheets** | `surface`, 8dp top corners, 24dp padding; drag handle 32×4dp `line2`. |
| **Dialogs** | `surface`, 8dp corners, title lowercase `section`, body in sentence case. |
| **Snackbar** | `text` on `surface2`, 4dp corners, `accent` action. |
| **Stats tile** | `surface`, 8dp corners, eyebrow in `monoSmall` `muted` lowercase, value in `statLarge`, delta in `mono` (`finished` colour if up, `muted` if down; never red). |
| **Personal-best strip** | A bordered surface groups the records under one heading. Use a purple trophy, muted record names and bold accent-colored values; the book-page notice includes a dismiss button. |
| **Continue card** | Top of books: `surface` card with the cover (48×72), "continue" eyebrow, title, a `mono` line "43% · 2h 10m left", and a 2dp purple bar. Tap opens the reader at the saved position. |

## 8. Celebrations

Setting **"celebrations"** (Settings → Appearance), **on** by default. When it's off, or the system has animations turned off, every celebration falls back to its **quiet version**.

### 8.1 Finishing a book: full-screen, dismiss on tap
The introduction settles into the finished cover and counters, then holds until a tap or the close control. The close control eases in after the introduction. A tap during the introduction skips to the rating sheet. Colours are the vivid ink-mode values in both app themes.
| t (ms) | What happens |
|---|---|
| 0–380 | A **purple field** sweeps across the full screen from the left, with a diagonal leading edge. |
| 300–850 | A **green field** sweeps over it the same way: the reading colour turns into the finished colour, like a timing sector going green. |
| 250–1200 | **Speed lines** (thin ink and paper-coloured bars, seeded per book) race across the whole screen from right to left and fade. |
| 500–1000 | The **cover** rises into the centre, settling from a slight tilt and 0.85× scale, with the app's only shadow. |
| 750–1450 | **Sparks:** ~30 square-capped strokes in purple, ink and amber radiate from the cover and fade. |
| 850–1300 | **"finished."** in `celebrate` (ink on green) rises 18dp into place. |
| 1000–1900 | Three numbers **count up** in Space Mono: time read, sessions, days. |
| 1400–1800 | If it's a personal best, an **ink strip** with purple text slides in across the full width: "personal best · longest book". |
| after introduction | **Hold:** cover, finished label and counters remain. The close control eases in. |
| tap or close | Reveal the book page and the **"how was it?" sheet** (rating, favourite, done). |

Draw the fields, lines and sparks in one `Canvas`, with the cover and text as `graphicsLayer`-animated composables. Hold 60 fps on a mid-range phone.

**Quiet version** (celebrations off, or system animations off): the "how was it?" sheet only, with a one-line "finished." header.

### 8.2 Other celebrations
| Moment | Treatment | Quiet version |
|---|---|---|
| Yearly goal reached | Full sequence, the cover replaced by the goal ring closing; words "goal reached." + "24 books this year" | snackbar |
| Series finished (last book in a Series category) | Full sequence with the series' covers fanned behind; words "series finished." + series name | snackbar |
| Streak milestone (7, 30, 100, 365 days) | Streak burst only, from the streak tile, shown when the reader is closed; "30 days in a row" in `mono` | snackbar |
| Personal best during a session | Personal-best strip only, at the top of the book page after the reader closes | none (the stat is still marked purple) |

If several celebrations happen at once, play only the biggest: series finished > goal reached > book finished > streak > personal best. Mention the others in the finish sheet.

When several personal bests arrive together, fade between their labels and values under a fixed heading. Keep every record available to screen readers. With motion disabled, show the records together.

### 8.3 Personal bests tracked
Longest session, most time in a day, longest book finished, fastest finish (pages per hour, minimum 100 pages), longest streak, most books in a month.

## 9. Motion

**Rule one: smooth.** Every change of state animates: nothing pops, jumps or reflows abruptly. Every animation can be interrupted: retarget from the current value, never restart from the beginning or block input (except celebrations, which a tap skips). Hold 60 fps (120 on capable devices) on a mid-range phone: animate with `graphicsLayer` (alpha, translation, scale), not with layout changes.

| Token | Value | Use |
|---|---|---|
| `short` | 150 ms | chips, toggles, icon state, bar colour |
| `medium` | 250 ms | screen transitions, sheets, nav indicator |
| `long` | 400 ms | shared-element cover → book page |
| `enter` easing | cubic (0.05, 0.7, 0.1, 1.0) | anything appearing |
| `exit` easing | cubic (0.3, 0.0, 0.8, 0.15) | anything leaving |
| `standard` easing | cubic (0.2, 0.0, 0.0, 1.0) | in-place changes |
| springs | damping ratio 1.0 (**no bounce**), stiffness medium-low | drag release, reorder, nav bar indicator |

- Screen transitions: fade + 24dp slide in the direction of navigation.
- Cover → book page: shared-element transition (`SharedTransitionLayout`).
- Lists: item insert, remove and reorder animate (`animateItem`). Drag-to-reorder categories lifts the item with a `surface2` fill, no shadow.
- Progress bars and counters animate to new values; never snap.
- Reader page turn: "none" or "slide" (spec §10.1). Slide follows the finger and settles with the no-bounce spring.
- System "remove animations" on → all durations 0 except crossfades at `short`.

## 10. Haptics

All subtle (`HapticFeedbackConstants`), respecting Android touch-feedback settings:
- long-press selection → `LONG_PRESS`
- confirming a state change (finished, abandoned, paused) → `CONFIRM` (API 30+), else `CONTEXT_CLICK`
- volume-key page turns (setting, **off** by default) → `CLOCK_TICK`
- the moment the celebration burst fires → `CONFIRM`

- committed Back navigation → `CONTEXT_CLICK`; no feedback for cancelled or stale navigation
- rating, favorite and clear-rating choices → `CLOCK_TICK`; no feedback from recomposition
- accepted calendar date → `CONFIRM` (same fallback as state confirmation), sent through the active picker view

Deft confirms the first real nonempty word selection with LONG_PRESS feedback; native WebView feedback was absent on the author’s device. Do not pulse again when the toolbar is recreated or selection handles move. No continuous scrolling or idle-pulse vibration.

## 11. Screens

### M1 device feedback revision — 2026-11-18

The second Samsung S25 FE review overrides the earlier M1 layouts below. Keep the paper/ink palette and bundled typefaces. Restore a flat toolbar: filter icon/current filter at the left, current sort/direction beside it, then the display icon. No separate sorting caption. Filters use checkbox rows, sorting uses radio rows and a direction control, and display uses adjacent icon-led grid/list choices with a three-step size slider. Each layout remembers its size. Popups fit their contents, open fully, scroll when necessary and close with an accessible X. Live changes need no Done button.

Book titles have up to two lines. Author names use the UI face rather than monospaced telemetry. Cover sizes and gutters adapt to the selected density; remove empty progress tracks for unread books. Coverless list thumbnails use a stable tinted initial instead of squeezing the full title into the thumbnail. List status labels sit beside metadata; narrow grid covers use accessible status icons below the image. Focused sheets open fully and scroll when necessary. Reading history remains absent until the reader is implemented.

M1 Settings opens directly to Library settings; restore its category chooser when another real section exists. A compact icon-led rescan action comes first, followed by folder cards with visible **exclude a subfolder** and **remove** actions, two-column file-type controls, and a database/thumbnail/cache storage breakdown. Exclusions are never hidden behind tapping a folder name.

Only running scans occupy inline progress space. New scan results appear in custom bottom notices for about six seconds, extended by Android accessibility preferences; pressing/focusing a notice pauses expiry and then restarts its reading time. Errors share this stackable, dismissible notice queue instead of appearing in the page body. Notices rise and fade, stack movement animates, and historic results do not replay after launch. The action opens a dedicated scan-details popup with named added/updated/restored, skipped/unchanged/duplicate and error/fallback records, relative paths and reasons. The Books overflow retains access to the last report. Detailed records are bounded and any omission is stated.

Animate popup entry and exit, confirmation dialogs, notices, explicit grid/list/size changes, reordering, selection colors and changing folder/exclusion layouts. Keep stable book keys and avoid an entrance animation for every scanned book. Compose motion respects Android animation scaling, including animations disabled. Meaningful outline icons accompany actions; decorative icons have no duplicate spoken label and icon-only controls have accessible names.

Both launcher foreground layers scale the mark to 70% around its centre, leaving more breathing room inside the adaptive icon. Device retesting covers font scaling and TalkBack; unavailable Android 8/9 hardware is recorded as unverified.

The sketches show layout only; the preview shows the look. Labels are lowercase.

### 11.1 books
The early sketch below shows the intended hierarchy. The reviewed Books toolbar has separate filter, sort/direction and display controls with symmetric 16dp screen gutters.
```
┌────────────────────────────────┐
│ books 248                ⌕   ⋮ │
│                                │
│ ▕cov▏ continue                 │
│ ▕   ▏ The Well of Ascension    │
│       ▬▬▬▬▬▬───────            │
│       43% · 2h 10m left        │
│                                │
│ ≡ all books ①      recent ▾  ▦ │  ← filter sheet · sort · grid/list
│                                │
│ ┌────┐   ┌────┐   ┌────┐       │
│ │    │   │    │   │    │       │
│ │    │   │    │   │    │       │
│ └────┘   └────┘   └────┘       │
│ ▬▬───    ▬▬▬▬▬    ─────        │  ← state bar = progress
│ Title    Title    Title        │
│ author   author   author       │
├────────────────────────────────┤
│ ▔▔▔                            │
│ books categ authors notes stats│
└────────────────────────────────┘
```
- **Browse controls** use separate compact popups. Keep filters and sort choices across visits. Browse category membership in Categories. See the reviewed Books and organization patterns in the [design system](design-system.md).
- **List view**: rows with cover, title, author, state and %.
- **Selection** (long-press a book): checkboxes, "n selected" bar with select-all, and a floating action bar: add to category, set state, match edition, ignore.
- **Search** opens a full-width field over the top bar and searches title, author and series as you type.
- Pull to refresh rescans.

Empty, no folders: "no books yet." / "Point Deft at a folder and it will find them." / [add a folder].

### 11.2 book page
Large cover (shared element). Title in `headline`, authors in `mono` (each one taps through to the author page). A state control (segmented: reading · paused · finished · abandoned; "not read" shown only as the initial state). Rating + favourite. Primary button "continue" / "read". Segmented progress bar with % and time left. Sections: categories (with series position "#2"), next in series, read-throughs (a timeline: dates in `mono`, outcome chip), stats tiles (time, sessions, speed), notes (count, tap to open), edition match, file (paths, format, size, badges). Overflow: ignore, forget, edit metadata.

### 11.3 categories / category page
List of category cards: a 2×2 collage of member covers, name (`title`), types as `mono` tags, a segmented progress bar, a rating in `mono` (with "· yours" when overridden). A type filter row of chips sits on top. Category page: header with the collage, the progress legend, rating (override/reset), an ordered member list (series shows "#1, #2, #2.5" in `mono`), drag handles in reorder mode. A "review" dot in `paused` marks suggested auto-fill members.

### 11.4 authors / author page
List rows: name (Space Grotesk 500), `mono` "7 books · 5 finished", mini progress bar. Author page: name in `headline`, the progress legend, books in a horizontal cover row by state, time and average rating tiles.

### 11.5 notes
Keep search visible and group book, colour and type in one filter sheet. Use italic app type for quoted passages and a faint divider before an attached note. In the reader, show a clearly visible fill or underline in the selected purple, green, amber or grey. A colorless note leaves the page unmarked. [Reviewed annotation patterns](design-system.md#m5--selecting-marking-and-finding-passages)

### 11.6 stats
Keep the current date range readable and provide a single range picker for week, month, year, all time and custom dates. Outline finish dates on the calendar. Keep the selected date distinct inside its cell. On a phone, lead the daily breakdown with the date and reading totals, then show books and hours. In landscape, place the date and totals beside the activity list when space permits. A single tap selects a date and shows its totals and titles in an info bar. A double tap or the explicit details action opens the daily breakdown. Tapping an overview metric promotes it into the highlighted card. On Books, the flame beside Search lights up once today qualifies. Group reading totals, goals and personal records by purpose. Pair distribution labels with values so sparse or single-format data is readable on a phone.

### 11.7 year in review
Open the recap full screen with the year selector above a continuous, vertically scrollable recap. Place Customize beside the year controls and PNG sharing in the top bar. Tap a visible overview total to feature it. Allow individual totals and recap sections, including the annual activity heatmap, to be hidden. Remember these choices and apply them to the shared image. Group time, books and pages together, followed by top-rated covers, longest book, most-read author and reading rhythm. On wide screens place the annual calendar beside the overview and highlights. Animate the featured total when celebrations and system animation are enabled. Export the settled digest when sharing. Empty years show a single message beside the year controls.

In Stats’ Year range a compact/expand icon at the right of the calendar heading switches between the month view and a horizontally scrolling annual heatmap with seven labeled weekday rows. In the annual recap, compact mode groups the year into a chronological 10 × 10 heatmap. Each cell represents one percent of the year. In the compact recap, present all enabled statistics together and allow scrolling when large text or a short display needs more room.

### 11.8 reader
Content full-bleed. A tap in the centre reveals two bars, coloured from the reader theme and fading over `medium`:
- **Top bar:** back, book title, then search, contents, bookmark, and **one settings button** (sliders icon). Give the bar at least 72dp height and a distinct control surface. The chapter name belongs above the bottom progress track, opposite percentage or page position; align labels with the track endpoints.
- **Bottom bar:** chapter progress slider with chapter ticks, and one mono line: "ch. 7 of 22 · 43% · 2h 10m left".

**All reading settings live behind that one button** (as in Lithium): a single sheet with three tabs and a sliding 2dp indicator:
- **text:** font row (each name in its own font; "original" first), size a−/a+, line spacing −/+, margins s/m/l, alignment left/justify, hyphenation.
- **theme:** theme swatches (light, sepia, dark, black, + custom), brightness slider, "use system brightness", "follow system day/night".
- **page:** paged/scroll, page turn none/slide, automatic reading control (lower right while enabled), status line, volume keys turn pages, keep screen on.

Every change previews live behind the sheet. Status line (optional): clock · chapter % · battery, in Space Mono 9.5sp at 55% text opacity.

### 11.9 settings
Grouped list, lowercase group headers in `monoSmall` `muted`: library · reader · tracking · goals · appearance (theme, celebrations) · matching · backup & export · storage · about.

**settings → reader** holds every reader setting from the in-book sheet (§11.8), in the same three groups (text · theme · page), plus the ones that only make sense app-wide: imported fonts (add and remove), custom themes (create, edit, delete), the default fit mode and dark inversion for PDF, DjVu and CBZ, and the default brightness. Reader settings are global (spec §10.1), so the in-book sheet and this screen edit the **same values**: a change in either place shows in the other. The in-book sheet is the quick path; settings is the complete one.

**M2 implementation boundary:** Settings now opens a category chooser with Library and Reader. Library includes Ignored books. Book details show metadata, Read/Continue, saved percentage and files, with Ignore/Un-ignore and confirmed Forget in the action menu. The Continue card and reader display real progress only; estimated time, reading states and statistics arrive with tracking. Reader chrome has back, contents, bookmark and one settings button; search, highlighting and notes arrive in M5. Contents contains the TOC and editable bookmarks. Reader bars, sheets and notices follow its selected theme. The eleven bundled font families include regular, italic and bold in WOFF2, plus tiny native subsets for actual font-name previews; their combined size is 1,703,528 bytes. No font face was dropped. Fixed-layout settings appear with their later format milestone.

## 12. Voice and copy

Follow kmab's writing style (github.com/kmab5/kmab-brand, `brand-kit/08_WRITING`). The rules that matter for UI:
- Labels, headings, buttons, tabs and menu items are **lowercase**. Book titles and author names stay exactly as their metadata has them.
- Body sentences (dialogs, empty states) use normal sentence case and a full stop.
- Short sentences. Plain words. A little dry humour in empty states. No exclamation marks, no "Oops", no "Awesome", no Title Case. Use em dashes rarely.
- Say what happened and what to do next. Never blame the user.

### Copy deck
| Where | Title | Body | Actions |
|---|---|---|---|
| books, no folders | no books yet. | Point Deft at a folder and it will find them. | add a folder |
| books, folders but none found | nothing here. | No supported books in these folders. Check the file types in settings. | rescan · settings |
| notes, empty | nothing highlighted yet. | Long-press any passage while reading. | — |
| stats, empty | no sessions yet. | Open a book. The clock starts itself. | — |
| reached the end | reached the end. | Mark it finished? | finished · not yet |
| opening an abandoned book | you set this one down. | Pick up where you left off, or start over? | resume · start over |
| opening a finished book | you've finished this. | Re-reading starts a new read-through. Browsing doesn't count toward stats. | re-read · just browsing |
| protected book | this file is protected. | It's locked with DRM, so Deft can't open it. You can still rate it, sort it and track it. | ok |
| missing book | file missing. | Deft can't find this file anymore. Its history is safe. | ok |
| ignore | ignore this? | It disappears from your library and stats. You can bring it back in settings. | ignore · cancel |
| forget | forget this book? | Its history, notes and rating will be deleted for good. This can't be undone. | forget · keep |
| remove folder | remove this folder? | Its books will be marked missing. Their history stays. | remove · cancel |
| exclusion outside root | — | Pick a folder inside {root}. | ok |
| scan summary | — | added 12 · missing 1 · 0 errors | — |
| celebration: book | finished. | {time} · {n} sessions | done |
| celebration: goal | goal reached. | {n} books this year. | done |
| celebration: series | series finished. | {series} | done |
| celebration: streak | — | {n} days in a row | — |
| personal best strip | — | personal best · {what} | — |

## 13. Implementation notes
- `core/designsystem` holds everything here as Compose code: `DeftColors` (light/dark), `DeftReaderThemes`, `DeftTypography`, `DeftShapes`, `DeftMotion`, `DeftIcons`, and components (`StateChip`, `CoverImage`, `GeneratedCover`, `StateBar`, `SegmentedProgress`, `RatingBar`, `StatTile`, `PersonalBestStrip`, `DeftBottomBar`).
- Celebrations live in `feature/celebrate` (`CelebrationHost` overlay in `app`, fed by a `CelebrationEvents` flow from tracking and stats).
- Screenshot tests (Roborazzi or Paparazzi; Paparazzi needs no device) for every component in both themes, plus `ContrastTest` and the font-size budget check. Update the goldens whenever the author's visual feedback changes something.

### M1 final device-feedback layout revision (2026-11-18)

Library grid/list books are contained cards with subtle lift and padded metadata; grid minimum width grows with system font scale so large text uses fewer, wider columns; empty titles/authors display `<no-title>` / `<no-author>`. Settings uses 16dp gutters, distinct scan/folders/file-types/storage groups, a contained scan-status panel, aligned controls and adaptive rows at large system text. The scanner and library-view format selections remain independent. Reader settings and book detail are revised in M2; source renders in `plans/design/m1-feedback.html` are the foundation reference.


### M2 reader and book-detail revision (2026-11-18)

Book detail has a responsive primary surface: cover and identity side by side, Read/Continue nearby, and truthful saved progress. Description remains readable prose; edition metadata has explicit labels; files occupy a separate outlined group. Narrow or very large text layouts adapt rather than squeeze controls.

Reader settings retains text/theme/page tabs. Typography and paragraph controls use compact aligned groups, visible numeric values and equal-width choices. Appearance shows real theme swatches and separates system day/night selection from custom theme management and brightness. Page behavior and reading toggles form distinct groups. The reader quick panel is bounded and scrolls internally. Settings categories and ignored books share the same spacing, grouping and surfaces as the library settings. All existing controls and destructive confirmations remain available.

The revised screen reference is `plans/design/m2-feedback.html`, using rendered Compose output from the local verification pass.

### M2 complete device-feedback revision (2026-11-19, 0.2.2)

Library search sits below the Books title and refines current format/missing filters without changing the selected sort. Continue remains available as a floating action; the existing book summary hides on downward scrolling and returns on upward scrolling. A separate return-to-top action appears when moving up away from the top. The scroll thumb fades after scrolling stops. Leave enough bottom content padding to reach the final book behind the floating actions.

Book detail places Read/Continue beside the cover, aligned to its lower edge. Large-text layouts may move the identity above that row so the action never squeezes into an unreadable column. The description has its own subtle elevated, outlined surface. Scan-result notices give message, action and close control distinct space. Folder/rescan outlines use consistent geometric curves. Launcher foreground and monochrome artwork use additional inset and a shorter mark.

Reader controls use a compact chapter/progress footer without decorative section ticks. Scrubbing previews the target before committing a jump. Progress can show percentage or a clearly labelled EPUB location count. Contents supports collapsed chapter groups and remembers its position; bookmarks have a clear entry point. Search results navigate to actual passages. The image viewer has only the image and a close action, with pinch zoom and pan confined to that viewer. Normal book pages do not zoom. Idle controls dismiss and center taps toggle them.

The existing text/theme/page settings grouping remains, with publisher-original alignment added alongside left and justified. Font, size, line spacing, margins, themes, brightness and page behavior edit the same persistent global settings in either settings entry point. Launch-last-book appears in app-wide Reader settings. Tracking, ratings/favorite, notes/highlights and other-format reader controls remain at their confirmed roadmap milestones. The full feedback index is `plans/2026-11-19-m2-feedback-coverage.md`.

The complete Lithium settings screenshot additionally informs three Page controls: tap edges to turn pages, fullscreen reading, and orientation (system/portrait/landscape). Defaults retain the current behavior. With fullscreen disabled, the publication and status line reserve system-bar space. The app theme continues to follow Android; sync/backup remain outside this patch, and external links stay closed under Deft's offline policy. Deft has no swipe-open folder drawer to disable.


### M2 device-feedback revision (2026-11-20, 0.2.4)

This revision supersedes the earlier closed-external-link behavior: explicit HTTP(S) link taps show a confirmation naming the actual destination domain, then open the default browser only after confirmation. Deft retains no network permission.

Library content returns to symmetric 16dp gutters, restoring previous grid/list widths. The visible scroll handle overlays cards and takes touch priority only inside its accessible handle bounds. Advanced search options and help occupy one elevated card aligned to the field in both library and reader. Scan details sits directly under completion text within the notice text column; dismissal keeps its independent accessible target.

Reader edge taps use 35/30/35 proportions. Slow drags past halfway settle on exactly the adjacent page. The title uses titleLarge typography, the footer reserves 12dp above the chapter label, and fullscreen content gains 8dp top space. Search results identify the nearest preceding contents section and actual EPUB page position. Images open on a native, bounded raster/SVG surface with focal pinch zoom, pan, a close action and visible failure recovery. Back consumes outgoing-screen repetitions and cannot pop past the library root.

Updated Compose renders are linked in `plans/design/m2-feedback.html`. These are local Android layout/render checks; phone-specific gestures and system browser behavior remain device-checklist items.


### M2 accepted final polish (2026-11-20, 0.2.5)

Reader title now uses the 22sp headline token (titleLarge maps to Deft's smaller 17sp title token). Footer top spacing becomes 16dp. The 12dp circular progress thumb is centered inside a full-height 32dp slot, matching the track slot; this avoids Material 3 top-aligning the smaller dot inside its minimum-height wrapper. The visible track stays 3dp. Text, Theme and Page settings gain labelled icons and horizontal swiping in both reader and app settings; vertical scrolling and horizontal value sliders retain their own gestures.

Library grid titles use their actual one/two-line height, removing the reserved blank line above authors for short titles. Scan notices retain accessible actions with less bottom padding. Scan notification permission is an elevated control with bell/bell-off state that refreshes after returning from Android settings.


### M3 tracking surfaces (2026-11-20)

Book details gains grouped cards for reading state/assessment, private review and read-through history. State/date changes and history deletion use focused sheets with explicit confirmation for destructive history changes. Missing and Protected books keep these controls. Session rows identify browsing distinctly; reading summaries exclude it. Use the existing state colours, 48dp targets and animated resizing without restoring the earlier vertically stacked ungrouped layout.

Books uses actual read-through-derived states in existing cards and compact filter sheets. Tracking settings joins the existing category chooser with independently editable reflowable/fixed idle timeouts (1–60 minutes or Off), a quiet-indicator toggle and a clear minimum-session explanation. Appearance exposes celebrations. The finish flow follows §8.1 with real book cover/counters and a rating/favorite sheet; disabled celebrations or system animations use the quiet sheet. No invented statistics or personal bests appear before M6.

The M3 rendered reference is `plans/design/m3-feedback.html`; device acceptance remains recorded in `plans/m3-test-checklist.md`.

### M3 first device-feedback revision (2026-11-20, 0.3.1)

The book assessment card uses a direct state selector and favorite heart, an aligned rating group and consistent padding. Private review has one clear edit action. History groups each read-through outcome, dates and totals, with secondary management in a menu and calendar date selection. Heart state changes have a small pop in either direction. Half-star fill shares the outline geometry.

The full finish celebration holds its final composition until tap or close; the close control eases in after the introduction. Quiet mode and disabled system motion still go directly to the rating sheet.

Reader status uses three aligned areas: page left, optional reading/paused state centered, clock and battery right with a charging bolt. At large text the side labels may wrap within their columns without overlapping the center. Disabling status details still allows the separately enabled tracking indicator to remain centered. Notices align text, icon and close vertically.

Settings titles gain 8dp vertical padding on each side. All switches use a visible off thumb and distinct track/outline in the active palette. Appearance offers System, Light and Dark for the app independently of reader themes, and celebrations. About shows the installed version, GPL license, source, author and offline privacy statement. Tracking exposes a 30-second default minimum, editable from 1 to 300 seconds, explained as applying to new sessions.

### Final M3 device polish — 2026-11-21

Ratings group five stars in one compact adjustable control alongside clear and favorite; avoid wide isolated star gaps and detached hearts. Reading-state choices wrap at their content width with distinct semantic colors, icons and a selected marker rather than full-width centered rows. Keep 48dp targets and large-text wrapping. Timer fields and their Apply action share a row, with validation below. About uses the kmab profile link and adjacent icon-led source/GPL actions.

Idle readers show a very translucent theme-aware film and faint centered `idling` label. Its slow pulse stops with reduced motion; one touch removes it and resumes at the existing page. Fade changes smoothly, consume the wake gesture, and never obscure overlays or count idle time.

### M3 follow-up — 0.3.3

Use a visible black idle film (38% opacity) in every reader theme, with a faint pulsing label in the reader’s ink color. Keep the consumed wake gesture and idle accounting unchanged.

### M4 organization — 0.4.0

Enable Books, Categories and Authors in the bottom bar; keep future Notes/Stats
destinations hidden. Categories use outlined, subtly lifted cards with a custom
local cover or up-to-four-cover collage, type labels, state progress, rating and
review indication. Group/filter/list-grid choices persist. Detail separates the
category identity and controls from member rows; focused sheets handle edits,
types, ordering and merges. Decimal positions belong to Series; non-Series
manual order supports drag handles and explicit up/down controls.

Computed ratings display one decimal and remain distinct from a personal
override. Abandoned remains an unresolved part of the state breakdown. Author
pages group books by state and show complete coauthor credit; book-page links
retain the metadata's credit order. Bulk Books selection uses an accent border,
checkmark, count and one clear Add to category action.

Keep 48dp controls, wrapping actions, keyboard-safe sheets and animated list
placement. Mutation errors use the existing bottom notices, including within a
modal sheet. Local renders are linked from `plans/design/m4-organization.html`;
the device review remains `plans/m4-test-checklist.md`.
### Idle label visibility — 2026-11-22

Use a 55% black idle film. Center a full-width black strip with 16dp vertical padding; its combined opacity pulses slowly from 55% to about 87% with a white label at 65–100% opacity. With animations off, retain the fully dark strip and fully visible label. Preserve consumed wake gestures and tracking behavior.

### M4 device review — 0.4.1

Separate create/manage actions from browse controls. Use icon-led filter, sort
and display controls with persistent selections. Category cards and member rows
show covers; members also have a grid. Keep ordering/reorder visible by the books
heading. Group compact ratings and reset together; make suggestion review a
separate section. Category editors group fields/types/cover and anchor save/cancel.
Add-book rows show cover and metadata, with a fixed tick confirmation and count.

Books selection uses a compact count with accessible full selected-count text,
clear/select-all icons and an add action. Top menus share the same border, icons
and choices. Scan notices distinguish status from counts and put their details
action in a separate footer, above the actual bottom-navigation height. Swipe
between the three working tabs with directional transitions, preserving vertical
and child horizontal gestures. Device feedback overrides previous category filter
placement in Books; categories are browsed in the Categories tab instead.

### M4 layout refinement — 0.4.2

Organization browsing uses consistent search insets and an aligned compact row
for filters, sort/direction and optional display. Secondary filters belong in
labelled sheets rather than uneven rows of long buttons above the results.
Actions align to their visible filled/outlined surfaces. Rows adapt to available
width and system text size; preserve 48dp touch targets and meaningful spacing
when controls wrap. Search and browse controls must leave usable scrolling room
in narrow landscape and with the keyboard open.

Category identity/progress is separate from its member actions. The rating
summary states the exact effective value and whether it is the book average or a
personal override; it opens a focused draft editor with save/cancel and restore
average. Add books is the primary action in the member section, alongside a
coherent ordering/reorder/display toolbar. Category management is clearly named,
with merge/delete confirmations retained. Preserve the accepted suggestion-review
panel and scan-notice design.

### M4 acceptance — 0.4.3

The category filter's group-by-type control uses the shared `DeftSwitch`, matching
Settings: off-state thumb uses `colors.text`, track uses `colors.surface2`, and
outline uses `colors.muted`. Preserve this contrast in both palettes. M4 is
accepted; build `v0.4.3-2` adds CI publication without changing this design.

### M4 addition — 0.4.4 category selection

Long press a category card to select it; show an accent outline and checkmark in
both list and grid, with all grouped appearances reflecting the same selection.
Keep an animated selection bar above the scrolling list: clear, count, select all
visible, and an icon-labelled actions menu. Preserve the existing browse controls.
Back dismisses the active modal before clearing selection. Search and filters
remove hidden items from the selection; sort, layout and grouping preserve IDs.

Add/remove types uses wrapping type chips with a pinned apply button. Merge uses
a searchable destination sheet with type/book-count/ID subtitles to distinguish
duplicate names, followed by confirmation. Delete confirms the selected count and
explains that books/history stay and auto-fill may recreate source Series. Disable
repeat operations while saving; show failures through the existing bottom notices.

### M4 addition — 0.4.5 Books category picker

In Books selection → add to category, keep search above the independently scrolling
category list and an icon-labelled create category action below it. Both stay
visible with long lists and large text. Keep the same action when no categories
match. It opens the existing category editor with fixed Save/Cancel actions;
saving assigns the selected books, while Cancel returns to the picker.

### M5 notes and annotation editing — 0.5.0

Notes becomes the fourth working top-level tab with the same settings/scan menu
and swipe behavior as the library tabs. Keep search visible, with compact labelled
book/color/type filtering and an explicit reset. A bounded list uses each passage's
3dp color rule, an italic excerpt in the shared app font, note body and secondary
book/location metadata. This follows the later app-sans decision; reader-family
name previews are not fonts for arbitrary note passages.

Book detail has details/notes tabs using the same notes components. Missing-file
entries stay readable, editable and exportable with a clear badge. Each color has
a textual name and selected indication, including none. The shared editor keeps
save/cancel accessible above the keyboard and through large-text/landscape layouts;
errors use existing bottom notices. Cancel does not commit a draft. Explicit
Delete is confirmed. In the reader, colored passages use a soft 24% fill and
colorless notes have no fill. Selecting text alone makes no saved annotation.

The 0.5.1 device revision consolidates filters in one sheet. Keep the applied filter count and values visible beside the results. Book selection supports title and author search. Give type and color choices text labels, and show only colors applicable to the selected type. Keep Done reachable in landscape and at large text sizes.

In 0.5.2, annotation colors are independent of the reader theme accent. Use a stronger fill or an underline under the selected words. Show a faint divider when a colored passage has an attached note. The selection toolbar follows the visible selection in continuous mode.
