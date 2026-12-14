[CmdletBinding()]
param(
    [ValidateSet('arm64-v8a', 'armeabi-v7a', 'x86_64')]
    [string[]] $Abis = @('arm64-v8a'),
    [string] $SdkRoot = $(
        if ($env:ANDROID_HOME) {
            $env:ANDROID_HOME
        } elseif ($env:ANDROID_SDK_ROOT) {
            $env:ANDROID_SDK_ROOT
        } else {
            Join-Path $env:LOCALAPPDATA 'Android\Sdk'
        }
    ),
    [switch] $PackageApk,
    [switch] $Clean
)

$ErrorActionPreference = 'Stop'

$repo = Split-Path $PSScriptRoot -Parent
$upstream = Join-Path $repo 'upstream\whereq-dosbox'
$sdlVersion = '2.32.10'
$sdlHash = '5F5993C530F084535C65A6879E9B26AD441169B3E25D789D83287040A9CA5165'
$ndkVersion = '30.0.16248370'
$cmakeVersion = '3.31.6'
$ndk = Join-Path $SdkRoot "ndk\$ndkVersion"
$cmake = Join-Path $SdkRoot "cmake\$cmakeVersion\bin\cmake.exe"
$ninja = Join-Path $SdkRoot "cmake\$cmakeVersion\bin\ninja.exe"
$toolchain = Join-Path $ndk 'build\cmake\android.toolchain.cmake'
$strip = Join-Path $ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe'
$sdlRoot = Join-Path $upstream "third_party\SDL2-$sdlVersion"
$sdlArchive = Join-Path $upstream "third_party\SDL2-$sdlVersion.tar.gz"

function Invoke-Checked {
    param(
        [string] $FilePath,
        [string[]] $Arguments
    )
    & $FilePath @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$FilePath failed with exit code $LASTEXITCODE"
    }
}

foreach ($path in @($cmake, $ninja, $toolchain, $strip)) {
    if (-not (Test-Path $path)) {
        throw "Required pinned Android tool not found: $path"
    }
}

if (-not (Test-Path $sdlRoot)) {
    if (-not (Test-Path $sdlArchive)) {
        Invoke-WebRequest `
            -Uri "https://github.com/libsdl-org/SDL/releases/download/release-$sdlVersion/SDL2-$sdlVersion.tar.gz" `
            -OutFile $sdlArchive
    }
    if ((Get-FileHash $sdlArchive -Algorithm SHA256).Hash -ne $sdlHash) {
        throw "SDL2 archive checksum mismatch"
    }
    Invoke-Checked -FilePath 'tar' -Arguments @('-xzf', $sdlArchive, '-C', (Split-Path $sdlArchive -Parent))
}

foreach ($abi in $Abis) {
    $sdlBuild = Join-Path $upstream "build\sdl2-build\$abi"
    $sdlPrefix = Join-Path $upstream "build\sdl2\$abi"
    $dosboxBuild = Join-Path $upstream "build\android\$abi"

    if ($Clean) {
        Remove-Item -LiteralPath $sdlBuild, $sdlPrefix, $dosboxBuild -Recurse -Force -ErrorAction SilentlyContinue
    }

    $sdlConfigure = @(
        '-G', 'Ninja',
        '-S', $sdlRoot,
        '-B', $sdlBuild,
        "-DCMAKE_TOOLCHAIN_FILE=$toolchain",
        "-DANDROID_ABI=$abi",
        '-DANDROID_PLATFORM=android-23',
        '-DCMAKE_BUILD_TYPE=Release',
        "-DCMAKE_INSTALL_PREFIX=$sdlPrefix",
        '-DCMAKE_INSTALL_LIBDIR=lib',
        '-DSDL_SHARED=OFF',
        '-DSDL_STATIC=ON',
        '-DSDL_STATIC_PIC=ON',
        '-DSDL_SENSOR=OFF',
        '-DSDL_TEST=OFF',
        '-DSDL_EXAMPLES=OFF',
        '-DSDL_INSTALL_TESTS=OFF',
        "-DCMAKE_MAKE_PROGRAM=$ninja"
    )
    Invoke-Checked -FilePath $cmake -Arguments $sdlConfigure
    Invoke-Checked -FilePath $cmake -Arguments @('--build', $sdlBuild, '--parallel')
    Invoke-Checked -FilePath $cmake -Arguments @('--install', $sdlBuild)

    $dosboxConfigure = @(
        '-G', 'Ninja',
        '-S', (Join-Path $upstream 'android'),
        '-B', $dosboxBuild,
        "-DCMAKE_TOOLCHAIN_FILE=$toolchain",
        "-DANDROID_ABI=$abi",
        '-DANDROID_PLATFORM=android-23',
        '-DCMAKE_BUILD_TYPE=Release',
        "-DSDL2_PREFIX=$sdlPrefix",
        "-DCMAKE_PREFIX_PATH=$sdlPrefix",
        "-DCMAKE_MAKE_PROGRAM=$ninja"
    )
    Invoke-Checked -FilePath $cmake -Arguments $dosboxConfigure
    Invoke-Checked -FilePath $cmake -Arguments @('--build', $dosboxBuild, '--parallel')

    $library = Join-Path $dosboxBuild 'libdosbox.so'
    Copy-Item $library "$library.unstripped" -Force
    Invoke-Checked -FilePath $strip -Arguments @('--strip-unneeded', $library)
    $hash = (Get-FileHash $library -Algorithm SHA256).Hash
    Write-Host "$abi libdosbox.so: $((Get-Item $library).Length) bytes, SHA-256 $hash"
}

if ($PackageApk) {
    $javaHome = $env:JAVA_HOME
    if (-not $javaHome) {
        throw 'Set JAVA_HOME to a JDK 21 installation before packaging the APK.'
    }
    $env:PATH = "$(Join-Path $javaHome 'bin');$env:PATH"
    $env:ANDROID_HOME = $SdkRoot
    $env:ANDROID_SDK_ROOT = $SdkRoot
    Push-Location (Join-Path $upstream 'android')
    try {
        Invoke-Checked -FilePath '.\gradlew.bat' -Arguments @(
            ':app:testDebugUnitTest',
            ':app:assembleDebug',
            '--console=plain'
        )
    } finally {
        Pop-Location
    }
}
