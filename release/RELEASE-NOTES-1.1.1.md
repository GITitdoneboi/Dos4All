# Dos4All 1.1.1

Production release of the catalogue, player, controller and visual refinements tested in the 1.1.1 release candidate, with the final catalogue-scroll and UI consistency fixes.

## Android package

- Application ID: `com.dos4all.library`
- Version code: `4`
- Version name: `1.1.1`
- Minimum Android version: Android 8.0 (API 26)
- APK: `Dos4All-1.1.1.apk`
- Signing certificate: the existing Dos4All production RSA-3072 release identity (verified against 1.1.0 before publication).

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
- Android JVM unit tests and release APK packaging: to be recorded after the signed release build.
- Physical Retroid Pocket 6 validation: grid/table scrolling and repeated incremental paging were exercised; no ANR was recorded.

No commercial games or MT-32 ROM files are included.
