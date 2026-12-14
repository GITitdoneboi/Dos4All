# Building DOS2Android

## Baseline status

The current verified baseline is the unmodified WhereQ-DOSBox source at
`1c9a6f995a238fd64666422f52660e9efc48edd6` (release `1.0.0.27`).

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

## Native build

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

## Original APK

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
Set-Location upstream\whereq-dosbox\android
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

The Gradle output is
`upstream\whereq-dosbox\android\app\build\outputs\apk\debug\app-debug.apk`.

## Dos4All local-runtime debug APK

The single-app Dos4All project builds its js-dos 8.5.4 runtime from the pinned
source checkout and packages it locally; game bundles are not included. Install
Node.js and Corepack, then run:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\build-tools\Build-JsDosRuntime.ps1
Push-Location android-app
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
Pop-Location
```

The runtime source is checked out at
`f9ab5b3afc2f8bb748a8cd688d8d3603df270351`; generated runtime assets are kept
in ignored `build\dos4all-runtime`. The APK is written to
`android-app\app\build\outputs\apk\debug\app-debug.apk`. Current tests cover
complete-bundle validation, unsafe ZIP paths, import cleanup, and duplicate
content. A successful build alone does not establish game compatibility or
device performance.

## ARM64 artifact checks

Use the NDK LLVM tools:

```powershell
$ndk = "$env:ANDROID_HOME\ndk\30.0.16248370\toolchains\llvm\prebuilt\windows-x86_64\bin"
& "$ndk\llvm-readelf.exe" -h .\upstream\whereq-dosbox\build\android\arm64-v8a\libdosbox.so
& "$ndk\llvm-nm.exe" -D .\upstream\whereq-dosbox\build\android\arm64-v8a\libdosbox.so
```

Expected ELF header: `ELF64`, `AArch64`. Expected exports include `SDL_main`
and `JNI_OnLoad`.

## Android emulator check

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

## Legacy standalone APK workflow (not Dos4All packaging)

The following archived workflow builds a separate APK per game. It is not the
active Dos4All product path, which is one universal library application.

The first Windows PowerShell packager accepts a game directory, ZIP, or
`.jsdos` ZIP bundle. It normalizes files, rejects unsupported DOSBox settings,
copies the runtime template into an isolated build directory, embeds the game,
and produces a signed debug APK plus a JSON build report:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'
.\packager\Package-DosGame.ps1 `
  -InputPath 'C:\Games\MyGame' `
  -GameId my-game `
  -Title 'My DOS Game' `
  -Abis arm64-v8a,x86_64
```

Outputs are written to `output\<GameId>\`. The Android application ID is
derived from the game ID unless `-ApplicationId` is supplied. The package
embeds the selected control-profile JSON and applies its `runtimeDefaults`
(`gameMode` and `dpad`) to that game's initial touch layout. The profile's
relative-mouse `mouseSensitivity` is also applied to the trackball. Other
coordinate and `mapping` declarations are not yet interpreted by the runtime.
The importer supports only its documented DOSBox config subset and
rejects custom `[autoexec]` commands; see its JSON report for unsupported
features.

Release packaging requires explicit `WHEREQ_RELEASE_KEYSTORE`,
`WHEREQ_RELEASE_STORE_PASS`, `WHEREQ_RELEASE_ALIAS`, and
`WHEREQ_RELEASE_KEY_PASS` environment variables:

```powershell
.\packager\Package-DosGame.ps1 `
  -InputPath 'C:\Games\MyGame.zip' `
  -GameId my-game `
  -Title 'My DOS Game' `
  -Release
```

Do not pass signing secrets as command-line arguments or commit them. This
initial workflow does not establish support for all DOS games or complete
`.jsdos` compatibility. The separate Tkinter GUI is documented in
[`gui/README.md`](gui/README.md). Test generated APKs with fresh device package
IDs; keep Android permission prompts under the user's control.
