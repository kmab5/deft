"""Build Deft's two native document decoders from locked source, once per Android ABI."""
import argparse
import hashlib
import os
from pathlib import Path
import platform
import shutil
import subprocess
import tarfile
import tempfile
import urllib.request

from native_fixture import write_blank_djvu, write_fixture

MODULE = Path(__file__).resolve().parent
CPP = MODULE / "src/main/cpp"
ABIS = ("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
NDK = "28.2.13676358"
CMAKE = "3.22.1"
PDF_COMMIT = "72a16918433dbcea43271c8023a463593f31b1d1"
PDF_URL = "https://github.com/ramit9d/pdfium-cmake.git"
DJVU_URL = "https://deb.debian.org/debian/pool/main/d/djvulibre/djvulibre_3.5.30.1.orig.tar.xz"
DJVU_SHA = "e38eae20427fa7b17787482f1dd00e88b173913d59f5f8bc5175ee40a02872f2"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def source(cache, url, sha):
    destination = cache / sha
    if destination.is_dir():
        return destination
    cache.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=cache) as tmp:
        if url == PDF_URL:
            root = Path(tmp) / "pdfium"
            run(["git", "init", "--quiet", root])
            run(["git", "-C", root, "remote", "add", "origin", url])
            run(["git", "-C", root, "config", "remote.origin.promisor", "true"])
            run(["git", "-C", root, "config", "remote.origin.partialclonefilter", "blob:none"])
            run(["git", "-C", root, "fetch", "--depth=1", "--filter=blob:none", "origin", sha])
            run(["git", "-C", root, "sparse-checkout", "set", "--cone", "cmake", "constants", "core",
                 "fpdfsdk", "fxbarcode", "fxjs", "public", "third_party"])
            run(["git", "-C", root, "checkout", "--detach", sha])
            revision = subprocess.check_output(["git", "-C", root, "rev-parse", "HEAD"], text=True).strip()
            if revision != sha:
                raise ValueError("PDFium revision mismatch")
            config = root / "cmake/modules/PdfiumDependencies.cmake"
            original = config.read_text()
            # This separate libjpeg CMake project must inherit the target toolchain.
            anchor = "-DCMAKE_INSTALL_PREFIX=<INSTALL_DIR>"
            assert original.count(anchor) == 1
            if "libjpeg_turbo_ext" not in original:
                raise ValueError("Review the PDFium JPEG build when updating source pins")
            flags = (anchor + "\n      -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}"
                     "\n      -DANDROID_ABI=${ANDROID_ABI}\n      -DANDROID_PLATFORM=${ANDROID_PLATFORM}"
                     "\n      -DANDROID_STL=c++_static\n      -DWITH_SIMD=OFF\n      -DCMAKE_INSTALL_LIBDIR=lib"
                     "\n      -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM}")
            config.write_text(original.replace(anchor, flags))
        else:
            archive = cache / (sha + ".tar")
            if not archive.exists() or digest(archive) != sha:
                download = Path(tmp) / "download"
                with urllib.request.urlopen(url, timeout=120) as response, download.open("wb") as output:
                    shutil.copyfileobj(response, output)
                if digest(download) != sha:
                    raise ValueError(f"Source checksum mismatch for {url}")
                download.replace(archive)
            with tarfile.open(archive) as bundle:
                bundle.extractall(tmp, filter="data")
            root, = Path(tmp).iterdir()
        try:
            root.rename(destination)
        except FileExistsError:
            pass
    return destination


def build_key(abi):
    h = hashlib.sha256()
    for path in sorted([*CPP.glob("*"), Path(__file__), MODULE / "native_fixture.py"]):
        h.update(path.name.encode())
        h.update(path.read_bytes().replace(b"\r\n", b"\n"))
    h.update(abi.encode())
    return h.hexdigest()


def run(args, **options):
    subprocess.run([str(a) for a in args], check=True, **options)


def build(abi, sdk, cache, out, jobs):
    key = build_key(abi)
    target = out / abi
    library = target / "libdeftpages.so"
    stamp = target / ".deft-build"
    if abi != "host" and stamp.exists() and library.exists():
        if stamp.read_text() == f"{key}\n{digest(library)}\n":
            print(f"Verified source build for {abi}")
            return
    pdf = source(cache, PDF_URL, PDF_COMMIT)
    djvu = source(cache, DJVU_URL, DJVU_SHA)
    binary = cache / "obj" / abi
    binary.mkdir(parents=True, exist_ok=True)
    suffix = ".exe" if os.name == "nt" else ""
    cmake_bin = sdk / "cmake" / CMAKE / "bin"
    cmake = cmake_bin / ("cmake" + suffix)
    flags = ["-G", "Ninja", f"-DCMAKE_MAKE_PROGRAM={(cmake_bin / ('ninja' + suffix)).as_posix()}",
             f"-DPDF_SOURCE={pdf.as_posix()}", f"-DDJVU_SOURCE={djvu.as_posix()}",
             "-DCMAKE_BUILD_TYPE=MinSizeRel"]
    if abi != "host":
        ndk = sdk / "ndk" / NDK
        flags += [f"-DCMAKE_TOOLCHAIN_FILE={(ndk / 'build/cmake/android.toolchain.cmake').as_posix()}",
                  f"-DANDROID_ABI={abi}", "-DANDROID_PLATFORM=android-26", "-DANDROID_STL=c++_static"]
    run([cmake, "-S", CPP, "-B", binary, *flags])
    build_env = dict(os.environ, CMAKE_BUILD_PARALLEL_LEVEL=str(jobs))
    run([cmake, "--build", binary, "--parallel", jobs, "--target",
         "deft_engine_smoke" if abi == "host" else "deftpages"], env=build_env)
    if abi == "host":
        fixture = binary / "deft-native-smoke.pdf"
        write_fixture(fixture)
        blank = binary / "blank.djvu"
        write_blank_djvu(blank)
        run([binary / "deft_engine_smoke", fixture, djvu / "doc/lizard2002.djvu", blank])
    else:
        host = {"Windows": "windows-x86_64", "Linux": "linux-x86_64", "Darwin": "darwin-x86_64"}[platform.system()]
        strip = ndk / "toolchains/llvm/prebuilt" / host / "bin" / ("llvm-strip" + suffix)
        target.mkdir(parents=True, exist_ok=True)
        with tempfile.NamedTemporaryFile(dir=target, delete=False) as handle:
            staged = Path(handle.name)
        try:
            run([strip, "--strip-unneeded", binary / library.name, "-o", staged])
            staged.replace(library)
        finally:
            staged.unlink(missing_ok=True)
        stamp.write_text(f"{key}\n{digest(library)}\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, default=os.environ.get("ANDROID_HOME"))
    parser.add_argument("--abi", action="append", choices=(*ABIS, "host"))
    parser.add_argument("--output", type=Path, default=MODULE / "build/native/libs")
    parser.add_argument("--jobs", type=int, default=min(4, os.cpu_count() or 1))
    args = parser.parse_args()
    if not args.sdk:
        parser.error("Pass the installed Android SDK directory with --sdk")
    cache = Path(os.environ.get("DEFT_NATIVE_CACHE", Path.home() / ".cache/deft-native"))
    for abi in args.abi or ABIS:
        build(abi, args.sdk.resolve(), cache.resolve(), args.output, args.jobs)


if __name__ == "__main__":
    main()
