# Compatibility evidence

## Verification matrix

| Scope | Status | Evidence |
|---|---|---|
| WhereQ source build, ARM64 | Verified | NDK r30 produced ELF64 AArch64 `libdosbox.so`; exports `SDL_main` and `JNI_OnLoad` |
| Original Gradle APK | Verified | `:app:assembleDebug` succeeded for `com.whereq.dosbox` |
| Original unit tests | Verified | `:app:testDebugUnitTest` succeeded |
| APK signing | Verified | `apksigner verify` accepted v1 and v2 debug signatures |
| Android emulator execution | Verified, x86_64 only | Android 15 Pixel 6 x86_64 AVD remained in `WhereqDosboxActivity`; DOS prompt and touch keyboard were visible |
| Physical ARM64 execution | Not tested | No physical device was attached |
| Standalone game APK | Not implemented | Planned after the baseline commit |
| ZIP/directory import | Not implemented | WhereQ can import bundles; DOS2Android's validated importer layer does not exist yet |
| `.jsdos` import | Not implemented | Browser bundle research exists; no native importer has been written |
| Save persistence in packaged games | Not verified by DOS2Android | Upstream has save states and per-game files, but DOS2Android packaging is not established |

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
