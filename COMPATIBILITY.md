# Legacy DOS2Android compatibility evidence

This file records the earlier per-game APK generator/native-runtime baseline.
It is not verification of the new Dos4All single-app library product. Current
provider/runtime findings are in
[documentation/PROVIDER_COMPATIBILITY.md](documentation/PROVIDER_COMPATIBILITY.md).

## Verification matrix

| Scope | Status | Evidence |
|---|---|---|
| WhereQ source build, ARM64 | Verified | NDK r30 produced ELF64 AArch64 `libdosbox.so`; exports `SDL_main` and `JNI_OnLoad` |
| Original Gradle APK | Verified | `:app:assembleDebug` succeeded for `com.whereq.dosbox` |
| Original unit tests | Verified | `:app:testDebugUnitTest` succeeded |
| APK signing | Verified | `apksigner verify` accepted v1 and v2 debug signatures |
| Android emulator execution | Verified, x86_64 only | Android 15 Pixel 6 x86_64 AVD remained in `WhereqDosboxActivity`; DOS prompt and touch keyboard were visible |
| Universal standalone APK | Verified, synthetic input only | ARM64 and x86_64 native libraries included; package ID and debug signature checked |
| Packaged first launch | Verified, synthetic input only | Embedded batch game installed on first launch; DOSBox loaded its config and rendered a frame |
| Physical ARM64 execution | Verified, Retroid Pocket 6 | Android 13 device loaded `lib/arm64/libdosbox.so`; DOSBox configuration and first frame logged |
| ZIP/directory importer | Partially verified | Seven Python tests pass for normalization, config validation, and unsafe archive cases |
| `.jsdos` import | Initial adapter only | Synthetic ZIP-shaped `.jsdos` test passes; real bundles and format edge cases remain unverified |
| Touch-profile defaults | Partially verified | `POINT`, `WASD`, and relative-mouse sensitivity are profile-backed; other coordinate mapping declarations remain unapplied |
| Windows GUI | Initial implementation | Tkinter frontend delegates to the PowerShell CLI; compile and slug tests pass, end-to-end GUI interaction not tested |
| Release signing | Not tested | Smoke build used the debug key; no release credentials were supplied |
| Save persistence in packaged games | Not verified by DOS2Android | Upstream has per-game files and save-state support; generated-game save lifecycle needs tests |
| Alien Carnage assets | Not bundled | The linked freeware license prohibits using game materials in other projects; rightsholder permission is needed |

## Reference findings

### WhereQ-DOSBox

- Native Android DOSBox + SDL2 runtime in `libdosbox.so`.
- GPL-2.0.
- Gradle/Kotlin Android layer with AndroidX and coroutines.
- Supports ARM64, ARMv7, and x86_64 builds.
- Existing ZIP bundle workflow, touch keyboard, direct touch mouse, external
  keyboard, save states, immersive mode, and remappable controls.
- Selected as the production base because the emulator and app are already
  native and the runtime does not depend on a browser or CDN.

### js-dos / DOS.Zone

- js-dos 8.5.4 is a GPL-2.0 browser/Node frontend for WebAssembly DOSBox and
  DOSBox-X backends.
- DOS.Zone confirms mobile and offline browser packaging as a use case.
- Useful for `.jsdos` structure and profile research, not selected as the native
  Android runtime because the requirement is an offline native APK and
  WhereQ already satisfies the emulator layer.

### DOS Browser Player

- GPL-2.0-only TypeScript wrapper pinned to js-dos/emulators packages.
- Strong reference for bundle identity, checksum-pinned runtimes, local saves,
  backup validation, and game profiles.
- Browser-only, so not an Android emulator replacement.

### DOSBox Pure

- GPL-2.0-or-later libretro core; active upstream is on Codeberg.
- Strong reference for direct ZIP mounting, save-delta files, touch mouse
  modes, joystick mappings, DOSBox config loading, and automated gamepad
  detection.
- Not selected as the first runtime because it introduces a libretro frontend
  dependency, while WhereQ already has a complete standalone SDL Android app.

## Known baseline limitation

The x86_64 emulator test requires a visible emulator surface. In `-no-window`
mode the original SDL app lost its window during the initial orientation change
and logged `Could not set windowed video mode ... Invalid window`. This does not
establish a physical-device failure and has not been generalized beyond that
test mode.
