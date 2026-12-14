#!/usr/bin/env python3
"""Validate DOS game inputs and produce a safe, normalized ZIP for Android."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import stat
import sys
import zipfile
from pathlib import Path, PurePosixPath
from typing import Iterable

MAX_FILES = 50_000
MAX_UNPACKED_BYTES = 1024 * 1024 * 1024
MAX_COMPRESSION_RATIO = 1_000
EXECUTABLE_SUFFIXES = {".bat", ".com", ".exe"}

CONFIG_VALUES = {
    "sdl": {
        "output": {"texture"},
        "fullscreen": {"true", "false"},
        "fullresolution": {"desktop", "original"},
        "autolock": {"true", "false"},
        "waitonerror": {"true", "false"},
    },
    "dosbox": {
        "machine": {"hercules", "cga", "tandy", "pcjr", "ega", "vgaonly", "svga_s3"},
        "memsize": {str(value) for value in range(8, 65, 8)},
        "nosound": {"true", "false"},
    },
    "cpu": {
        "core": {"auto", "normal", "dynamic", "simple", "prefetch"},
        "cycles": {"auto", "max"},
        "cputype": {"auto", "386", "386_slow", "486", "pentium"},
        "cyclesup": {str(value) for value in range(1, 101)},
        "cyclesdown": {str(value) for value in range(1, 101)},
    },
    "render": {
        "scaler": {"none", "normal2x", "normal3x", "advmame2x", "advinterp2x", "hq2x", "hq3x", "2xsai"},
        "aspect": {"true", "false"},
    },
    "mixer": {
        "rate": {"22050", "44100", "48000"},
        "blocksize": {"512", "1024", "2048", "4096"},
        "prebuffer": {"10", "20", "25", "40", "50", "60", "80"},
    },
}
BASE_CONFIG_KEYS = {
    "sdl": {"output", "fullscreen", "fullresolution", "autolock", "waitonerror"},
    "dosbox": {"machine", "memsize", "nosound"},
    "cpu": {"core", "cycles", "cputype", "cyclesup", "cyclesdown"},
    "render": {"scaler", "aspect"},
    "mixer": {"rate", "blocksize", "prebuffer"},
}
SAFE_AUTOEXEC = {"@echo off", "mount c .", "c:"}


def is_allowed_config_value(section: str, key: str, value: str) -> bool:
    if section == "cpu" and key in {"cycles", "cyclesup", "cyclesdown"}:
        if not value.isdigit():
            return value in CONFIG_VALUES[section][key]
        number = int(value)
        if key == "cycles":
            return 100 <= number <= 1_000_000
        return 1 <= number <= 100
    return value in CONFIG_VALUES.get(section, {}).get(key, set())


class ImportFailure(Exception):
    def __init__(self, message: str, incompatibilities: list[str] | None = None):
        super().__init__(message)
        self.incompatibilities = incompatibilities or []


def safe_archive_path(name: str) -> str:
    normalized = name.replace("\\", "/")
    path = PurePosixPath(normalized)
    if (
        not normalized
        or normalized.startswith("/")
        or re.match(r"^[A-Za-z]:", normalized)
        or ":" in normalized
        or any(part in {"", ".", ".."} for part in normalized.split("/"))
    ):
        raise ImportFailure(f"unsafe archive path: {name!r}")
    return path.as_posix()


def _read_directory(root: Path) -> list[tuple[str, bytes]]:
    entries: list[tuple[str, bytes]] = []
    total = 0
    for path in root.rglob("*"):
        if path.is_symlink():
            raise ImportFailure(f"symbolic links are not supported: {path.relative_to(root)}")
        if not path.is_file():
            continue
        name = safe_archive_path(path.relative_to(root).as_posix())
        data_size = path.stat().st_size
        total += data_size
        if total > MAX_UNPACKED_BYTES:
            raise ImportFailure("game files exceed the 1 GiB unpacked size limit")
        entries.append((name, path.read_bytes()))
        if len(entries) > MAX_FILES:
            raise ImportFailure("game contains more than 50,000 files")
    return entries


def _read_zip(path: Path) -> list[tuple[str, bytes]]:
    entries: list[tuple[str, bytes]] = []
    seen: set[str] = set()
    total = 0
    try:
        with zipfile.ZipFile(path) as archive:
            infos = [info for info in archive.infolist() if not info.is_dir()]
            if len(infos) > MAX_FILES:
                raise ImportFailure("archive contains more than 50,000 files")
            for info in infos:
                name = safe_archive_path(info.filename)
                if name.casefold() in seen:
                    raise ImportFailure(f"duplicate archive path (case-insensitive): {name}")
                seen.add(name.casefold())
                if info.flag_bits & 0x1:
                    raise ImportFailure(f"encrypted archive entry is unsupported: {name}")
                mode = info.external_attr >> 16
                if stat.S_ISLNK(mode):
                    raise ImportFailure(f"symbolic links are not supported: {name}")
                total += info.file_size
                if total > MAX_UNPACKED_BYTES:
                    raise ImportFailure("archive exceeds the 1 GiB unpacked size limit")
                if info.file_size and not info.compress_size:
                    raise ImportFailure(f"invalid compression size for {name}")
                if info.compress_size and info.file_size / info.compress_size > MAX_COMPRESSION_RATIO:
                    raise ImportFailure(f"compression ratio exceeds the safety limit: {name}")
                entries.append((name, archive.read(info)))
    except (OSError, zipfile.BadZipFile, RuntimeError) as error:
        raise ImportFailure(f"could not read ZIP archive: {error}") from error
    return entries


def _parse_dosbox_config(
    content: bytes, source: str
) -> tuple[dict[str, dict[str, str]], list[str], list[str]]:
    try:
        text = content.decode("latin-1")
    except UnicodeDecodeError as error:
        raise ImportFailure(f"{source} is not valid DOSBox configuration text") from error

    section = ""
    overrides: dict[str, dict[str, str]] = {}
    autoexec: list[str] = []
    incompatibilities: list[str] = []
    for number, raw_line in enumerate(text.splitlines(), start=1):
        line = raw_line.strip()
        if not line or line.startswith(("#", ";")):
            continue
        section_match = re.fullmatch(r"\[([A-Za-z0-9_-]+)\]", line)
        if section_match:
            section = section_match.group(1).lower()
            continue
        if section == "autoexec":
            command = line.strip()
            if command.lower() not in SAFE_AUTOEXEC:
                autoexec.append(command)
            continue
        if "=" not in line:
            incompatibilities.append(f"{source}:{number}: unsupported configuration statement {line!r}")
            continue
        key, value = (part.strip() for part in line.split("=", 1))
        key = key.lower()
        value = value.lower()
        allowed = CONFIG_VALUES.get(section, {})
        if key not in allowed:
            incompatibilities.append(
                f"{source}:{number}: unsupported [{section}] option {key!r}"
            )
        elif not is_allowed_config_value(section, key, value):
            incompatibilities.append(
                f"{source}:{number}: unsupported value {value!r} for [{section}] {key}"
            )
        elif key not in BASE_CONFIG_KEYS.get(section, set()):
            incompatibilities.append(
                f"{source}:{number}: [{section}] {key} cannot be applied by this runtime"
            )
        else:
            overrides.setdefault(section, {})[key] = value
    if autoexec:
        incompatibilities.append(
            f"{source}: custom [autoexec] commands are not supported; configure a DOS launch file instead"
        )
    return overrides, autoexec, incompatibilities


def _is_config(name: str) -> bool:
    return PurePosixPath(name).name.casefold() == "dosbox.conf"


def normalize_entries(
    entries: Iterable[tuple[str, bytes]], title: str, game_id: str
) -> tuple[list[tuple[str, bytes]], dict, list[str]]:
    seen: set[str] = set()
    payload: list[tuple[str, bytes]] = []
    configs: list[tuple[str, bytes]] = []
    for name, data in entries:
        clean_name = safe_archive_path(name)
        if clean_name.casefold() in seen:
            raise ImportFailure(f"duplicate game path (case-insensitive): {clean_name}")
        seen.add(clean_name.casefold())
        parts = PurePosixPath(clean_name).parts
        if parts and parts[0].casefold() == ".jsdos":
            if _is_config(clean_name):
                configs.append((clean_name, data))
            continue
        if _is_config(clean_name):
            configs.append((clean_name, data))
            continue
        payload.append((clean_name, data))

    incompatibilities: list[str] = []
    overrides: dict[str, dict[str, str]] = {}
    autoexec: list[str] = []
    for name, content in configs:
        parsed, commands, issues = _parse_dosbox_config(content, name)
        for section, values in parsed.items():
            overrides.setdefault(section, {}).update(values)
        autoexec.extend(commands)
        incompatibilities.extend(issues)

    executables = [
        name for name, _ in payload
        if PurePosixPath(name).suffix.casefold() in EXECUTABLE_SUFFIXES
    ]
    if not executables:
        raise ImportFailure(
            "no .bat, .com, or .exe launch file was found",
            incompatibilities,
        )

    archive_name = "game.zip"
    normalized = sorted(payload, key=lambda item: (item[0].casefold(), item[0]))
    manifest = {
        "schemaVersion": 1,
        "gameId": game_id,
        "title": title,
        "archive": archive_name,
        "dosExecutables": sorted(executables, key=str.casefold),
        "dosboxOverrides": {
            section: dict(sorted(values.items()))
            for section, values in sorted(overrides.items())
        },
        "autoexec": autoexec,
        "warnings": [],
        "incompatibilities": incompatibilities,
        "sourceSha256": hashlib.sha256(
            b"".join(name.encode("utf-8") + b"\0" + data for name, data in normalized)
        ).hexdigest(),
    }
    return normalized, manifest, incompatibilities


def write_normalized_zip(entries: list[tuple[str, bytes]], destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(destination, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
        for name, data in entries:
            info = zipfile.ZipInfo(name)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (stat.S_IFREG | 0o644) << 16
            archive.writestr(info, data)


def normalize(
    source: Path, title: str, game_id: str, destination: Path
) -> tuple[dict, list[str]]:
    if source.is_dir():
        entries = _read_directory(source)
    elif source.is_file() and source.suffix.casefold() in {".zip", ".jsdos"}:
        entries = _read_zip(source)
    else:
        raise ImportFailure("input must be a directory, .zip, or .jsdos file")
    normalized, manifest, incompatibilities = normalize_entries(entries, title, game_id)
    if incompatibilities:
        raise ImportFailure(
            "input contains DOSBox features this runtime cannot preserve",
            incompatibilities,
        )
    write_normalized_zip(normalized, destination)
    return manifest, incompatibilities


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--title", required=True)
    parser.add_argument("--game-id", required=True)
    parser.add_argument("--output-zip", type=Path, required=True)
    parser.add_argument("--output-manifest", type=Path, required=True)
    args = parser.parse_args(argv)
    report = {
        "input": str(args.input),
        "title": args.title,
        "gameId": args.game_id,
        "status": "failed",
        "incompatibilities": [],
    }
    try:
        manifest, _ = normalize(args.input, args.title, args.game_id, args.output_zip)
        report.update(manifest)
        report["status"] = "ready"
    except ImportFailure as error:
        report["error"] = str(error)
        report["incompatibilities"] = error.incompatibilities
    args.output_manifest.parent.mkdir(parents=True, exist_ok=True)
    args.output_manifest.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))
    return 0 if report["status"] == "ready" else 2


if __name__ == "__main__":
    sys.exit(main())
