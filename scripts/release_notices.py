"""Check that release packaging keeps the project's third-party notices intact."""
import argparse
from pathlib import Path
from zipfile import ZipFile


def check_notices(root, apk):
    expected = {}
    for tree in ("core", "feature", "format", "library", "data", "app"):
        for kind in ("assets", "resources"):
            for source in (root / tree).glob(f"**/src/main/{kind}/licenses/*.txt"):
                name = ("assets/" if kind == "assets" else "") + "licenses/" + source.name
                expected[name] = source
    if not expected:
        raise ValueError("No source notices found")
    with ZipFile(apk) as archive:
        for name, source in expected.items():
            if name not in archive.namelist():
                raise ValueError(f"Missing packaged notice {name}")
            original = source.read_bytes().replace(b"\r\n", b"\n")
            if not original.strip() or original != archive.read(name).replace(b"\r\n", b"\n"):
                raise ValueError(f"Packaged notice differs from source: {name}")
    return len(expected)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    count = check_notices(Path(__file__).resolve().parent.parent, args.apk)
    print(f"Verified {count} packaged third-party notices.")
