# Deft Roadmap

> **For agentic workers:** This is the milestone map, not a task plan. Before starting a milestone, write its task-level plan as `plans/YYYY-MM-DD-mN-<name>.md` with the superpowers:writing-plans skill, using `plans/2026-11-13-deft-design.md` (the spec) and this roadmap. Then execute it with superpowers:subagent-driven-development or superpowers:executing-plans. M1 is already planned: `plans/2026-11-13-m1-foundation.md`.

**Spec:** `plans/2026-11-13-deft-design.md` — every milestone argues from it. **Visual design:** `plans/2026-11-13-deft-visual-design.md` (+ `plans/design/preview.html`) — every screen, component and animation follows it. Section references below (§n) point there.

**Rule for every milestone:** it ends with an installable app that is better than the previous milestone's, all tests green, CI green, and the design doc updated if a decision changed (add a row to the design doc's Decision log, §20).

**Completed: M1–M9. Latest accepted version: `v0.9.1-1`. Next: M10 polish and first release.**

**Review history:** M1 merged as `v0.1.2-1`, M2 as `v0.2.5-1`, and M3 after its accepted review and final polish. EPUB/library search, image viewing, launch-last-book and navigation refinements shipped ahead of the original M5 boundary. M4 acceptance and final changes are recorded in its checklist. Dated plans and validation reports remain historical evidence; see the [documentation index](README.md) for current guidance and review records.

**2026-11-22 reorder:** data exchange moves from M9 to M7; fixed-layout readers move from M7 to M8; converters move from M8 to M9. Their feature scopes are retained. Planned initial versions are 0.5.0 through 0.9.0 for M5–M9; M10 ships 1.0.0.

## Branching, handover, tagging
1. Work on `feat/mN-<name>` (fixes: `fix/<topic>`), branched from `main`. Push the branch so CI runs.
2. When the milestone's acceptance criteria pass, provide a signed, R8-minified release APK using the persistent Deft release key and write `plans/mN-test-checklist.md`: the roadmap acceptance criteria plus anything risky the milestone touched, as tickable device steps, ending with a **"how does it look"** section for every screen or animation the milestone touched (visual feedback happens here, not at separate checkpoints). Version tags build and publish verified APKs through GitHub Actions; local `./gradlew assembleRelease` remains available for development verification. Give the author the release download/path and checklist in chat. A requested pre-merge revision tag is a handover, not merge authorization. Visual feedback updates the visual design doc + preview and is logged in §20.
3. Merge only after the author explicitly says the checklist passed: `git merge --no-ff` into `main` (merge commit; history is not squashed).
4. Tag every merge to `main` (§3 of the design): milestone → bump B (M1 = `v0.1.0-1`), fix → bump C, build/CI/packaging-only → bump D. Push the tag; CI publishes a formal GitHub Release with a changelog and APK downloads.

---

## M1 — Foundation: scan folders, list books
**Spec:** §3, §5, §6.1–6.4 (incl. excluded subfolders; the `ignored` column exists but its UI arrives in M2), §6.5 (EPUB DRM detection only), §14 (Books screen, Settings → Library), §15 (library tables), §16 (CI, privacy check).
**Delivers:** Gradle multi-module skeleton, CI, versioning (`versionCode` from the tag scheme), the full design system from the visual design doc §2–§7, §9 (colours incl. reader themes, fonts subset + size budget, type scale, shapes, motion tokens, icons, core components, `ContrastTest`, screenshot tests, app icon with mark (b)), Room database (library tables), settings, SAF folder management with excluded subfolders, scanner with content-hash identity, missing/reattach, EPUB metadata extraction (other formats: filename heuristics), Books screen.
**Acceptance:** pick a folder of EPUBs → Books screen shows covers/titles/authors; delete a file → it disappears (visible under "Show missing"); put it back elsewhere → same Book reattaches; same file in two folders → one Book.
**Produces for later:** `BookFormat`, `ContentHash`, `BookRepository`, `LibraryScanner`, `MetadataExtractor` + `MetadataExtractorRegistry`, `AppDatabase` with migrations, `DeftTheme`.

## M2 — EPUB reader
**Spec:** §10.1, §10.3, §11 (bookmarks only), §15 (`currentLocator`, `Bookmark`).
**Delivers:** Readium-based reader shell (Compose host around the Readium EPUB navigator fragment), paged/scroll, themes (Light/Sepia/Dark/Black + custom), fonts (bundled + imported TTF/OTF), size, line spacing, margins, alignment, hyphenation, brightness slider (quick panel + settings default), keep screen on, volume keys, status line, TOC, bookmarks, progress slider, position restore. Reader settings in DataStore (global). "Continue reading" card on Books. Book detail page (visual §11.2 layout; basic: cover, metadata, Read/Continue, file info, Ignore/Un-ignore, Forget). Settings → Library → Ignored books.
**Acceptance:** open any EPUB from the library, change every typography option, leave and come back to the same position; bookmarks persist.
**Produces:** `ReaderLauncher.open(bookId)`, `ReaderPreferences`, `ReadingPosition(locatorJson, totalProgression)`, a `ReaderEvents` flow (page turn, scroll step, selection, visibility) that M3 consumes.

## M3 — Tracking: sessions, read-throughs, states
**Spec:** §8 (all), §9, §15 (`ReadThrough`, `ReadingSession`).
**Delivers:** `SessionTracker` driven by `ReaderEvents` + lifecycle (two idle timeouts incl. Off + the 15-min keep-screen-on safety net, `browsing` sessions, default 30 s minimum adjustable 1–300 s, 30 s incremental writes, screen-off/background end), read-through state machine with all §8.3 prompts, manual state changes and date editing on the book page, ratings (half-star), favorite, review, haptics (visual §10), the finish celebration + quiet version and the `celebrations` setting (visual §8.1), `feature/celebrate`. Books screen state chips become real. Settings → Tracking.
**Acceptance:** fake-clock tests cover every row of §8.3 and every idle/background edge; reading for 3 min with a 6-min idle gap records exactly 3 min.
**Produces:** `SessionRepository`, `ReadThroughRepository`, `BookState` derivation query used by stats and library filters.

## M4 — Categories, types, series, authors
**Post-acceptance addition:** [0.4.4 category multi-select](2026-11-23-m4-category-selection.md) adds long-press selection and atomic add/remove types, chosen-destination merge and category-only deletion. Included in 0.4.5 on main by author request, alongside visible category creation from the Books picker; M5 remains next.
**Spec:** §6.4, §7, §14 (Categories, Authors pages).
**Delivers:** categories (no nesting in v1, non-unique names, types, built-in Series type, manual order, decimal series positions, merge), series auto-fill into auto-created Series categories only (+ merge aliases) with `suggested` flag + review indicator, "Next in series", category/author/series progress with abandoned = unresolved, computed/overridden rating, author pages, author merge/rename, multi-select "Add to category" on Books.
**Acceptance:** scanning a series of EPUBs with `calibre:series` creates one ordered Series category; overriding a category rating and resetting it works; merging two authors combines their books.

## M5 — Highlights, notes, search
**Status:** Accepted and merged at `v0.5.3-1`. See the [task plan](2026-11-25-m5-notes.md) and [device checklist](m5-test-checklist.md).
**Spec:** §10.1 (selection, search, define), §11, §15 (`Highlight`, `PageNote`).
**Delivers:** text selection actions (4 highlight colors plus a colorless/no-highlight choice, note, copy, share, define via `ACTION_PROCESS_TEXT`), Readium decorations, integration/refinement of the in-book search already shipped in M2, per-book notes tab, global Notes screen with filters/search, export a book's notes as Markdown.
**Acceptance:** highlights render on reopen at the same text; selecting text alone creates no persistent highlight. Colorless removes the visible highlight while retaining an explicitly saved note. Deleting the file keeps notes visible on the Notes screen.

## M6 — Stats, goals, year in review
**Status:** Accepted and merged at `v0.6.4-1` with a compact annual heatmap. [Plan](2026-11-30-m6-stats.md) · [device checklist](m6-test-checklist.md).
**Spec:** §13, §14 (Stats).
**Delivers:** pure-Kotlin stats calculators over sessions/read-throughs (timezone-correct per §13), per-book/category/author/series stats on their pages, overall Stats screen with range selector, heatmap, streaks, distributions, goals (yearly books, daily minutes), year in review (visual §11.7), personal bests and the remaining celebrations (visual §8.2–8.3).
**Reader addition after speed metrics:** opt-in auto-scroll for reflowable books, using measured reading speed or a custom interval. Support continuous scroll and paged turns across chapters. Pause while reader controls are visible, stop on explicit pause, background, idle or book end; automated motion never masquerades as human interaction or defeats idle/screen-off protection. Calibrate only from manual reading and expose a manual fallback when speed data is insufficient.
**Acceptance:** golden-dataset tests for every metric, including sessions crossing midnight and zone changes; auto-scroll respects explicit stop and tracking safeguards, without counting unattended automatic movement as reading.

For M7 through 1.0, use the [confirmed M7–M10 decisions](2026-12-02-through-1.0-decisions.md) alongside the milestone summaries below.

## M7 — Data exchange: matching, exports, backup

**Status:** Accepted at `v0.7.3-1` · [Implementation plan](2026-12-02-m7-data-exchange.md) · [Device checklist](m7-test-checklist.md).
**Spec:** §12 (all).
**Delivers:** `data/matching` (Open Library only for 1.0, Google Books deferred indefinitely, optional Hardcover tracking sync scheduled after 1.0 with offline Deft edits taking priority), single and bulk matching UI, "Use matched metadata", cover download; Goodreads-format CSV export (verify against current Goodreads/StoryGraph/Hardcover import docs); Deft Reading Profile JSON + committed `plans/deft-profile.schema.json` + sample; backup zip + restore with migration and folder re-grant checklist; optional weekly auto-backup.
**Dependencies:** library metadata and identity (M1), reading history/assessments (M3), categories/authors (M4), notes/highlights (M5), and stats/goals (M6). Matching/export does not open a renderer or invoke a converter. Backup covers persisted app data and user-owned custom assets, excluding source book files and rebuildable caches. Scanned formats without readers remain valid metadata/export records. Neither M8 nor M9 is required.
**Acceptance:** golden-file tests for CSV/JSON; backup → wipe app → restore → rescan restores everything supported at this milestone, including notes, goals, custom covers and fonts; matching/export handles missing books and scanned formats that cannot yet be opened; network isolation test still passes (only `data/matching` has HTTP).
**Produces for later:** versioned export/backup contracts and restoration/migration fixtures. M8/M9 extend these for their persisted additions and prove that older M7 backups remain restorable; they do not require completing all reader engines before M7 ships.

## M8 — Fixed-layout viewer: PDF, CBZ, DjVu
**Spec:** §5.3 (`PageSource`), §10.2, §6.5 (PDF encryption vs password), §3 (F-Droid native builds).
**Delivers:** Deft's own fixed-layout viewer (paged/continuous, fit modes, zoom, crop, inversion, RTL for CBZ, per-book prefs), PDFium and djvulibre built from source via NDK/CMake, CBZ image source, page notes, TOC, metadata extractors for PDF/DjVu/CBZ (ComicInfo.xml), sessions/progress integrated with M3.
**Acceptance:** large PDFs (500+ pages) scroll smoothly; DjVu opens; CBZ RTL works; native libs build in CI from source. Extend M7 export/backup coverage for page notes and per-book viewer preferences, and verify restoring an older M7 backup into the new schema.

## M9 — Converters: TXT, FB2, MOBI/AZW/AZW3
**Status:** Accepted at `v0.9.1-1` · [Device checklist](m9-test-checklist.md).
**Spec:** §5.3 (`BookConverter`, conversion cache, locator fallback), §6.3, §6.5 (MOBI/AZW DRM detection).
**Delivers:** converter framework + cache (LRU, size setting, background preparation), TXT (encoding detection, chapter heuristics), FB2 (incl. `.fb2.zip`), MOBI/AZW/AZW3 via libmobi (built from source) or pure Kotlin; metadata extractors for each; "Protected" handling for DRM files (badge, explanation, still categorizable/ratable).
**Acceptance:** fixture books in each format open with identical reader features to EPUB; bumping a converter version falls back to `totalProgression` without losing position. Extend M7 export/backup coverage for conversion preferences and saved positions; restore older backups and regenerate conversions from re-granted source files rather than backing up the conversion cache.

## M10 — Polish and first release
**Spec:** §14 (visual direction), §16 (performance, accessibility), §3 (distribution).
**Delivers:** performance pass against §16 targets (5 000-book library), accessibility audit, empty states and copy, final app icon and About/third-party licenses audit, reproducible native build notes, README with screenshots and privacy statement. Persistent signing and tag-triggered GitHub Release publication already shipped in `v0.4.3-2`; audit their continuity and retain publication as a release regression check.
**Acceptance:** author sign-off and a verified GitHub Release with changelog and five signed APKs. F-Droid recipe verification, submission and acceptance may follow.

---

## Dependency order
**Planned sequence:** M1 → M2 → M3 → M4 → M5 → M6 → **M7 data exchange** → **M8 fixed-layout** → **M9 converters** → M10.

**Actual dependencies:** M7 consumes M1–M6 persisted data and stats; it has no renderer/converter dependency. The M8/M9 reader engines build on M2/M3 reader/tracking contracts and can be implemented independently of each other. In this sequence they also extend the M5 notes and M7 backup/export contracts as applicable. Moving data exchange earlier requires that later schema/format additions maintain these contracts; it does not reduce their scope.
