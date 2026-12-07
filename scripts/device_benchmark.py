"""Prepare a fixed test library and summarize observed release-device measurements."""
import argparse
import csv
import hashlib
import json
import math
import statistics
import struct
import zlib
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo


def cover(number):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    width, height = 80, 120
    pixels = bytearray()
    for y in range(height):
        pixels.append(0)
        color = bytes(((number * 37 + y) % 256, (number * 71) % 256, (number + y) % 256))
        pixels.extend(color * width)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">2I5B", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b""))


def write_book(path, number):
    title = f"Reading sample {number:04}"
    package = f"""<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">urn:deft:test:{number}</dc:identifier>
<dc:title>{title}</dc:title><dc:creator>Writer {number % 200}</dc:creator><dc:language>en</dc:language>
<meta property="dcterms:modified">2000-01-01T00:00:00Z</meta><meta name="cover" content="cover"/></metadata>
<manifest><item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/>
<item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/>
<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/></manifest>
<spine><itemref idref="chapter"/></spine></package>"""
    chapter = f'<h1>{title}</h1>' + '<p>The next chapter begins on the shore.</p>' * 120
    nav = '<nav xmlns:epub="http://www.idpf.org/2007/ops" epub:type="toc"><ol><li><a href="chapter.xhtml">Shore</a></li></ol></nav>'
    container = ('<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">'
                 '<rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
    with ZipFile(path, "x") as archive:
        def put(name, content):
            archive.writestr(ZipInfo(name), content, ZIP_STORED if name == "mimetype" else ZIP_DEFLATED)
        put("mimetype", "application/epub+zip")
        put("META-INF/container.xml", container)
        put("book.opf", package)
        put("cover.png", cover(number))
        for name, body in (("chapter.xhtml", chapter), ("nav.xhtml", nav)):
            put(name, f'<html xmlns="http://www.w3.org/1999/xhtml"><head><title>{title}</title></head><body>{body}</body></html>')


def fixtures(directory):
    directory.mkdir(parents=True, exist_ok=False)
    library = directory / "library-5000"
    scan = directory / "scan-1000"
    library.mkdir()
    scan.mkdir()
    with (directory / "SHA256SUMS").open("x", encoding="ascii", newline="\n") as manifest:
        for number in range(1, 6001):
            group = library if number <= 5000 else scan
            if number == 1:
                path = group / "Prepared sample.txt"
                path.write_bytes(b"Chapter 1\n\nThe next chapter begins on the shore.\n" * 20)
            else:
                path = group / f"sample-{number:04}.epub"
                write_book(path, number)
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            manifest.write(f"{digest}  {path.relative_to(directory).as_posix()}\n")


def timings(path):
    """Use frame numbers from a high-frame-rate recording of the actual interaction."""
    groups = {"launch": [], "open": []}
    with path.open(newline="", encoding="utf-8-sig") as stream:
        for row in csv.DictReader(stream):
            task = row["task"]
            first, last, fps = int(row["start_frame"]), int(row["ready_frame"]), float(row["fps"])
            if task not in groups or first < 0 or last <= first or not math.isfinite(fps) or fps <= 0:
                raise ValueError(f"Invalid measurement: {row}")
            groups[task].append(1000 * (last - first) / fps)
    result = {}
    for name, target in (("launch", 1500), ("open", 1000)):
        times = groups[name]
        if len(times) != 5:
            raise ValueError(f"{name} requires exactly five samples")
        median = statistics.median(times)
        result[name] = dict(samples_ms=times, median_ms=median, slowest_ms=max(times),
                            target_ms=target, within_target=median < target)
    return result


def frame_times(path):
    durations = []
    columns = None
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        fields = line.strip().rstrip(",").split(",")
        if fields[0] == "Flags":
            columns = {value: index for index, value in enumerate(fields)}
        elif fields[0] == "---PROFILEDATA---":
            columns = None
        elif columns and fields[0] == "0":
            start = int(fields[columns["IntendedVsync"]])
            end = int(fields[columns["FrameCompleted"]])
            if start > 0 and start < end < 2**63 - 1:
                durations.append((end - start) / 1_000_000)
    if not durations:
        raise ValueError("No completed application frames in this gfxinfo framestats capture")
    ordered = sorted(durations)
    return dict(frame_count=len(ordered), median_ms=statistics.median(ordered),
                p95_ms=ordered[math.ceil(len(ordered) * .95) - 1], slowest_ms=ordered[-1],
                frames_over_60hz_budget=sum(duration > 1000 / 60 for duration in ordered))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("fixtures", help="Write 5,000 unique books plus 1,000 scan books into a new directory").add_argument("path", type=Path)
    sub.add_parser("timings", help="Read CSV columns task,start_frame,ready_frame,fps").add_argument("path", type=Path)
    sub.add_parser("frames", help="Read adb shell dumpsys gfxinfo com.kmab.deft framestats output").add_argument("path", type=Path)
    args = parser.parse_args()
    if args.action == "fixtures":
        fixtures(args.path)
    else:
        print(json.dumps((timings if args.action == "timings" else frame_times)(args.path), indent=2))


if __name__ == "__main__":
    main()
