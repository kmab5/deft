"""Write small, original M9 device fixtures to a new directory."""
import argparse
import base64
import shutil
import zipfile
from pathlib import Path


def create(directory: Path):
    directory.mkdir(parents=True, exist_ok=False)
    chapters = "Chapter 1\n\nCafé at the harbor.\nA wrapped line.\n\nChapter 2\n\nThe café opens again.\n"
    (directory / "Ada Grey - Harbor.txt").write_text(chapters, encoding="utf-16")
    (directory / "Legacy - Café.txt").write_bytes(chapters.encode("cp1252"))
    root = Path(__file__).resolve().parents[1]
    illustration = root / "format/convert/src/test/resources/harbor.png"
    image = base64.b64encode(illustration.read_bytes()).decode("ascii")
    story = f"""<?xml version="1.0" encoding="UTF-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:xlink="http://www.w3.org/1999/xlink">
<description><title-info><genre>short_story</genre><author><first-name>Ada</first-name><last-name>Grey</last-name>
</author><book-title>The Harbor</book-title><coverpage><image xlink:href="#harbor"/></coverpage><lang>en</lang>
<sequence name="Coast" number="2"/></title-info></description>
<body><section id="arrival"><title><p>Arrival</p></title><p>The tide is coming in.</p>
<p><a xlink:href="#departure">Go to Departure</a></p><image xlink:href="#harbor"/></section>
<section id="departure"><title><p>Departure</p></title><p>The harbor is quiet.</p></section></body>
<binary id="harbor" content-type="image/png">{image}</binary></FictionBook>"""
    (directory / "Harbor.fb2").write_text(story, encoding="utf-8")
    with zipfile.ZipFile(directory / "Return.fb2.zip", "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("return.fb2", story.replace("The Harbor", "Return to the Harbor"))
    samples = root / "format/mobi/src/test/resources/mobi"
    for original, output in (("cp1252", "Legacy.mobi"), ("ncx", "Compound.azw"), ("obfuscated-fonts", "Standalone.azw3")):
        shutil.copyfile(samples / f"sample-{original}.mobi", directory / output)
    # A flag in a synthetic copy exercises protected-file classification without encrypting a book.
    flagged = bytearray((directory / "Legacy.mobi").read_bytes())
    first_record = int.from_bytes(flagged[78:82], "big")
    flagged[first_record + 12:first_record + 14] = b"\x00\x01"
    (directory / "Protected.azw").write_bytes(flagged)
    (directory / "Damaged.fb2").write_text("<FictionBook><body>", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    create(parser.parse_args().directory)
