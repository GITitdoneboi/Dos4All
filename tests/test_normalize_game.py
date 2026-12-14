import tempfile
import unittest
import zipfile
from pathlib import Path

from importers.normalize_game import (
    ImportFailure,
    _parse_dosbox_config,
    _read_zip,
    normalize,
    normalize_entries,
)


class NormalizeGameTests(unittest.TestCase):
    def test_jsdos_bundle_preserves_supported_settings_and_game_files(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source = root / "game.jsdos"
            with zipfile.ZipFile(source, "w") as archive:
                archive.writestr("DOSBOX.CONF", "[cpu]\ncycles=12000\n")
                archive.writestr("HEX.COM", b"\xb8\x00\x4c\xcd\x21")
                archive.writestr(".jsdos/metadata.json", b"{}")
            output = root / "normalized.zip"

            manifest, issues = normalize(source, "Synthetic", "synthetic", output)

            self.assertEqual([], issues)
            self.assertEqual({"cycles": "12000"}, manifest["dosboxOverrides"]["cpu"])
            with zipfile.ZipFile(output) as archive:
                self.assertEqual(["HEX.COM"], archive.namelist())
                self.assertEqual(b"\xb8\x00\x4c\xcd\x21", archive.read("HEX.COM"))

    def test_custom_autoexec_is_reported_as_incompatible(self):
        _, _, issues = _parse_dosbox_config(
            b"[autoexec]\nmount d images\n", "DOSBOX.CONF"
        )
        self.assertTrue(any("custom [autoexec] commands" in issue for issue in issues))

    def test_config_cycles_are_validated_without_large_lookup_table(self):
        _, _, accepted = _parse_dosbox_config(b"[cpu]\ncycles=1000000\n", "config")
        _, _, rejected = _parse_dosbox_config(b"[cpu]\ncycles=1000001\n", "config")
        self.assertEqual([], accepted)
        self.assertTrue(any("unsupported value" in issue for issue in rejected))

    def test_unsafe_zip_path_is_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            source = Path(temporary) / "unsafe.zip"
            with zipfile.ZipFile(source, "w") as archive:
                archive.writestr("../outside.COM", b"bad")
            with self.assertRaisesRegex(ImportFailure, "unsafe archive path"):
                _read_zip(source)

    def test_case_insensitive_duplicate_paths_are_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            source = Path(temporary) / "duplicate.zip"
            with zipfile.ZipFile(source, "w") as archive:
                archive.writestr("GAME.COM", b"one")
                archive.writestr("game.com", b"two")
            with self.assertRaisesRegex(ImportFailure, "duplicate archive path"):
                _read_zip(source)

    def test_zip_symlink_is_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            source = Path(temporary) / "link.zip"
            info = zipfile.ZipInfo("GAME.COM")
            info.external_attr = (0o120777 << 16)
            with zipfile.ZipFile(source, "w") as archive:
                archive.writestr(info, "target.COM")
            with self.assertRaisesRegex(ImportFailure, "symbolic links"):
                _read_zip(source)

    def test_unsupported_config_returns_incompatibility_instead_of_silent_drop(self):
        _, _, issues = normalize_entries(
            [
                ("START.COM", b"\xb8\x00\x4c\xcd\x21"),
                ("DOSBOX.CONF", b"[dosbox]\nusescancodes=true\n"),
            ],
            "Synthetic",
            "synthetic",
        )
        self.assertTrue(any("unsupported [dosbox] option" in issue for issue in issues))


if __name__ == "__main__":
    unittest.main()
