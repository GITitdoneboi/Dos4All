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
| Retroid Pocket 6 | Physical test, Android 13/arm64-v8a | The debug APK installed in place with a matching SHA-256. A temporary WebView-inspection build verified the saved-Max warning, original-speed fallback and SkyRoads gameplay input; audio and physical controller input remain unverified. |
| Alien Carnage | Title screen displayed on Android 15 x86_64 emulator via launcher | Published freeware ZIP and player-page startup settings launched in the local player; gameplay, audio and physical-device behavior remain unverified |
| Captain Comic | Start menu displayed on Android 15 x86_64 emulator via launcher | Gameplay, audio and physical-device behavior unverified |
| RGB Classic Games launcher | Parser survey of live site; 2 games launched on emulator | 376 catalog games; 347 compatible js-dos pages (14 batch startups unverified); 22 Boxedwine and 7 missing/broken pages reported as unsupported; Alien Force message verified |
| Pause/resume UI | Smoke-tested on Android 15 x86_64 emulator | Player paused and resumed with the synthetic bundle |
| eXoDOS compatibility result picker | Verified on Retroid Pocket 6, Android 13 / ARM64 | Opened the inline picker during a live Pune (1995) eXoDOS session; selected Working, Not working and Unknown; each selection updated the pause-menu result. Closing the game showed the reset Unknown state on the catalogue card. No Java-bridge errors or app crashes were observed after the receiver fix. |
| Save-progress action | Smoke-tested on Android 15 x86_64 emulator | js-dos save action returned feedback; no changed game files were available to test persistence |
| Fallback touch controls | UI smoke-tested on Android 15 x86_64 emulator | Virtual-key and pointer modes loaded and toggled; direct-touch mapping/gesture unit tests pass; game response to input is not verified |
| Per-game control-mode override | Verified on Android 15 x86_64 emulator | Pointer mode restored after relaunching the synthetic game; focused tests confirm per-game key isolation |
| RGB Classic Games clean player | Intro displayed on Android 15 x86_64 emulator | Session bundle is staged locally; Installed copy is optional. DOS file-save wiring is implemented and not yet device-verified. |
| SkyRoads speed | Retroid Pocket 6, Android 13 ARM64, WebView 109.0.5414.123 | Source `cycles:auto`: archive 591,202 bytes in 1.48 s; first picture 6.05 s after `ci-ready`; later intro frame callbacks about 26/s. Fixed 20000: first picture 1.04 s after `ci-ready`; later intro callbacks about 26/s. These are single runs of different intro phases, not gameplay benchmarks. With a saved Max override, the inspection build displayed the warning, fell back to 3000 cycles and reached a playable level; injected controller commands moved the ship and frame callbacks were ~18–32/s in the observed period. Sound, physical controller latency and higher-cycle game timing remain unverified. Former Max override reached 2,000,000 cycles, showed 4950% in js-dos and produced no further frame callbacks for 45 s; it is now disabled. The prior tick ratio was incorrectly described as a realtime/host-saturation measurement; it does not establish host saturation. |
| Single-page launcher grid | Verified on Android 15 x86_64 emulator | 376 games in one scrolling grid; thumbnails load progressively; Retroid UI not observed |
| Gameplay chrome timeout | Verified on Android 15 x86_64 emulator | Toolbar and sidebar disappear after idle; the game expands with its frame aspect ratio and returns to the smaller viewport on touch. An injected Enter advanced Captain Comic while chrome was hidden. Physical controller and direct-touch accuracy across resizing remain unverified. |
| Gamepad remapping | Partial emulator evidence | Start down/up injected via ADB reached js-dos as Enter; a dialog override was restored; physical hardware, axes and game-specific bindings remain unverified |
| Audio, save persistence with changed files, performance | Not verified | Requires a compatible game that changes files and broader device testing |
| Internet Archive local launch | Verified on Android 15 x86_64 emulator for two releases | Text Invaders reached gameplay using an injected controller mapping; ESTLIPP displayed its flag. Those runs used the earlier rights-allowlist build. The current build can acquire other public DOSBox ZIPs that pass technical checks; that broader launch path is not yet device-verified. Installed copies relaunch without a new metadata fetch. DOS file saves are wired by game id and are not yet device-verified. |
| Online providers and downloads | In progress | Archive and RGB Classic Games are online providers; their session launches are not offline-library downloads. |
| Release APK | Not available | Current 13 MiB artifact is a debug/test APK, not suitable for release distribution |

## Ten random eXoDOS startup checks (2026-12-16)

Clean committed-source debug APK `9684a72`, Android 15 x86_64 emulator,
WebView 124.0.6367.219. Original configurations were validated against
checksum-verified game ZIPs and launched through the packaged native
DOSBox worker in the app WebView, not through the launcher UI.
The bounded random selection and exact tool/APK evidence are in `PROGRESS.md`.
No selected title was replaced after a failure.

| Game | Observed result |
|---|---|
| Cartels and Cutthroat$ (1985) | Initially importer-blocked; follow-up with native BASICA.COM precedence reached the new-game prompt |
| Project-X (1994) | Animated intro reached copy-protection code prompt; protection not bypassed |
| Arya Vaiv (1994) | Start menu and opening playfield after Down/Enter |
| Computer Quiz, The (1988) | Color choice responded to C; instructions displayed |
| Dismal Passages (1992) | Intro responded to Space; main menu displayed |
| Strider (1989) | EGA choice responded to 1; ready-to-start game screen displayed |
| Maniac, The (1991) | Intro responded to Space; title/version displayed |
| Perfect Worlds (1995) | Intro progressed to Start Game/Quit menu |
| Castlevania (1990) | Initially CONFIG-blocked; follow-up selected original Tandy branch and reached the title screen |
| Round 42 (1986) | Shareware prompt responded to Space; menu displayed |

The eight launched programs reported no native panics. These are bounded
startup observations, not full-game, audio-quality, save-file, controller or
physical-device compatibility claims. Retroid and emulator 5554 were untouched.

The two follow-ups used the current host-compiled importer and unchanged
archives/configurations with the same packaged native backend from `9684a72`
in a fresh owned Android 15 x86_64 emulator. Cartels supplies both
`BASICA.COM` and `BASICA.EXE`; this was an importer ambiguity rejection, not
a missing interpreter. Native `.COM` precedence ran BASICA and displayed
the new-game prompt with an initialized-data-diskette notice. No data disk,
interpreter or protection replacement was supplied. Castlevania's original
menu received key `2`; its branch-local CONFIG command ran and CEGA displayed
the title screen. Neither run reported a native panic. A synthetic native
fixture independently returned COM selection, explicit EXE selection and
`tandy=on`. These results do not establish complete gameplay, sound quality,
saves or a current-importer launch through the Android library UI.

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
