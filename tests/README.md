# Tests

Automated tests will cover source normalization, path safety, `.jsdos` and
DOSBox config parsing, explicit incompatibility reports, control-coordinate
conversion, deterministic metadata, signing verification, and persistence.
Synthetic fixtures must not contain proprietary game assets.

Run the landscape keyboard regression against the packaged runtime with
`node --test tests\player-layout.test.mjs`, setting `DOS4ALL_LAYOUT_BROWSER` to
a Chromium executable first. It starts an isolated headless profile and a
synthetic DOS session, checks actual key rectangles and input delivery at four
landscape sizes, checks full-width and uniform bar alignment, exercises both
keyboard entry points together, and checks that the consolidated pause menu
fits. An actual worker MT-32 startup failure must replace loading with an
actionable error, retain Settings/Close game and allow a subsequent normal launch.
It also checks that Close game waits for
saves, ignores duplicate requests, and stays open when saving fails.
Set `DOS4ALL_LAYOUT_SCREENSHOTS` to an output directory to retain screenshots.

With the current APK installed on a disposable Android emulator without custom
SoundFonts/ROMs, set `DOS4ALL_SETTINGS_ANDROID_SERIAL` (and `ADB` if not on PATH)
and run `node --test tests\settings-android.test.mjs` for native landscape MIDI
menu checks. It restores rotation, selects no files and changes no MIDI banks.
