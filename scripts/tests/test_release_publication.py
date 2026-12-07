import os
from pathlib import Path
import subprocess
import sys
import unittest
import tempfile
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from release_publication import release_version, validate_certificate, validate_page_engines
from release_notices import check_notices


class ReleasePublicationTest(unittest.TestCase):
    def test_release_contains_both_assets_and_java_resource_notices(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            names = {"assets/licenses/reader.txt": "format/sample/src/main/assets/licenses/reader.txt",
                     "licenses/encoding.txt": "format/convert/src/main/resources/licenses/encoding.txt"}
            for source in names.values():
                path = root / source
                path.parent.mkdir(parents=True)
                path.write_bytes(b"upstream terms\r\n")
            apk = root / "release.apk"
            for changed in ("missing", "changed", None):
                with zipfile.ZipFile(apk, "w") as archive:
                    archive.writestr("assets/licenses/reader.txt", b"upstream terms\n")
                    if changed != "missing":
                        archive.writestr("licenses/encoding.txt", b"modified" if changed else b"upstream terms\n")
                if changed:
                    with self.assertRaises(ValueError):
                        check_notices(root, apk)
                else:
                    self.assertEqual(2, check_notices(root, apk))

    def test_tag_must_match_gradle_including_build_number(self):
        self.assertEqual(('0.4.3', 40302), release_version('v0.4.3-2', 'deft.version=0.4.3-2\n'))
        for tag in ('v0.4.3-1', 'main', 'v0.4.3-2;bad', 'v0.4.3-100'):
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                release_version(tag, 'deft.version=0.4.3-2\n')

    def test_publication_rejects_unrelated_and_ephemeral_certificates(self):
        expected = 'a' * 64
        validate_certificate('Signer #1 certificate SHA-256 digest: ' + expected, expected)
        for output in ('Signer #1 certificate SHA-256 digest: ' + 'b' * 64,
                       'CN=Deft CI Only\ncertificate SHA-256 digest: ' + expected, ''):
            with self.subTest(output=output), self.assertRaises(ValueError):
                validate_certificate(output, expected)

    def test_other_native_libraries_cannot_mask_a_missing_page_engine(self):
        with tempfile.TemporaryDirectory() as directory:
            apk = Path(directory) / "deft.apk"
            with zipfile.ZipFile(apk, "w") as archive:
                archive.writestr("lib/arm64-v8a/libdeftpages.so", b"fixture")
                archive.writestr("lib/x86_64/libunrelated.so", b"fixture")
            with self.assertRaises(ValueError):
                validate_page_engines(apk, {"arm64-v8a"})
            with zipfile.ZipFile(apk, "a") as archive:
                archive.writestr("lib/arm64-v8a/libdeftmobi.so", b"fixture")
            validate_page_engines(apk, {"arm64-v8a"})
            with self.assertRaises(ValueError):
                validate_page_engines(apk, {"arm64-v8a", "x86_64"})

    def test_release_requires_all_signing_secrets_before_creating_any_key(self):
        env = {key: value for key, value in os.environ.items() if not key.startswith('DEFT_')}
        result = subprocess.run([sys.executable, str(Path(__file__).resolve().parents[1] / 'ci-signing.py'),
                                 '--require-release'], env=env, capture_output=True, text=True)
        self.assertNotEqual(0, result.returncode)
        self.assertIn('Persistent release signing secrets are required', result.stderr)
