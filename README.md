# deft - read like you mean it!

Deft is an offline Android ebook reader with a reading tracker built in. Open a book and the clock starts; finish it and it's recorded. No accounts, no cloud, no forgotten timers.

The full 1.0 roadmap includes:

- **Reader:** EPUB, MOBI, AZW, AZW3, FB2, TXT, PDF, DjVu (`.djvu`/`.djv`), CBZ. Themes, fonts, size, line spacing, margins, alignment, bookmarks, table of contents, highlights and notes.
- **Library:** built from the folders you choose. Your own categories (series, TBR, book clubs, anything), automatic authors, five reading states, half-star ratings and favorites.
- **Tracker:** accurate reading time, sessions, streaks, goals, per-book/category/author stats, and a year in review.
- **Portable:** optional edition matching, export to Goodreads/StoryGraph/Hardcover CSV, and local zip backups.

Latest accepted version: **0.8.4**, build `v0.8.4-1` ([releases](https://github.com/kmab5/deft/releases)). M1–M8 are merged: EPUB reading/search, folder scanning, automatic reading sessions, states, ratings, favorites, categories with bulk actions, category creation from selected books, series and authors. The M9 branch adds TXT, FB2 and unprotected Kindle books to the EPUB reader. See the [0.9.1 device checklist](plans/m9-test-checklist.md). The signed APK is built and published by GitHub Actions using the persistent release key.

M5 adds persistent EPUB highlights/notes in both reading modes, global and per-book Notes, selection actions and Markdown sharing. See [the M5 checklist](plans/m5-test-checklist.md).

M6 adds reading statistics, goals, personal records, a shareable year in review and optional automatic reading. Stats shows individual days across seven scrollable weekday rows. Year in review offers a compact 100-cell recap. See the [M6 device checklist](plans/m6-test-checklist.md).

M8 adds fixed-layout reading for PDF, DjVu and CBZ. The [M8 checklist](plans/m8-test-checklist.md) covers opening, navigation, tracking and notes.

M7 adds edition matching, scoped exports and local backups. Use **match edition** on a book, **match selected** on a selection, or **match library** from the Books menu. Settings → **backup & export** provides CSV exports, the Deft Reading Profile and local ZIP backup. See the [M7 checklist](plans/m7-test-checklist.md).

The remaining order is:

| Milestone | Scope | Initial version |
|---|---|---|
| M9 | TXT, FB2 and MOBI/AZW/AZW3 conversion | 0.9.0 |
| M10 | Final polish, accessibility, performance and signed GitHub release | 1.0.0 |

See the [roadmap](plans/2026-11-13-deft-roadmap.md), [documentation index](plans/README.md) and [accepted M4 checklist](plans/m4-test-checklist.md).

Distribution: [GitHub Releases](https://github.com/kmab5/deft/releases). GitHub Actions builds, verifies and publishes the signed release APK on every version tag; branch builds do not publish APKs. F-Droid is planned.

## Building

Use the installed Android SDK (API 36), JDK 17 for Gradle/production compilation, and JDK 21 for API 36 Robolectric tests. Set `ANDROID_HOME` (or an ignored `local.properties` with `sdk.dir`) and `JAVA_HOME`; set `JAVA_21_HOME` when the test JDK is outside standard installation paths. The wrapper uses Gradle 8.13.

```sh
python scripts/setup-signing.py
./gradlew check assembleRelease
python scripts/verify-release.py
```

The first command creates the persistent private release identity once; subsequent runs preserve it. Back it up securely. See [release signing](plans/release-signing.md) for local and CI setup. The signed, R8-minified and resource-shrunk APK is `app/build/outputs/apk/release/app-release.apk`.

After `check`, real-browser EPUB regressions can run with the already-installed Chromium and Node 22+ (no downloads):

```sh
node format/readium/src/test/browser/verify-reader.cjs
node scripts/tests/test_continuous_reader.cjs
```

The first consumes the real publication/font fixtures exported by the unit tests; the second verifies continuous chapter scrolling and resource isolation.

Deft requests Android’s `INTERNET` permission for explicit Open Library edition searches and cover downloads. Reading, tracking, exports and backups run locally. The build checks network dependencies and platform network calls outside `:data:matching`.

Component screenshot tests compare ink/paper galleries, dialogs and sheets with committed PNGs. To intentionally update baselines, run `./gradlew :core:designsystem:testDebugUnitTest -Pdeft.recordScreenshots=true` (quote the dotted `-P` argument in PowerShell), then inspect every changed image. Normal `check` never updates baselines.

## License

[GPL-3.0](LICENSE)

### made with love 💖 [kmab](https://kmab5.github.io)
