# Building the native readers

Deft compiles PDFium and DjVuLibre into `libdeftpages.so` and libmobi into `libdeftmobi.so`. Each release includes builds for arm64-v8a, armeabi-v7a, x86 and x86_64. The Android builds target API 26 using NDK 28.2.13676358 and SDK CMake 3.22.1.

| Input | Reproducible source |
| --- | --- |
| PDFium with CMake integration | Git commit `72a16918433dbcea43271c8023a463593f31b1d1`. The build script applies its checked-in JPEG toolchain adjustment. |
| DjVuLibre 3.5.30.1 | Debian upstream tarball, SHA-256 `e38eae20427fa7b17787482f1dd00e88b173913d59f5f8bc5175ee40a02872f2`. The build checks the archive before extracting. |
| libmobi 0.12 | Git commit `85dcfe803fc2a21020ddcf15c3eb66b93d388add`. The vendored ZIP contains an allowlisted subset of source. Each Android ABI compiles this subset with CMake. |

## Rebuild and verify

1. Install the pinned NDK and CMake in the Android SDK. Set `ANDROID_HOME` to the SDK. For a clean fixed-layout rebuild, set `DEFT_NATIVE_CACHE` to a new directory and provide a new `--output` directory. The first build downloads the locked sources. Run `python format/fixed/build_native.py --sdk <sdk> --output <new-output>` for all four ABIs. Each output directory contains the library and a fingerprint covering the build inputs, ABI and output hash.
2. On the Linux CI host with a C/C++ toolchain, run `python format/fixed/build_native.py --sdk <sdk> --abi host`. This builds the adapter and exercises PDF/DjVu decoding using a generated 512-page PDF and the upstream scanned DjVu fixture.
3. To reproduce the libmobi source bundle independently, copy `format/mobi/vendor/bundle.py` into an empty directory. Run that copy with a local Git checkout of the pinned libmobi repository as its sole argument. Compare the generated ZIP with `format/mobi/vendor/libmobi-0.12-source.zip` by SHA-256. The script fixes entry order, timestamps and compression. Gradle task `:format:mobi:testReleaseUnitTest` builds the host bridge and exercises legacy, hybrid, KF8 and protected fixtures.
4. Run `./gradlew check assembleRelease` with the configured signing key. Run `python scripts/verify-release.py --pinned-certificate` for the local universal build. For a release tag, publication verifies the universal and all four split APKs, their package versions and permanent certificate. Each artifact must contain the two native reader libraries for its expected ABIs and the project’s third-party notices. Use the installed build-tools `zipalign -c -P 16 4 <apk>` to verify ZIP entry alignment.

The pinned source fetch and decoder flags live in [the fixed-layout builder](fixed/build_native.py) and [the libmobi CMake project](mobi/src/main/cpp/CMakeLists.txt). Compare output hashes using the same host and toolchain versions. A cache hit verifies an existing artifact's fingerprint. A second clean build supplies independent evidence of binary reproducibility.
