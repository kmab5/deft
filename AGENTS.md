# Contributing to Deft

Deft is a Kotlin and Jetpack Compose Android reader with a Room-backed reading tracker. Start with the [build instructions](README.md#building) and the [domain glossary](GLOSSARY.md).

## Project boundaries

- Open book files read-only through Android’s Storage Access Framework and store edits in Room. An unavailable file marks a book missing. Only an explicit forget action removes its history.
- Keep network access in `:data:matching` and `:data:updates`. Matching runs behind a reader action. The update check runs at launch unless turned off and downloads only when the reader asks. Keep local reading, tracking and data exchange available offline.
- Detect and label protected books. Dependencies must be GPL-compatible and suitable for F-Droid. Build native engines from their pinned sources. See [dependency sources](contributing/dependency-sources.md) and the [native build guide](format/native-build.md).
- Keep Room’s exported schemas, migrations and migration tests together. Preserve the permanent application ID `com.kmab.deft`.
- Reuse the app’s design-system components and [interface conventions](contributing/design.md). Test updated screens in ink and paper, at large text sizes and with accessibility services.

## Verification and release

Keep changes focused and use Conventional Commits. Run `./gradlew check assembleRelease` and the browser regressions in the README. Keep local checklists, feedback, signing material and APKs outside the tracked tree.

Release tags follow `vA.B.C-D`, where D identifies a build of the same application version. Update `deft.version` before building. Keep accepted versions and tags immutable. Verify the persistent signing certificate before handing over a release APK. A tag on main publishes the universal and four architecture-specific APKs after verification. See [release signing](contributing/release-signing.md).
