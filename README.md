<div align="center">

<img src="android-app/icon-source/app-icon-for-android.jpg" alt="Dos4All icon" width="128">

# Dos4All

**Your DOS games. One Android library.**

Discover DOS games, import existing `.jsdos` bundles, and play through a locally
packaged js-dos runtime. Browse supported online catalogues, keep selected games
for offline use, and preserve per-game DOS files independently of downloaded
game bundles.

[Get started](#get-started) · [Features](#features) · [Architecture](#how-it-works) · [Build](BUILD.md) · [User guide](documentation/USER_GUIDE.md) · [Compatibility](COMPATIBILITY.md)

</div>

---

## What it is

Dos4All is a **single Android application** that manages a library of DOS games.
It is not a per-game APK generator and it does not bundle a commercial game
collection. Catalogue providers, local game storage, and the emulator backend
are separate parts of the application.

The active player is **js-dos 8.5.4 running in an Android WebView**, with the
required JavaScript, worker, WebAssembly, and audio assets built and packaged
locally. Launching an installed game does not depend on a remote emulator CDN.
An optional preserved WhereQ-DOSBox native project remains in the repository
for reference and comparison; it is **not** the current Dos4All player.

## Features

| Discover and import | Play | Keep |
| --- | --- | --- |
| Browse Internet Archive MS-DOS games, eXoDOS, and RGB Classic Games | Run through the locally packaged js-dos player | Install selected provider games for offline launch |
| Search, sort, filter by available year data, and browse artwork where available | Preserve supported bundle startup configuration and embedded touch layers | Import local `.jsdos` bundles and index them by content hash |
| Open link-only catalogues without pretending they support downloads | Use touch, the on-screen keyboard, or configurable Android gamepad mappings | Keep favorites, recent history, and per-game DOS filesystem data |
| See source attribution and provider restrictions | Configure supported MIDI/SoundFont options and game controls | Remove an installed bundle without deleting that game's saves |

Additional implemented behavior includes:

- **Local bundles:** import complete `.jsdos` ZIP bundles, validate their
  structure and paths, and deduplicate identical content using SHA-256.
- **Internet Archive:** use its documented search and metadata interfaces;
  verify supported ZIP downloads against provider checksums and reject
  restricted or unsupported content.
- **eXoDOS:** browse individual game archives and translate a deliberately
  bounded subset of DOSBox configurations and startup batches. Unsupported
  settings, missing dependencies, unsafe paths, and ambiguous launch targets
  are reported rather than silently rewritten.
- **RGB Classic Games:** parse supported catalogue/player pages and launch
  compatible releases in the local player. Unsupported player types remain
  clearly identified.
- **Controls:** preserve bundle-defined js-dos controls and provide optional
  app-level keyboard, pointer/mouse, and per-game gamepad mapping features.
- **Persistence:** separate downloaded bundle cache from per-game DOS
  filesystem changes. This is file persistence, not a general emulator
  save-state system.
- **Audio:** the packaged worker includes an offline FluidSynth integration
  for supported General MIDI use with an explicitly available SoundFont.
  User-supplied MIDI assets and MT-32 ROMs are not bundled.

Games larger than 512 MiB require confirmation before transfer. Download,
storage, checksum, archive validation, and provider access restrictions still
apply.

## Get started

### Install

Download the published **Dos4All 1.0.0** APK from [GitHub Releases](https://github.com/GITitdoneboi/Dos4All/releases/latest). The published release requires Android 8.0 (API 26) or newer. Its APK SHA-256 is:

\`\`\`text
2404add6991ef30d8135b5666a5be16df7263bc408c016153e1701f475503369
\`\`\`

The documented source build workflow produces a **debug APK** for development
and testing. A release build from the Gradle project is unsigned and must be
aligned, signed with the release owner's key, and signature-checked before
distribution. A build signed with a different key cannot update an existing
installation; uninstalling the old app removes its app data and saves.

### Use the library

1. Open **Browse Online** to explore a supported catalogue, or use the Android
   file picker to import a local `.jsdos` bundle.
2. Select a game and choose **Play**.
3. Use **Save to device** when the provider offers a supported install path and
   you want an offline copy.
4. Find installed games under **Local Installs**. Use favorites and **History**
   to return to games you have played.
5. Open **Settings** or a game's management menu to configure supported
   controls and MIDI assets.

Online catalogue browsing and first-time provider downloads require a network
connection. The packaged player and installed game bundles can launch without
a CDN or provider metadata request.

See the [User Guide](documentation/USER_GUIDE.md) for the current screens,
controls, providers, import behavior, and storage details.

## How it works

```mermaid
flowchart TD
    UI[Android library UI] --> Providers[Provider adapters]
    UI --> Local[Local bundle importer]
    Providers --> Records[Normalized game records]
    Local --> Bundles[Validated .jsdos bundles]
    Records --> Cache[Installed bundle cache]
    Bundles --> Cache
    Cache --> Player[js-dos player interface]
    Player --> WebView[Local Android WebView]
    WebView --> Runtime[Packaged JavaScript, workers and WASM]
    Player --> Saves[Per-game DOS filesystem data]
    Optional[WhereQ native reference] -. optional comparison .-> Player
```

Provider adapters handle catalogue discovery, metadata, artwork, attribution,
acquisition capabilities, and source restrictions. The player accepts a
normalized launch request and does not depend on a particular catalogue.
Complete local `.jsdos` bundles retain their startup configuration and
embedded controls; Dos4All does not silently convert an arbitrary game's
configuration to make it appear compatible.

The app's downloaded bundle cache and per-game filesystem saves are separate.
Removing an installed bundle does not remove that game's saved DOS files.
These saves are not snapshots of emulator memory or CPU state.

See [ARCHITECTURE.md](ARCHITECTURE.md) for subsystem boundaries, storage,
runtime behavior, and the optional native-backend comparison.

## Compatibility and current verification

DOS compatibility is configuration- and release-specific. A title appearing
in a provider catalogue does not mean that every release, startup script,
disc layout, hardware configuration, or game mode is supported.

The eXoDOS importer accepts a constrained set of settings and DOS batch
commands. It rejects unsupported requirements rather than silently dropping
them or substituting different hardware/audio behavior. Examples of remaining
limitations include some external SoundFont and MT-32 requirements, GUS
patch dependencies, unsupported memory policies, multi-disc or external-drive
layouts, and complex startup scripts.

The repository's recorded test evidence includes:

- Focused provider/importer, Android, control, audio, lifecycle, and storage
  regressions.
- Synthetic offline bundle import and player tests.
- Android 15 x86_64 emulator startup checks using the packaged worker, including
  sampled eXoDOS and Internet Archive releases.
- Short functional MIDI/PCM and filesystem-save lifecycle checks in the
  emulator environment.

These results are **not** a claim that every catalogue title is playable.
Brief startup/title-screen observations are not full gameplay verification.
Emulator results are not physical-device evidence; current physical Retroid
Pocket 6 coverage remains incomplete. Consult the [compatibility matrix](COMPATIBILITY.md)
and [progress log](PROGRESS.md) for per-title results, exact test boundaries,
known blockers, and the latest recorded milestones.

## Build from source

The Android application packages a locally built js-dos runtime. A normal
Android build therefore requires building the runtime first.

The detailed [Build and verification guide](BUILD.md) documents pinned source
revisions, Windows prerequisites, Android SDK/NDK versions, Emscripten setup,
runtime patches, Gradle commands, focused tests, emulator WebView regressions,
and release signing.

At a high level:

1. Prepare the Android SDK and Java toolchain using the documented bootstrap
   script.
2. Install Node.js, Corepack, CMake, Ninja, and Emscripten SDK 5.0.2.
3. Build the pinned js-dos runtime and its patched emulator dependencies using
   `build-tools/Build-JsDosRuntime.ps1`.
4. Run Android unit tests and assemble the debug APK from `android-app`.
5. Run the documented Node and optional WebView regression suites.

For exact commands and required environment setup, follow [BUILD.md](BUILD.md);
do not treat the optional WhereQ build as the current application build.

## Project documentation

- [User Guide](documentation/USER_GUIDE.md) — installation, library use,
  controls, provider behavior, and storage.
- [Architecture](ARCHITECTURE.md) — provider/player separation, runtime design,
  and persistence boundaries.
- [Build and verification](BUILD.md) — pinned dependencies, reproducible
  builds, tests, emulator validation, and release signing.
- [Compatibility matrix](COMPATIBILITY.md) — sampled game results,
  configuration support, and known limitations.
- [Provider compatibility research](documentation/PROVIDER_COMPATIBILITY.md) —
  provider interfaces, acquisition surfaces, and integration decisions.
- [Progress log](PROGRESS.md) — implementation milestones and evidence.
- [Changelog](CHANGELOG.md) — recorded changes.
- [Licensing](LICENSING.md) — third-party notices and content policy.

## Games, licensing, and third-party software

Dos4All is an emulator and library manager, **not a licence to acquire or
redistribute games**. Commercial games, BIOS files, MT-32 ROMs, and a general
game collection are not included. Public availability or a provider download
link does not establish permission to download, cache, modify, or redistribute
a game. Users are responsible for checking the rights applying to content
they acquire; provider restrictions remain in force.

The packaged runtime includes third-party components with their own licence
and corresponding-source obligations. js-dos and related emulator components
include GPL-licensed code; FluidSynth and other dependencies carry additional
licence terms. Notices and source references are maintained in the repository
and packaged runtime. See [LICENSING.md](LICENSING.md) and [BUILD.md](BUILD.md)
before building or distributing modified binaries.

---

<div align="center">

**One library. One local player. Your DOS collection.**

</div>
