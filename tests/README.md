# Automated tests

Dos4All has three active test layers:

- Kotlin/JUnit unit tests in `android-app/app/src/test`.
- Node.js tests in this directory for the JavaScript player, controls, persistence coordination, catalogue behaviour and runtime integration.
- Python unit tests for the DOS bundle importer/normalizer.

Synthetic fixtures should be used wherever possible. Do not add proprietary game assets to the repository.

## Kotlin unit tests

Run from `android-app` on a machine with JDK 21 and the Android SDK configured:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

The suite covers provider parsing and search behaviour, archive validation and downloads, local/installed library storage, grid navigation, SoundFont and MT-32 validation, thumbnail caching, the player WebView URL policy, provider-launch readiness queue, provider-install coordinator, provider request-generation gates and provider catalogue request coordinator and provider catalogue card presentation.

## Portable Node.js tests

Run from the repository root in PowerShell. This command runs the Node tests that do not require the generated upstream source checkouts and their installed npm dependencies:

```powershell
$tests = Get-ChildItem tests -Filter '*.test.mjs' |
    Where-Object { $_.Name -notin @('audio-runtime.test.mjs', 'jsdos-bundle-cache.test.mjs') } |
    ForEach-Object { $_.FullName }
node --test $tests
```

These tests cover control profiles and preferences, controller and mouse input, menu navigation, catalogue filters, progress/overlay behaviour, save coordination and related pure JavaScript logic. Emulator/browser integrations report themselves as skipped when their documented environment variables are not set.

Two tests import TypeScript from the generated runtime checkouts:

- `audio-runtime.test.mjs` uses `build/emulators-8.5.3/node_modules/typescript`.
- `jsdos-bundle-cache.test.mjs` uses `build/jsdos-8.5.4/node_modules/typescript`.

Build/prepare the pinned runtime with `build-tools/Build-JsDosRuntime.ps1` before running those tests. They are not expected to run from a source-only checkout with generated build directories absent.

## Python importer tests

Run from the repository root:

```powershell
python -m unittest discover -s tests -p 'test_normalize_game.py'
```

This exercises synthetic ZIP and DOSBox configuration normalization cases.

## Emulator and browser integration tests

These tests require explicit external resources and should be run only against a disposable Android emulator or isolated browser profile:

| Test | Required environment |
|---|---|
| `player-layout.test.mjs` | `DOS4ALL_LAYOUT_BROWSER` pointing to Chromium |
| `mt32-headless.test.mjs` | `DOS4ALL_TEST_BROWSER` and `DOS4ALL_TEST_EMULATORS` |
| `audio-webview.test.mjs`, `framebuffer-webview.test.mjs`, `mouse-check-webview.test.mjs`, `player-lifecycle-webview.test.mjs` | `DOS4ALL_WEBVIEW_CDP` connected to the WebView of a disposable emulator |
| `settings-android.test.mjs` | `DOS4ALL_SETTINGS_ANDROID_SERIAL` and an installed current APK |
| `soundfont-webview.test.mjs` | `DOS4ALL_WEBVIEW_CDP`, `DOS4ALL_TEST_SF2` and `DOS4ALL_TEST_MIDI_GAME` |

See [BUILD.md](../BUILD.md) for APK/runtime preparation, ADB port forwarding and example commands. Some WebView tests reload the player; never run them against an active game or a device containing user data.

A successful synthetic startup or title-screen check is not evidence of full gameplay compatibility. Physical-device gameplay, sustained audio quality and durable save/reload behaviour must be recorded separately from emulator results.
