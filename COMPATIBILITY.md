# Dos4All compatibility evidence

This matrix separates current Dos4All evidence from the optional native
WhereQ-DOSBox reference. Compile success is not a game-compatibility result.
Provider research and supported interfaces are in
[documentation/PROVIDER_COMPATIBILITY.md](documentation/PROVIDER_COMPATIBILITY.md).

## Current Dos4All app

| Capability | Status | Evidence and limits |
|---|---|---|
| Android app identity | Verified | One package ID, `com.dos4all.library`; no per-game packages |
| Local `.jsdos` import | Verified | Complete ZIP accepted only with `.jsdos/dosbox.conf`; size, expanded bytes, entry count, and unsafe paths are checked |
| Duplicate detection | Verified | Imported bytes receive a SHA-256 identity; repeated content reuses the library entry |
| Bundled runtime | Verified | js-dos 8.5.4 and emulators 8.5.3 are generated from pinned source and packaged as local JS/WASM assets |
| Synthetic game launch | Verified on Android 15 x86_64 emulator | Temporary DOS program imported and displayed; emulator Wi-Fi and mobile data were disabled during relaunch |
| Library persistence | Verified on Android 15 x86_64 emulator | Imported test entry survived app force-stop/restart |
| Responsive library card layout | Verified on Android 15 x86_64 emulator | A single landscape card stayed within a bounded cover-grid width |
| Favorites and recent filter | Verified on Android 15 x86_64 emulator | Favorite persisted across APK update/restart; launched game appeared in Recent |
| Retroid Pocket 6 | Partial install evidence only | Android 13/arm64-v8a accepted the revised debug APK as an in-place update with matching SHA-256; lock screen remained active, so UI/gameplay was not tested |
| Alien Carnage | Title screen displayed on Android 15 x86_64 emulator via launcher | Published freeware ZIP and player-page startup settings launched in the local player; gameplay, audio and physical-device behavior remain unverified |
| Captain Comic | Start menu displayed on Android 15 x86_64 emulator via launcher | Gameplay, audio and physical-device behavior unverified |
| RGB Classic Games launcher | Parser survey of live site; 2 games launched on emulator | 376 catalog games; 347 compatible js-dos pages (14 batch startups unverified); 22 Boxedwine and 7 missing/broken pages reported as unsupported; Alien Force message verified |
| Pause/resume UI | Smoke-tested on Android 15 x86_64 emulator | Player paused and resumed with the synthetic bundle |
| Save-progress action | Smoke-tested on Android 15 x86_64 emulator | js-dos save action returned feedback; no changed game files were available to test persistence |
| Fallback touch controls | UI smoke-tested on Android 15 x86_64 emulator | Virtual-key and pointer modes loaded and toggled; direct-touch mapping/gesture unit tests pass; game response to input is not verified |
| Per-game control-mode override | Verified on Android 15 x86_64 emulator | Pointer mode restored after relaunching the synthetic game; focused tests confirm per-game key isolation |
| RGB Classic Games clean player | Intro displayed on Android 15 x86_64 emulator | Session-only ZIP fetch; local runtime; online-session saves unavailable |
| Gameplay speed (SkyRoads) | Measured on Android 15 x86_64 emulator only | Site config `cycles:"auto"` runs real-mode games at a fixed 3000 cycles/ms (js-dos `cpuMax`), the same setting the site's js-dos 6 page requests; first picture ≈6–9 s after `ci-ready`. Per-game Max (`auto_adjust:1`) reached 14–36k cycles/ms with realtime 0.65–0.73 (host saturated) and first picture 3.65 s, but lowered rendered frames/s (≈4–30 vs ≈25–49). Retroid speed not measured (locked); gameplay-timing correctness at higher speeds unverified per game |
| Single-page launcher grid | Verified on Android 15 x86_64 emulator | 376 games in one scrolling grid; thumbnails load progressively; Retroid UI not observed |
| Gamepad remapping | Partial emulator evidence | Start down/up injected via ADB reached js-dos as Enter; a dialog override was restored; physical hardware, axes and game-specific bindings remain unverified |
| Audio, save persistence with changed files, performance | Not verified | Requires a compatible game that changes files and broader device testing |
| Online providers and downloads | In progress | Internet Archive browsing and RGB Classic Games catalog access are online; Alien Carnage session fetch is not an offline download |
| Release APK | Not available | Current 13 MiB artifact is a debug/test APK, not suitable for release distribution |

## Optional native reference backend

The preserved WhereQ-DOSBox baseline was previously built for ARM64 and
x86_64, and the original native application was smoke-tested on an Android 15
x86_64 emulator and Retroid Pocket 6. Those results apply only to the
WhereQ-based reference build; they do not establish Dos4All runtime behavior.
See [BUILD.md](BUILD.md) and `android-runtime/UPSTREAM.md`.

The current app is based on js-dos in a local WebView, not the native reference.
The js-dos v8 mobile documentation marks mobile support as work in progress;
v7 mobile configurations are supported by the v8 player, but real-game
compatibility and physical-device input still require validation.
