# Dos4All 1.1.1-rc.1 — Retroid test build

This is a prerelease for testing the combined catalogue, eXoDOS and player UI updates.

## Android package

- Application ID: com.dos4all.library.retroidfix
- Version code: 4
- Version name: 1.1.1-rc.1-retroid-fix
- APK: Dos4All-1.1.1-rc.1-retroid-debug.apk
- APK SHA-256: 64865ad0910308d72c8d9a5e4e7ee31692bb7695370a766da2cc808c811be259
- Signing certificate SHA-256: 8a6313eeccc23a8f8c6017aa5846d768242096007e7d9bc085c838b4af21b9b3

This build is signed with the standard Android debug certificate. It installs as the separate Retroid test package and can update an existing installation of that same package. It does not replace or update the production package com.dos4all.library; keep the stable app installed. The production signing key was not present on the build host, so this prerelease is not a production-signed upgrade.

## What's included

- Random default ordering and a combined sort/filter catalogue panel.
- Compatibility and favourites filters, year-range filtering, and eXoDOS genre filtering.
- Individual genre tags parsed from combined eXoDOS genre metadata.
- Updated catalogue cards, compatibility badges and detail presentation.
- More predictable eXoDOS DOSBox configuration selection when multiple configuration variants exist.
- Matching stepped styling for the in-game Menu, Mouse and Joystick toolbar controls, including selected-state feedback.
- Consolidated launcher and player UI refinements from this development branch.

## Verification

- :app:testDebugUnitTest — passed, 198 tests, 0 failures, 0 errors.
- :app:assembleDebug — passed.
- APK package metadata and v2 signature verified with Android SDK build-tools 37.0.0.

No commercial games or MT-32 ROM files are included.
