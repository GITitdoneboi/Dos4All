# Dos4All 1.1.1

Production release of the catalogue, player, controller and visual refinements tested in the 1.1.1 release candidate, with the final catalogue-scroll and UI consistency fixes.

## Android package

- Application ID: `com.dos4all.library`
- Version code: `4`
- Version name: `1.1.1`
- Minimum Android version: Android 8.0 (API 26)
- APK: `Dos4All-1.1.1.apk`
- APK SHA-256: `3f17228c649a5db6a85fb903c19969031d1a0b5155b80db1b6de969378b6e9b5`
- Signing certificate SHA-256: `bce2c00b7bf39c859e0437d89c9caf70e4bd9979a9af12ea1684ec37e4c680ea`
- Signing: RSA-3072; Android APK Signature Scheme v2 and v3 verified.
- This certificate matches the production signer used for Dos4All 1.1.0, so this release can update existing production installs without uninstalling.

## What's included

- Catalogue sorting and filtering, including compatibility, favourites, release-year and individual eXoDOS genre filters.
- Improved game cards, metadata, compatibility status, artwork loading states and list-mode artwork.
- More predictable eXoDOS DOSBox configuration selection and catalogue selection/focus behaviour.
- Controller mouse mode with independent LB/RB left/right click, plus touch mouse-button switching and DOS joystick support.
- Consistent pixel-stepped launcher and player controls, framed dialogs, segmented loading bars and a documented UI style system.
- Bounded near-viewport artwork scanning and incremental 60-item eXoDOS paging in both grid and table layouts, avoiding full-catalogue work during scrolling.
- Save-retention copy hierarchy corrected; DOS filesystem saves remain distinct from emulator save states.

## Verification

- Node regression suite: 107 passed, 0 failed; 8 environment-dependent tests skipped.
- Android JVM unit tests: passed (`:app:testDebugUnitTest`).
- Release APK packaging: passed (`:app:assembleRelease`).
- Package metadata: `com.dos4all.library`, version code 4, version name 1.1.1; minimum SDK 26.
- Signature: verified with Android SDK `apksigner`; SHA-256 matches the 1.1.0 production certificate.
- Physical Retroid Pocket 6 validation: grid/table scrolling and repeated incremental paging were exercised; no ANR was recorded.

No commercial games or MT-32 ROM files are included.
