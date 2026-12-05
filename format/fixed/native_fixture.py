"""Create the deterministic 512-page PDF used by the native engine smoke test."""
from pathlib import Path


def write_fixture(path: Path):
    pages = 512
    first_page = 8
    content = b"0 0 1 rg 0 0 45 40 re f\n"
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R /Outlines 3 0 R /PageLabels 6 0 R >>",
        (f"<< /Type /Pages /Count {pages} /Kids [" + " ".join(f"{p + first_page} 0 R" for p in range(pages)) + "] >>").encode(),
        b"<< /Type /Outlines /First 4 0 R /Last 4 0 R /Count 1 >>",
        f"<< /Title (End) /Parent 3 0 R /Dest [{pages + first_page - 1} 0 R /Fit] >>".encode(),
        b"<< /Title (Deft native smoke) >>",
        b"<< /Nums [0 << /S /r >> 1 << /S /D >>] >>",
        f"<< /Length {len(content)} >>\nstream\n".encode() + content + b"endstream",
    ]
    objects += [b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 96 96] /Resources << >> /Contents 7 0 R >>"] * pages
    pdf = bytearray(b"%PDF-1.4\n")
    offsets = [0]
    for index, obj in enumerate(objects, 1):
        offsets.append(len(pdf))
        pdf.extend(f"{index} 0 obj\n".encode() + obj + b"\nendobj\n")
    start = len(pdf)
    pdf.extend(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
    for offset in offsets[1:]:
        pdf.extend(f"{offset:010} 00000 n \n".encode())
    pdf.extend(f"trailer\n<< /Size {len(offsets)} /Root 1 0 R /Info 5 0 R >>\nstartxref\n{start}\n%%EOF\n".encode())
    path.write_bytes(pdf)


def write_blank_djvu(path):
    # Single 96 × 96 INFO-only sheet. DjVuLibre considers decoding complete but returns no pixmap.
    info = bytes.fromhex("0060 0060 18 00 2c01 16 01")
    body = b"DJVUINFO" + len(info).to_bytes(4, "big") + info
    path.write_bytes(b"AT&TFORM" + len(body).to_bytes(4, "big") + body)
