[CmdletBinding()]
param(
    [string] $SdkRoot = $(
        if ($env:ANDROID_HOME) {
            $env:ANDROID_HOME
        } elseif ($env:ANDROID_SDK_ROOT) {
            $env:ANDROID_SDK_ROOT
        } else {
            Join-Path $env:LOCALAPPDATA 'Android\Sdk'
        }
    ),
    [switch] $AcceptLicenses,
    [switch] $VerifyOnly
)

$ErrorActionPreference = 'Stop'

$CommandLineToolsUrl = 'https://dl.google.com/android/repository/commandlinetools-win-13114758_latest.zip'
$CommandLineToolsSha256 = '98B565CB657B012DAE6794CEFC0F66AE1EFB4690C699B78A614B4A6A3505B003'
$Packages = @(
    'platform-tools',
    'platforms;android-37.0',
    'build-tools;37.0.0',
    'ndk;30.0.16248370',
    'cmake;3.31.6',
    'emulator',
    'system-images;android-35;google_apis;x86_64'
)

function Assert-Path {
    param([string] $Path, [string] $Description)
    if (-not (Test-Path $Path)) {
        throw "$Description not found: $Path"
    }
}

$javaHome = $env:JAVA_HOME
if (-not $javaHome) {
    $javaHome = (Get-Command java -ErrorAction SilentlyContinue).Source
    if ($javaHome) {
        $javaHome = Split-Path (Split-Path $javaHome -Parent) -Parent
    }
}
Assert-Path $javaHome 'Java 21 home'

$env:JAVA_HOME = $javaHome
$env:PATH = "$(Join-Path $javaHome 'bin');$env:PATH"
$sdkManager = Join-Path $SdkRoot 'cmdline-tools\latest\bin\sdkmanager.bat'

if ($VerifyOnly) {
    Assert-Path $sdkManager 'Android SDK manager'
    foreach ($path in @(
        'platform-tools\adb.exe',
        'platforms\android-37.0\android.jar',
        'build-tools\37.0.0\aapt.exe',
        'ndk\30.0.16248370\build\cmake\android.toolchain.cmake',
        'cmake\3.31.6\bin\cmake.exe',
        'emulator\emulator.exe',
        'system-images\android-35\google_apis\x86_64'
    )) {
        Assert-Path (Join-Path $SdkRoot $path) "Pinned Android component"
    }
    Write-Host "Pinned Android toolchain is present at $SdkRoot"
    return
}

if (-not (Test-Path $sdkManager)) {
    $download = Join-Path ([IO.Path]::GetTempPath()) 'dos2android-commandlinetools.zip'
    Invoke-WebRequest -Uri $CommandLineToolsUrl -OutFile $download
    $actualHash = (Get-FileHash $download -Algorithm SHA256).Hash
    if ($actualHash -ne $CommandLineToolsSha256) {
        throw "Android command-line tools checksum mismatch: $actualHash"
    }
    $toolsParent = Join-Path $SdkRoot 'cmdline-tools'
    New-Item -ItemType Directory -Force -Path $toolsParent | Out-Null
    Expand-Archive -Path $download -DestinationPath $toolsParent -Force
    $extracted = Join-Path $toolsParent 'cmdline-tools'
    Move-Item -Path $extracted -Destination (Join-Path $toolsParent 'latest')
    Remove-Item -LiteralPath $download -Force
}

if ($AcceptLicenses) {
    1..30 | ForEach-Object { 'y' } | & $sdkManager --sdk_root=$SdkRoot --licenses
    if ($LASTEXITCODE -ne 0) {
        throw "Android SDK license acceptance failed with exit code $LASTEXITCODE"
    }
} elseif (-not (Test-Path (Join-Path $SdkRoot 'licenses\android-sdk-license'))) {
    throw 'Review the Google SDK license and rerun with -AcceptLicenses.'
}

& $sdkManager --sdk_root=$SdkRoot $Packages
if ($LASTEXITCODE -ne 0) {
    throw "Android SDK package installation failed with exit code $LASTEXITCODE"
}
