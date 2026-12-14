# DOS2Android

DOS2Android packages legally obtained DOS programs as independent, offline
Android applications without implementing a new emulator. The project extends
the native Android port in
[`upstream/whereq-dosbox`](upstream/whereq-dosbox) and keeps all DOSBox source
and licenses separate from project-owned runtime, importer, and packaging code.

## Current milestone

The first milestone is a reproducible WhereQ-DOSBox baseline:

- upstream commit `1c9a6f995a238fd64666422f52660e9efc48edd6`
- Android NDK `30.0.16248370`
- ARM64 `libdosbox.so` build verified
- original Gradle APK build verified
- original app installed and shown at the DOS prompt on an x86_64 Android
  emulator
- persistent output, game-specific packaging, and `.jsdos` import are not yet
  represented as complete project features

No physical Android device has been tested. See [COMPATIBILITY.md](COMPATIBILITY.md)
for the evidence boundary.

## Repository map

| Path | Purpose |
|---|---|
| `upstream/` | Unmodified emulator source and immutable provenance |
| `android-runtime/` | DOS2Android-owned Android changes and runtime UI |
| `packager/` | Windows-oriented APK packaging pipeline |
| `importers/` | Directory, ZIP, and `.jsdos` input adapters |
| `control-profiles/` | Reusable touchscreen and controller mappings |
| `game-profiles/` | Per-game launch, import, and control configuration |
| `build-tools/` | Pinned bootstrap and native build automation |
| `tests/` | Automated importer, packager, and runtime tests |
| `gui/` | Separate Windows graphical front end |
| `documentation/` | Design and verification records |
| `output/` | Generated APKs and reports; not committed |

## Build the upstream baseline on Windows

1. Install Microsoft OpenJDK 21 and review the Google Android SDK license.
2. Install the pinned Android components:

```powershell
.\build-tools\Bootstrap-AndroidSdk.ps1 -AcceptLicenses
```

3. Build ARM64 native code and the original APK:

```powershell
.\build-tools\Build-Upstream.ps1 -Abis arm64-v8a -PackageApk
```

For emulator validation, also build `x86_64`:

```powershell
.\build-tools\Build-Upstream.ps1 -Abis arm64-v8a,x86_64 -PackageApk
```

Full commands, tool versions, and troubleshooting are in [BUILD.md](BUILD.md).

## Legal boundary

Only process game assets that you own or are otherwise authorized to use.
DOS2Android never downloads or redistributes commercial games. Import failures
must identify missing or incompatible files instead of substituting assets.

The emulator and imported third-party software retain their upstream licenses.
See [NOTICE.md](upstream/whereq-dosbox/NOTICE), [COPYING](upstream/whereq-dosbox/COPYING),
and [upstream provenance](upstream/UPSTREAMS.json).
