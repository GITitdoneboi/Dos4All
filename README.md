# Dos4All

Dos4All is planned as one Android app for discovering and playing a library of
existing DOS games. It will prefer complete `.jsdos` bundles and reuse their
startup configuration and touch definitions in a locally packaged js-dos
WebView runtime. Catalogue providers remain separate from the emulator backend;
provider-hosted games can remain link-only when no supported acquisition API or
redistribution permission is established.

## Current state

Provider interfaces, licensing boundaries, `.jsdos` layout, js-dos Player API,
touch controls, and save hooks have been researched and recorded in
[the compatibility matrix](documentation/PROVIDER_COMPATIBILITY.md). The
Android app now imports and indexes complete local `.jsdos` ZIP bundles and
builds with the pinned js-dos 8.5.4 WebView runtime packaged locally. Catalogue
providers and real-game validation remain in progress. A synthetic bundle has
been imported and launched offline in the x86_64 Android emulator; the Retroid
screen was locked during this test, so no physical gameplay result is claimed.
See [PROGRESS.md](PROGRESS.md) for verified milestones and
[ARCHITECTURE.md](ARCHITECTURE.md) for component boundaries.

The preserved WhereQ-DOSBox baseline and synthetic standalone packaging work
remain in repository history and legacy folders; the product direction is now
one universal library app, not one APK per game. Alien Carnage is not a
redistributable fixture under its posted license. See [LICENSING.md](LICENSING.md).

## Repository map

| Path | Purpose |
|---|---|
| `android-app/` | Dos4All Android library application and local bundle player |
| `emulator/jsdos/` | js-dos runtime pin and integration |
| `emulator/native/` | Optional native backend investigation |
| `providers/` | Local, Internet Archive, and future provider adapters |
| `library/`, `metadata/`, `downloads/` | Library records, provenance, bundle cache |
| `control-profiles/` | Reusable touch/controller behavior |
| `tests/` | Licensed fixtures and automated tests |
| `documentation/` | Provider, compatibility, and verification evidence |
| `upstream/whereq-dosbox/` | Preserved native baseline; do not modify |
| `packager/`, `gui/` | Historical per-game generator, no longer active product work |

## Legacy baseline build

The verified WhereQ-DOSBox native baseline can still be reproduced on Windows
with Microsoft OpenJDK 21 and the pinned Android SDK components:

```powershell
.\build-tools\Bootstrap-AndroidSdk.ps1 -AcceptLicenses
.\build-tools\Build-Upstream.ps1 -Abis arm64-v8a,x86_64 -PackageApk
```

This builds the preserved native reference application, not the planned Dos4All
library application. See [BUILD.md](BUILD.md) and
[COMPATIBILITY.md](COMPATIBILITY.md) for the evidence boundary.
