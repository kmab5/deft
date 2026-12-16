# Deft

Deft is an offline Android ebook reader with a reading tracker. Open your own books, highlight a passage, or pick up where you left off. The reader records time while you read. Reading history stays on your device and survives missing or moved files.

[Download the signed APK from GitHub Releases](https://github.com/kmab5/deft/releases/latest). Choose the universal APK if you are unsure which architecture your phone uses. Install newer releases over your current copy to keep your library.

[Visit the Deft website for the app tour and installation guide](https://kmab5.github.io/deft/).

<p>
  <img src="docs/assets/library.png" width="205" alt="Deft library with generated covers and reading states">
  <img src="docs/assets/reader.png" width="205" alt="Reader controls and saved place in a chapter">
  <img src="docs/assets/statistics.png" width="205" alt="Reading time, streak and monthly calendar">
</p>

[Planned releases through Deft 2.0](contributing/roadmap.md)

## Reading and tracking

- Read EPUB, PDF, DjVu and CBZ. Open supported DRM-free MOBI, AZW, AZW3, FB2 and plain text through local conversion. Protected books remain labeled in the library.
- Open a book file from another app with Deft, or make Deft the default for a book format. Deft adds it to your library by its contents, so a book you already have keeps its history.
- Organize books into categories, save notes and highlights, and track repeat reads. A read-through can have its own rating. The book uses the latest rated read-through unless you choose a custom rating.
- Keep the name credited on each book while linking pen names for browsing and search. Book details can also hold translator and narrator credits, and catalog IDs for editions, works and serials.
- See your reading calendar, goals and year in review. Read aloud in reflowable books using an installed offline Android voice.
- Back up your library database, or exchange reading data through a Reading Profile or CSV. Choose which editions to group for an export. Import a full profile or just the fields you need, including ordered categories for existing books. Compare an edited JSON with its original to preview category replacements, title and author corrections, and reversible edition changes. [Partial import format and examples](contributing/reading-profile.md#partial-imports).

## Privacy

Deft has no account or analytics. Android’s folder picker grants read access to folders you choose, and opening a file with Deft grants access to that file only. Deft never modifies your book files. Edition matching contacts Open Library when you request it. You control which reading data leaves your device through export or sharing.

## Building

Use the installed Android SDK (API 36), JDK 17 for Gradle/production compilation, and JDK 21 for API 36 Robolectric tests. Set `ANDROID_HOME` (or an ignored `local.properties` with `sdk.dir`) and `JAVA_HOME`; set `JAVA_21_HOME` when the test JDK is outside standard installation paths. The wrapper uses Gradle 8.13.

```sh
python scripts/setup-signing.py
./gradlew check assembleRelease
python scripts/verify-release.py
```

The first command creates the persistent private release identity once; subsequent runs preserve it. Back it up securely. See [release signing](contributing/release-signing.md) for local and CI setup. The signed, R8-minified and resource-shrunk APK is `app/build/outputs/apk/release/app-release.apk`.

After `check`, real-browser EPUB regressions can run with the already-installed Chromium and Node 22+ (no downloads):

```sh
node format/readium/src/test/browser/verify-reader.cjs
node scripts/tests/test_continuous_reader.cjs
```

The first consumes the real publication/font fixtures exported by the unit tests; the second verifies continuous chapter scrolling and resource isolation.

Deft requests Android’s `INTERNET` permission for explicit Open Library edition searches and cover downloads, and for the GitHub release check that can be turned off in About. An update downloads only when the reader asks, and installing it uses Android’s `REQUEST_INSTALL_PACKAGES` permission. Reading, tracking, exports and backups run locally. The build checks network dependencies and platform network calls outside `:data:matching` and `:data:updates`.

Component screenshot tests compare ink/paper galleries, dialogs and sheets with committed PNGs. To intentionally update baselines, run `./gradlew :core:designsystem:testDebugUnitTest -Pdeft.recordScreenshots=true` (quote the dotted `-P` argument in PowerShell), then inspect every changed image. Normal `check` never updates baselines.

## License

[GPL-3.0](LICENSE)
