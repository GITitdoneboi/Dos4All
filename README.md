# DOS2Android

DOS2Android packages legally obtained DOS programs as independent, offline
Android applications without implementing a new emulator. The project extends
the native Android port in
[`upstream/whereq-dosbox`](upstream/whereq-dosbox) and keeps all DOSBox source
and licenses separate from project-owned runtime, importer, and packaging code.

## Current milestone

The verified work now includes a reproducible WhereQ-DOSBox baseline and an
initial standalone APK packaging path:

- upstream commit `1c9a6f995a238fd64666422f52660e9efc48edd6`
- Android NDK `30.0.16248370`
- ARM64 `libdosbox.so` build verified
- original Gradle APK build verified
- original app installed and shown at the DOS prompt on an x86_64 Android
  emulator
- synthetic game APK generated, signed, and checked for unique package metadata
- seven importer tests pass for ZIP/`.jsdos` normalization and incompatibility
  handling

The universal synthetic smoke APK reached DOSBox's first rendered frame on the
Retroid Pocket 6 (ARM64) and an x86_64 emulator. Android's notification
permission prompt appeared only after DOSBox started and was left unanswered.
The selected control profile also seeds each game's initial touch mode and
D-pad output and relative-mouse sensitivity; other coordinate mappings are not
yet interpreted.
Alien Carnage is not bundled because its posted freeware terms restrict
re-using the game materials in another project.

See [COMPATIBILITY.md](COMPATIBILITY.md) for the evidence boundary.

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
For the initial packaging command and its limits, see the packaging section in
[BUILD.md](BUILD.md).
The Windows desktop front end is documented in [gui/README.md](gui/README.md).

## Legal boundary

Only process game assets that you own or are otherwise authorized to use.
DOS2Android never downloads or redistributes commercial games. Import failures
must identify missing or incompatible files instead of substituting assets.

The emulator and imported third-party software retain their upstream licenses.
See [NOTICE.md](upstream/whereq-dosbox/NOTICE), [COPYING](upstream/whereq-dosbox/COPYING),
and [upstream provenance](upstream/UPSTREAMS.json).
Generated runtime privacy behavior is documented in
[documentation/PRIVACY.md](documentation/PRIVACY.md).
