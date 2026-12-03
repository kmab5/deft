"""Generate redistributable M8 device fixtures with only the Python standard library."""

import argparse
import struct
import zlib
from pathlib import Path
from zipfile import ZipFile


def write_pdf(path, pages=512):
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R /PageLabels << /Nums [0 << /S /r >> 8 << /S /D >> 100 << /S /D >>] >> /Outlines 4 0 R >>",
        b"",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        b"<< /Type /Outlines /First 5 0 R /Last 5 0 R /Count 1 >>",
        b"<< /Title (Reading sample) /Parent 4 0 R /Dest [22 0 R /Fit] >>",
    ]
    kids = []
    for page in range(pages):
        number = len(objects) + 1
        kids.append(f"{number} 0 R")
        width, height = (800, 500) if page % 5 == 2 else (500, 800)
        commands = (
            f"0.95 0.92 0.86 rg 62 80 {width-124} {height-160} re f "
            f"0.12 0.15 0.15 rg BT /F1 27 Tf 80 {height-130} Td (Physical page {page+1}) Tj ET "
            f"0.15 0.40 0.65 rg 80 110 {60+page%150} 48 re f"
        ).encode()
        objects.extend([
            f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {width} {height}] /Resources << /Font << /F1 3 0 R >> >> /Contents {number+1} 0 R >>".encode(),
            f"<< /Length {len(commands)} >>\nstream\n".encode() + commands + b"\nendstream",
        ])
    objects[1] = f"<< /Type /Pages /Kids [{' '.join(kids)}] /Count {pages} >>".encode()
    objects.append(b"<< /Title (Deft fixed page sampler) /Author (Deft) >>")
    with path.open("wb") as out:
        out.write(b"%PDF-1.7\n")
        offsets = [0]
        for number, obj in enumerate(objects, 1):
            offsets.append(out.tell())
            out.write(f"{number} 0 obj\n".encode() + obj + b"\nendobj\n")
        start = out.tell()
        out.write(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
        for offset in offsets[1:]:
            out.write(f"{offset:010} 00000 n \n".encode())
        out.write(f"trailer\n<< /Size {len(offsets)} /Root 1 0 R /Info {len(objects)} 0 R >>\nstartxref\n{start}\n%%EOF\n".encode())


def comic_page(index):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    width, height = 320, 480
    palette = [(55, 98, 142), (164, 68, 61), (39, 119, 78)]
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        for x in range(width):
            # Count the white stripes to identify each page regardless of color perception.
            stripe = 70 < y < 400 and 60 <= x < 60 + index * 48 and (x - 60) % 48 < 24
            rows.extend((255, 255, 255) if stripe else palette[index - 1])
    header = struct.pack(">2I5B", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    args.directory.mkdir(parents=True, exist_ok=True)
    write_pdf(args.directory / "512 pages.pdf")
    with ZipFile(args.directory / "Right to left.cbz", "w") as comic:
        comic.writestr("10.png", comic_page(3))
        comic.writestr("2.png", comic_page(2))
        comic.writestr("1.png", comic_page(1))
        comic.writestr("11.png", b"intentionally damaged page")
        comic.writestr("12.png", comic_page(1))
        comic.writestr("ComicInfo.xml", "<ComicInfo><Title>Stripe count</Title><Writer>Deft</Writer><Series>Samplers</Series><Number>2</Number><Manga>YesAndRightToLeft</Manga></ComicInfo>")


if __name__ == "__main__":
    main()
