# M9 converters implementation plan

Use subagent-driven development and fixture-first verification for this milestone.

**Goal**  Open TXT, FB2 (including zipped books), MOBI, AZW and AZW3 in the existing EPUB reader with their original library identity.

**Architecture**  Format adapters extract metadata on scan and produce local EPUB files on demand. The reader and background worker share a versioned cache. Navigation, annotations, tracking and restore continue to refer to the original Book.

**Constraints**  Source files are read-only. Detect encrypted files before reading their content. All preparation runs locally. Reuse the release key and existing Android toolchain.

- [x] In format/convert implement TXT encoding, chapter detection and FB2 sections, images, notes and metadata, plus deterministic EPUB packaging. Verify escaped text, encoded files, multiple chapters and zipped fiction books.
- [x] In format/mobi implement unprotected MOBI and KF8 decoding, original metadata and cover extraction, including compound editions. Verify real publications and reject encryption before conversion.
- [x] In library/scanner register metadata adapters and implement atomic hash/version keyed conversion, background scheduling and LRU storage. Exclude active books from eviction, handle concurrent requests and source permission loss, and test recovery.
- [x] In feature/reader and library/scanner enable converted books through all normal launch paths. Open the prepared EPUB via Readium, keep the original ID for sessions and notes, show preparation progress and fall back to total progression across converter versions.
- [x] In feature/settings, core/datastore and data/backup implement storage limits, clear and background preparation. Round-trip settings and positions, restore legacy backups with defaults and regenerate private conversions after folder access is restored.
- [x] Prefer the tapped book. Background workers require charging and healthy storage and use spare capacity. Preview encoding and wrapped-line changes per TXT book. Reattach notes to unique quotes and expose manual recovery for unresolved passages, as approved in the [M7–M10 decisions](2026-12-02-through-1.0-decisions.md).
- Run fixture tests, audit the integrated branch, run Gradle check and assembleRelease, verify the signing certificate, provide the device checklist and push the branch for review.
