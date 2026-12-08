# Dependency sources

## M8 fixed-layout engines

The `:format:fixed` module builds one `libdeftpages.so` per Android ABI. The build uses NDK 28.2.13676358, SDK CMake 3.22.1 and API 26. JavaScript, XFA and remote document actions are excluded. A Kotlin adapter serializes PDFium access and maps physical pages, metadata, outlines and cropped bitmap rendering into the shared viewer.

- PDFium uses the CMake integration at revision `72a16918433dbcea43271c8023a463593f31b1d1`. Git checks out that exact revision with its bundled codec and font sources. The build passes Android's toolchain to libjpeg-turbo and statically links the engine. [Pinned PDFium sources and licenses](https://github.com/ramit9d/pdfium-cmake/tree/72a16918433dbcea43271c8023a463593f31b1d1)
- DjVuLibre 3.5.30.1 uses the Debian upstream source archive with SHA-256 `e38eae20427fa7b17787482f1dd00e88b173913d59f5f8bc5175ee40a02872f2`. The build restricts its filename transport to the selected file. Bundled multipage and standalone DjVu documents can reference data inside that file. The decoder rejects requests for sibling files. Its license is GPL-2.0-or-later. [Pinned DjVuLibre source](https://deb.debian.org/debian/pool/main/d/djvulibre/djvulibre_3.5.30.1.orig.tar.xz)
- The APK contains the [native dependency notices](../format/fixed/src/main/assets/licenses/native-pages.txt). GitHub builds all four architectures from source and exercises the same C++ reader adapter against a generated 512-page PDF and the `doc/lizard2002.djvu` scan supplied with DjVuLibre. The host smoke test covers image content, pagination, PDF labels, document information and outline destinations.

Gradle prepares the libraries during native-library merging. To build a single architecture during development, run `python format/fixed/build_native.py --sdk <installed-android-sdk> --abi arm64-v8a`. The first build fetches the two verified sources. Subsequent builds reuse the source and object cache in `~/.cache/deft-native`, configurable with `DEFT_NATIVE_CACHE`. Each APK build checks the generated binaries against a build-input fingerprint and SHA-256 before reusing them.

## M2 reader additions

- Readium Kotlin Toolkit 3.2.0, BSD-3-Clause: [release](https://github.com/readium/kotlin-toolkit/releases/tag/3.2.0), [source and license](https://github.com/readium/kotlin-toolkit/tree/3.2.0), [official release notes](https://blog.readium.org/release-note-kotlin-toolkit-version-3-2-0/). Shared, streamer and navigator are pinned together. LCP/DRM decryption modules are excluded. The existing Kotlin 2.2.21 compiler can consume these public APIs; published AAR metadata and resolved AndroidX requirements fit installed AGP 8.13.2 / SDK 36.
- jsoup 1.22.2, MIT: [official source](https://github.com/jhy/jsoup). Used to sanitize publication HTML/SVG before Readium injects trusted navigation scripts. It does not make requests.
- Core library desugaring 2.1.5, GPL-2.0 with Classpath Exception / upstream OpenJDK notices: [official source](https://github.com/google/desugar_jdk_libs), [Android documentation](https://developer.android.com/studio/write/java8-support). This is a project dependency using the installed tools.
- Eleven SIL OFL reader families: pinned upstream URLs, commits and input SHA-256 values in `feature/reader-settings/font-sources.json`; packaged license text per family in its `src/main/assets/licenses`. `tools/build_fonts.py` reproduces WOFF2 content faces and native font-name previews. See that module's README for subsetting and reserved-name handling. Both asset sets total 1,703,528 bytes and are checked against the 3 MB budget.

## Foundation dependencies

Pinned versions are defined in `gradle/libs.versions.toml`, the build conventions and module Gradle files. Build tooling runs on the installed JDK 17 and Gradle 8.13; Android API 36 is the installed stable Android 16 SDK. No SDK/JDK/Gradle installation is part of setup. Missing Maven libraries may be resolved with the author's approval (2026-11-15).

- AGP 8.13.2 and Kotlin 2.2.21 are a compatible pinned combination using the installed Gradle/JDK: https://developer.android.com/build/releases/past-releases/agp-8-13-0-release-notes
- Compose BOM 2025.10.00: https://developer.android.com/develop/ui/compose/bom and Google's Maven metadata `https://dl.google.com/dl/android/maven2/androidx/compose/compose-bom/maven-metadata.xml`.
- Android API 36: https://developer.android.com/about/versions/16/setup-sdk
- AndroidX / Compose / Room / Navigation / Activity are Apache-2.0: https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt
- Hilt / Dagger (Apache-2.0): https://github.com/google/dagger
- OkHttp 4.12.0 (Apache-2.0) supplies cancellable HTTPS and disk caching in `:data:matching`, and the release check and update download in `:data:updates`. [Published dependency and license](https://repo.maven.apache.org/maven2/com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.pom).
- Coil 3.3.0 core and Compose core (Apache-2.0), verified from its published POM: https://repo.maven.apache.org/maven2/io/coil-kt/coil3/coil-core/3.3.0/coil-core-3.3.0.pom . No Coil network module is included; image requests accept app-private files only.
- Kotlin / KSP (Apache-2.0): https://github.com/JetBrains/kotlin and https://github.com/google/ksp
- Robolectric (MIT), JUnit (EPL-1.0), ktlint (MIT), detekt (Apache-2.0): JVM-only build/test dependencies, never packaged into the app.
- Space Grotesk: https://github.com/floriankarsten/space-grotesk (SIL OFL-1.1). Bundled 400/500/600 subsets.
- Space Mono: https://github.com/googlefonts/spacemono (SIL OFL-1.1). Bundled 400/700 subsets.
- App font source is Google Fonts' original TTF resources; subsets keep existing Latin, Latin Extended, Greek, Cyrillic and punctuation glyphs, including Android system fallback where upstream Space fonts lack glyphs (notably full Greek/Cyrillic coverage). OFL notices are packaged in assets/licenses. M2 reader fonts and provenance are described above.
- Original outline icon geometry follows Lucide (ISC): https://github.com/lucide-icons/lucide/blob/main/LICENSE . Only used icons are included, with square caps/joins.
- Palette source: https://github.com/kmab5/kmab-brand/blob/main/design-tokens.css . Full purple/green/amber scales are preserved; semantic paper accessibility adjustments are logged in the spec.

No app dependency adds Google Play Services, Firebase, analytics, or proprietary binaries. Readium's HTTP interface is supplied with a deny-all implementation; only the opt-in Open Library matching module and the GitHub update module supply the app’s INTERNET permission.
- XMLPull API 1.1.3.1 (Public Domain): https://repo.maven.apache.org/maven2/xmlpull/xmlpull/1.1.3.1/xmlpull-1.1.3.1.pom and https://www.xmlpull.org/ . Compile-only in the pure-JVM EPUB module; Android supplies the public factory/API and tokenizer at runtime. Namespace-aware token parsing rejects DTD declarations and unresolved entities before metadata assembly; it never resolves external XML resources.
- kXML2 2.3.0: BSD-style license for org.kxml2 and Public Domain XmlPull API, verified from the published upstream POM: https://repo.maven.apache.org/maven2/net/sf/kxml/kxml2/2.3.0/kxml2-2.3.0.pom . JVM test runtime only, supplying the XMLPull factory implementation outside Android. Neither the full jar nor kxml2-min is packaged into the app: both published artifacts contain copies of Android's XMLPull API classes, which break R8's library/program class relationship. The full jar also has XMLPull's legacy comma-separated factory metadata, interpreted as an invalid Java service entry by R8.

## M9 conversion

- libmobi 0.12 is built from a pinned source subset for each Android ABI and the host fixture tests. The CMake build, source preparation script and license notice live in [format/mobi](../format/mobi). Encryption support is excluded.
- juniversalchardet 1.0.3 supplies local text encoding detection in [format/convert](../format/convert). Its license notice ships with the module.
