<div align="center">

<img src="android-app/icon-source/app-icon-for-android.jpg" alt="Dos4All icon" width="128">

# Dos4All

**Your DOS games. One Android library.**

Discover games, import `.jsdos` bundles, and play with touch or a controller
using an emulator packaged on your device.

[Get started](#get-started) · [Features](#features) · [Build](#build-from-source) · [User guide](documentation/USER_GUIDE.md) · [Compatibility](documentation/PROVIDER_COMPATIBILITY.md)

</div>

---

## Features

| Discover | Play | Keep |
| --- | --- | --- |
| Browse supported Internet Archive, eXoDOS and RGB Classic Games catalogues | Run supported games through the locally packaged js-dos player | Install supported games for offline play and keep per-game DOS saves |
| Search, sort, filter by available year data and explore shuffled tiles | Use touch controls, an on-screen keyboard or a gamepad | Return to favorites and your ten most recently played games |
| View available artwork and source attribution | Configure controller mappings and MIDI sound options | Remove downloaded content without deleting saves |

Games over 512 MiB require confirmation before downloading. Provider access,
storage, integrity and extraction safety checks still apply.

## Get started

1. Install the Android APK from [GitHub Releases](https://github.com/GITitdoneboi/Dos4Android/releases/latest).
2. Open **Browse Online** to explore supported catalogues, or import an existing
   `.jsdos` bundle from your device.
3. Choose a game and select **Play**. Use **Save to device** where available
   to keep the game accessible offline.
4. Open **Settings** for controller mappings, SoundFonts and optional MT-32
   ROM selection. MT-32 ROMs are not included.

Online catalogues and initial downloads need an internet connection. Installed
games and the packaged emulator do not require a CDN at launch.
An APK signed with a different key cannot update an existing installation.
Uninstalling the old app removes its app data and saves.

## Compatibility and content

Dos4All is an emulator and library, **not a collection of licensed games**.
No commercial games or MT-32 ROMs are bundled. Public availability is not a
license; users are responsible for checking rights to content they acquire.
Provider restrictions remain in effect.

Not every DOS release works: some require unsupported startup commands, disc
layouts, external drives or files from another game. These are reported rather
than silently converted. Real-game and physical-device coverage is incomplete.
See the [user guide](documentation/USER_GUIDE.md),
[compatibility matrix](documentation/PROVIDER_COMPATIBILITY.md) and
[licensing notes](LICENSING.md) for details.

## Build from source

The Android project requires a locally built js-dos runtime. Follow the
[build guide](BUILD.md) for the pinned source versions, Emscripten setup,
runtime build, Android SDK requirements and tests. The optional
`upstream/whereq-dosbox` tree is a reference backend, not the current player.

## Project resources

- [User guide](documentation/USER_GUIDE.md) — controls, library and providers
- [Architecture](ARCHITECTURE.md) — app and provider boundaries
- [Build and verification](BUILD.md) — reproducible runtime and Android builds
- [Licensing](LICENSING.md) — content policy and third-party notices
- [Progress](PROGRESS.md) — verified milestones and limitations

js-dos and related emulator components have GPL and other third-party license
requirements. Source references and notices are documented in the build and
licensing guides and included with the packaged runtime.
