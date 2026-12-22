# Dos4All build and verification

## Optional native reference baseline

The preserved WhereQ-DOSBox reference is the unmodified source at
`1c9a6f995a238fd64666422f52660e9efc48edd6` (release `1.0.0.27`).
It is not the current Dos4All player; the active Android app packages js-dos
locally as described below.

On 2026-12-14, this Windows host successfully built:

- SDL2 `2.32.10`
- ARM64 `libdosbox.so` with Android NDK r30 (`30.0.16248370`)
- x86_64 `libdosbox.so` for emulator validation
- the original Gradle debug APK
- original unit tests

The APK was installed and opened on Android 15 x86_64. The activity remained
foreground and the DOS prompt plus WhereQ touch keyboard were visible. This is
emulator evidence only; it is not physical ARM64 device evidence.

Repeated clean ARM64 builds with the project script produced a 5,148,640-byte
ELF with SHA-256
`CD3DE22A65B8BB93C3284D9CD17FC02CA9145134D596A4854E3AC451AF9073B0`.

## Prerequisites

- Windows 10/11 x64
- PowerShell 5.1 or newer
- Git
- Microsoft OpenJDK 21
- Google Android SDK components:
  - command-line tools `13114758`
  - platform `android-37.0` (API 37.0)
  - build tools `37.0.0`
  - CMake `3.31.6`
  - NDK `30.0.16248370`
  - emulator and an x86_64 system image for emulator-only tests

Google SDK and NDK artifacts are not redistributed in this repository. Review
their license before passing `-AcceptLicenses` to the bootstrap script.

## Bootstrap

```powershell
.\build-tools\Bootstrap-AndroidSdk.ps1 -AcceptLicenses
```

The default SDK location is `$env:ANDROID_HOME`, then `$env:ANDROID_SDK_ROOT`,
then `%LOCALAPPDATA%\Android\Sdk`.

To inspect a prepared machine without downloading anything:

```powershell
.\build-tools\Bootstrap-AndroidSdk.ps1 -VerifyOnly
```

## Optional native reference build

These commands build the preserved WhereQ-DOSBox reference app, not the current
Dos4All player.

Build the required production ABI:

```powershell
.\build-tools\Build-Upstream.ps1 -Abis arm64-v8a
```

Build ARM64 and the emulator-compatible runtime:

```powershell
.\build-tools\Build-Upstream.ps1 -Abis arm64-v8a,x86_64 -PackageApk
```

Use `-Clean` when a rebuild must begin with empty ABI directories. The script
downloads SDL2 only when absent and checks its SHA-256 against the pinned
`5f5993c530f084535c65a6879e9b26ad441169b3e25d789d83287040a9ca5165`.
Gradle stages every native ABI already present below `build\android`; on a
fresh machine, only the ABIs passed to the script are present.

## Optional native reference APK

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
Set-Location upstream\whereq-dosbox\android
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

The js-dos build applies
`build-tools\patches\jsdos-8.5.4-local-bundle-cache.patch` to the pinned source.
It bypasses OPFS bundle caching for Android appassets URLs, which can be reused
for different session contents after restart. The APK includes the patch and
its corresponding-source notice. Filesystem save callbacks are unchanged.
Run `node --test tests\jsdos-bundle-cache.test.mjs` after building the runtime.

The Gradle output is
`upstream\whereq-dosbox\android\app\build\outputs\apk\debug\app-debug.apk`.

## Dos4All local-runtime debug APK

The single-app Dos4All project builds its js-dos 8.5.4 runtime from the pinned
source checkout and packages it locally; game bundles are not included. Install
Node.js, Corepack, CMake, Ninja, and Emscripten SDK 5.0.2. Activate its
environment in the same command session before building:

```powershell
cmd /c 'call C:\path\to\emsdk\emsdk_env.bat && powershell -NoProfile -ExecutionPolicy Bypass -File build-tools\Build-JsDosRuntime.ps1'
```

Then build and test:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
Push-Location android-app
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
Pop-Location
node --check android-app\app\src\main\assets\player\player.js
node --check android-app\app\src\main\assets\player\touch-mouse.js
node --check android-app\app\src\main\assets\player\control-preferences.js
node --test tests\control-profile.test.mjs tests\touch-mouse.test.mjs tests\control-preferences.test.mjs
node --test tests\audio-runtime.test.mjs
```

For distribution, `.\gradlew.bat :app:assembleRelease` builds an **unsigned**
release APK unless release-signing environment variables are configured.
The Gradle signing config reads `DOS4ALL_RELEASE_KEYSTORE`,
`DOS4ALL_RELEASE_KEY_ALIAS`, `DOS4ALL_RELEASE_STORE_PASSWORD`, and the
optional `DOS4ALL_RELEASE_KEY_PASSWORD`. Never put passwords in the project,
command-line arguments, or committed Gradle properties.

An alternative is to sign the Gradle output with Android SDK `apksigner`,
which prompts for both passwords via standard input:

```powershell
$apksigner = "$env:ANDROID_HOME\build-tools\37.0.0\apksigner.bat"
& $apksigner sign --ks "E:\path\to\dos4all-release.p12" --ks-key-alias dos4all --ks-pass stdin --key-pass stdin --out "Dos4All.apk" "app\build\outputs\apk\release\app-release-unsigned.apk"
& $apksigner verify --verbose --print-certs "Dos4All.apk"
```

Before publishing an update, compare the signing certificate SHA-256 with the
previous production APK, confirm the application ID is still
`com.dos4all.library`, and increment `versionCode`. Never commit signing keys
or passwords. A build signed with a different release key cannot update an
existing installation; uninstalling that installation also removes its app
data and saves.

The runtime source is checked out at
`f9ab5b3afc2f8bb748a8cd688d8d3603df270351`; generated runtime assets are kept
in ignored `build\dos4all-runtime`. The build also checks out js-dos emulators
8.5.3 at `e6f4e5449a5b17ae3ea0fdccfd453c8d299e9ea5`, initializes its pinned
submodules, and applies `build-tools\patches\emulators-8.5.3-audio.patch`,
`build-tools\patches\emulators-8.5.3-aspect.patch`,
`build-tools\patches\emulators-8.5.3-fluidsynth.patch`, and
`build-tools\patches\emulators-8.5.3-joystick.patch`.
The joystick patch routes the saved in-game Joystick toggle through js-dos's
backend-event channel into DOSBox's existing joystick axes and two button
interfaces. It enables a true guest-visible DOS joystick rather than translating
the left stick to arrow keys. The patch and source notice are packaged with
the runtime.
`Build-EmulatorsAudio.ps1` builds the DOSBox worker with Emscripten 5.0.2 and
the upstream worker bootstrap, and rebuilds the JavaScript worklet from that
same patched source. It refuses unexpected source changes. The upstream
GPL-2.0 notice and source reference are packaged with the runtime.
Android asset packaging fails if required runtime files or notices are missing;
generate the runtime before assembling an APK.

The same build invokes `Build-FluidSynth.ps1` to build official FluidSynth
2.6.4 (`38a823746e55b19aa703efaecd5933e214bc2d6f`, LGPL-2.1-or-later)
with pinned GCEM (`012ae73c6d0a2cb09ffe86475f5c6fba3926e200`, Apache-2.0).
It uses a static headless WASM library with device/network drivers, threaded
rendering, OpenMP, DLS and SF3 disabled. Keep its default exception ABI aligned
with the classic worker; do not enable WASM exception handling independently.
The source pins, notices, integration sources and patch are packaged under
the runtime's `licenses` directory. Rebuilding with modified dependency
sources and these scripts relinks the worker; no proprietary dependency or
bank is required to build. The APK includes the GPL-2.0 TimGM6mb General
MIDI SoundFont and its source notice, but no MT-32 ROMs.

The software framebuffer must not advertise `GFX_HARDWARE`: that selects
DOSBox's linear scaler after an aspect-expanded surface has already been
allocated. With `aspect=true`, a synthetic 320x200 frame previously supplied
only 200 valid rows to a 320x240 surface. The aspect patch selects DOSBox's
existing random-access scaler, which expands the scanlines correctly without
changing game configuration, canvas fitting or touch coordinates. The patch
and its source reference are included with the generated runtime.

For the optional native sample-clock regression, install the debug APK on a
disposable Android emulator, open a game in the local player, and forward its
`webview_devtools_remote_<pid>` socket to port 9222 using ADB. The following
test reloads the player, so do not run it against an active user game:

```powershell
$env:DOS4ALL_WEBVIEW_CDP = 'http://127.0.0.1:9222'
node --test --test-concurrency=1 tests\audio-webview.test.mjs tests\framebuffer-webview.test.mjs
Remove-Item Env:\DOS4ALL_WEBVIEW_CDP
```

The framebuffer regression uses synthetic DOS programs, compares every row
with aspect correction off/on at 320x200 and 640x480, and exercises partial
updates. Run these WebView tests serially because both reload the same page.

The original packaged mouse-status probe also has a synthetic native
regression using the same disposable-emulator CDP setup:

```powershell
node --test --test-concurrency=1 tests\mouse-check-webview.test.mjs
```

It verifies real DOS exit status for an installed mouse driver, null and
IRET-only vectors, a non-null handler reporting absence, and local-helper
precedence. It also checks that a failed `CD` leaves the directory unchanged.
No game files or third-party mouse utility are needed.

The synthetic full-player lifecycle regression uses the same disposable
emulator setup; it reloads the player and must not run against a user game:

```powershell
node --test --test-concurrency=1 tests\player-lifecycle-webview.test.mjs tests\save-coordinator.test.mjs
```

It checks overlapping filesystem snapshots, save requests after worker exit,
concurrent save/shutdown, byte-identical retained save data and successful
startup of the next DOS session. It generates its own DOS-only bundles.

For the optional native MIDI regression, supply a locally obtained SF2 and
a shareware Doom `.jsdos` fixture configured for General MIDI, no SFX, and
`-warp 1 1`, with `mididevice=fluidsynth` and
`midiconfig=.jsdos/dos4all-selected.sf2` referring to its embedded test bank:

```powershell
$env:DOS4ALL_TEST_SF2 = 'C:\fixtures\TimGM6mb.sf2'
$env:DOS4ALL_TEST_MIDI_GAME = 'C:\fixtures\doom-midi.jsdos'
node --test --test-concurrency=1 tests\audio-runtime.test.mjs tests\audio-webview.test.mjs tests\soundfont-webview.test.mjs
```

Set `DOS4ALL_WEBVIEW_CDP` as above on a disposable emulator. The test checks
MPU-401 tone output, unchanged default MIDI, actionable missing/invalid-bank
errors and real in-game Doom MIDI PCM. Fixtures remain outside source control.

On an Android 15 x86_64 emulator with WebView 124.0.6367.219 and 48 kHz
output, a synthetic PIT tone showed roughly 12% excess mixer samples before
the patch; the corrected worker passed the 22,050, 44,100, and 48,000 Hz
sample-clock tests. In 15-second online SkyRoads and Alien Carnage sessions,
an instrumented live worklet reported no underruns or buffer discards with the
combined fix. The emulator reported 90.8 ms base latency.

On a Retroid Pocket 6 (arm64-v8a, WebView 109.0.5414.123), the same packaged
candidate measured approximately 22,015, 44,542, and 48,429 samples per second
at configured mixer rates of 22,050, 44,100, and 48,000 Hz, respectively. A
synthetic 440 Hz tone measured approximately 440.1, 436.4, and 436.4 Hz. In
separate instrumented 15-second SkyRoads and Alien Carnage sessions, the
worklet recorded no underruns or buffer discards; the device reported a 48 kHz
output rate and 4 ms base latency. These are short diagnostic measurements,
not sustained gameplay results. The user reported the audio sounded "a lot
better"; this is not an independent audible pitch or tempo measurement.

The APK is written to
`android-app\app\build\outputs\apk\debug\app-debug.apk`. Current tests cover
complete-bundle validation, unsafe ZIP paths, import cleanup, duplicate
content, local library removal, Internet Archive search parsing, query
encoding, provider capabilities, input validation, HTTP errors, persistence
of favorite and recent game IDs, the fallback control profile, and direct-touch
letterbox mapping/click/drag/long-press behavior. The Android 15 x86_64
emulator smoke test confirmed local launch, pause/resume, fallback keyboard
and pointer mode loading, save-progress feedback, and return to the library.
Per-game keyboard/pointer preference persistence passed focused Node tests and
restored the selected pointer mode after relaunching the same synthetic bundle
in the emulator. Game effects from pointer input and save persistence with
changed files remain unverified. A live Hexxagon search confirmed the
documented Advanced Search response shape. A successful build alone does not
establish game compatibility or device performance.

## Optional native ARM64 artifact checks

Use the NDK LLVM tools:

```powershell
$ndk = "$env:ANDROID_HOME\ndk\30.0.16248370\toolchains\llvm\prebuilt\windows-x86_64\bin"
& "$ndk\llvm-readelf.exe" -h .\upstream\whereq-dosbox\build\android\arm64-v8a\libdosbox.so
& "$ndk\llvm-nm.exe" -D .\upstream\whereq-dosbox\build\android\arm64-v8a\libdosbox.so
```

Expected ELF header: `ELF64`, `AArch64`. Expected exports include `SDL_main`
and `JNI_OnLoad`.

## Optional native emulator check

```powershell
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
& "$sdk\cmdline-tools\latest\bin\avdmanager.bat" create avd `
  -n dos2android-baseline `
  -k "system-images;android-35;google_apis;x86_64" `
  --abi x86_64 --device pixel_6
& "$sdk\emulator\emulator.exe" -avd dos2android-baseline `
  -no-audio -no-boot-anim -gpu swiftshader_indirect -accel auto
```

In another PowerShell session:

```powershell
& "$sdk\platform-tools\adb.exe" wait-for-device
& "$sdk\platform-tools\adb.exe" install -r `
  .\upstream\whereq-dosbox\android\app\build\outputs\apk\debug\app-debug.apk
& "$sdk\platform-tools\adb.exe" shell am start -W `
  -n com.whereq.dosbox/.WhereqDosboxActivity
```

Do not use `-no-window` for this baseline test: the current SDL port lost its
surface during the emulator's initial landscape rotation in that mode.
