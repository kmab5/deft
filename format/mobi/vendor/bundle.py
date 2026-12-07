"""Reproduce the source bundle from a checkout of upstream libmobi."""
from pathlib import Path
import subprocess
import sys
import zipfile

PIN = "85dcfe803fc2a21020ddcf15c3eb66b93d388add"
UNITS = "buffer compression debug index memory meta miniz opf parse_rawml read structure util write xmlwriter".split()
checkout = Path(sys.argv[1])
zip_path = Path(__file__).with_name("libmobi-0.12-source.zip")
files = ["config.h", "mobi.h"] + [unit + ext for unit in UNITS for ext in (".h", ".c")]
with zipfile.ZipFile(zip_path, "w") as bundle:
    for name in sorted(files):
        data = subprocess.check_output(["git", "-C", checkout, "show", f"{PIN}:src/{name}"])
        bundle.writestr(zipfile.ZipInfo(name), data, zipfile.ZIP_DEFLATED, compresslevel=9)
