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
