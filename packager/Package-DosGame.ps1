[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string] $InputPath,
    [Parameter(Mandatory)]
    [ValidatePattern('^[a-z][a-z0-9-]{0,39}$')]
    [string] $GameId,
    [Parameter(Mandatory)]
    [ValidateLength(1, 80)]
    [string] $Title,
    [string] $ApplicationId,
    [string] $ControlProfile = (Join-Path $PSScriptRoot '..\control-profiles\default.json'),
    [ValidateSet('arm64-v8a', 'armeabi-v7a', 'x86_64')]
    [string[]] $Abis = @('arm64-v8a'),
    [string] $VersionName = '1.0.0',
    [switch] $Release,
    [switch] $SkipNativeBuild
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$sdk = if ($env:ANDROID_HOME) {
    $env:ANDROID_HOME
} elseif ($env:ANDROID_SDK_ROOT) {
    $env:ANDROID_SDK_ROOT
} else {
    Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}
$template = Join-Path $repo 'android-runtime\template'
$pythonCommand = Get-Command python -ErrorAction SilentlyContinue
if (-not $pythonCommand) {
    $pythonCommand = Get-Command python3 -ErrorAction SilentlyContinue
}
if (-not $pythonCommand) {
    throw 'Python 3 is required to validate and normalize DOS game inputs.'
}
$python = $pythonCommand.Source
if (-not (Test-Path -LiteralPath $InputPath)) {
    throw "Game input does not exist: $InputPath"
}
if (-not (Test-Path -LiteralPath $template)) {
    throw "Android runtime template is missing: $template"
}
if (-not (Test-Path -LiteralPath $ControlProfile)) {
    throw "Control profile not found: $ControlProfile"
}

$javaHome = $env:JAVA_HOME
if (-not $javaHome -or -not (Test-Path (Join-Path $javaHome 'bin\java.exe'))) {
    throw 'Set JAVA_HOME to an installed JDK before packaging an APK.'
}
$env:PATH = "$(Join-Path $javaHome 'bin');$env:PATH"
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk

if ($Release) {
    foreach ($name in @(
        'WHEREQ_RELEASE_KEYSTORE',
        'WHEREQ_RELEASE_STORE_PASS',
        'WHEREQ_RELEASE_ALIAS',
        'WHEREQ_RELEASE_KEY_PASS'
    )) {
        if (-not [Environment]::GetEnvironmentVariable($name)) {
            throw "Release builds require the $name environment variable. Credentials are not accepted as command-line arguments."
        }
    }
}

if (-not $ApplicationId) {
    $sha256 = [Security.Cryptography.SHA256]::Create()
    try {
        $bytes = [Text.Encoding]::UTF8.GetBytes($GameId)
        $hash = ([BitConverter]::ToString($sha256.ComputeHash($bytes))).Replace('-', '').ToLowerInvariant().Substring(0, 20)
    } finally {
        $sha256.Dispose()
    }
    $ApplicationId = "com.dos2android.g$hash"
}
$invalidSegment = @(
    $ApplicationId.Split('.') |
        Where-Object { $_ -notmatch '^[A-Za-z][A-Za-z0-9_]*$' -or $_ -eq 'android' }
)
if ($ApplicationId.Length -gt 220 -or
    $ApplicationId.Split('.').Count -lt 2 -or
    $invalidSegment.Count -gt 0) {
    throw "Invalid Android application ID: $ApplicationId"
}

try {
    $control = Get-Content -LiteralPath $ControlProfile -Raw | ConvertFrom-Json
} catch {
    throw "Could not read the control profile JSON: $_"
}
if ($control.schemaVersion -ne 1 -or
    $control.PSObject.Properties.Name -notcontains 'inputModes' -or
    @($control.inputModes).Count -eq 0 -or
    $control.PSObject.Properties.Name -notcontains 'runtimeDefaults' -or
    $control.runtimeDefaults.gameMode -notin @('HYBRID', 'ACTION', 'POINT') -or
    $control.runtimeDefaults.dpad -notin @('ARROWS', 'NUMPAD', 'WASD', 'CUSTOM')) {
    throw 'Control profile must define schemaVersion 1, inputModes, and valid runtimeDefaults gameMode/dpad values.'
}
$sensitivity = 0.0
if (-not [double]::TryParse(
        [string] $control.runtimeDefaults.mouseSensitivity,
        [Globalization.NumberStyles]::Float,
        [Globalization.CultureInfo]::InvariantCulture,
        [ref] $sensitivity
    ) -or $sensitivity -lt 0.25 -or $sensitivity -gt 4.0) {
    throw 'Control profile runtimeDefaults.mouseSensitivity must be between 0.25 and 4.0.'
}

$workRoot = Join-Path $repo "build\package-work\$GameId"
$runtimeRoot = Join-Path $workRoot 'android'
$assets = Join-Path $runtimeRoot 'app\src\main\assets\dos2android'
$outputDir = Join-Path $repo "output\$GameId"
$normalizedZip = Join-Path $workRoot 'game.zip'
$manifestPath = Join-Path $workRoot 'game.json'
$reportPath = Join-Path $outputDir 'build-report.json'
$apkPath = Join-Path $outputDir "$GameId.apk"
$versionCode = 1000001
$buildType = if ($Release) { 'release' } else { 'debug' }
$taskName = if ($Release) { 'assembleRelease' } else { 'assembleDebug' }
$sourcePath = (Resolve-Path -LiteralPath $InputPath).Path

New-Item -ItemType Directory -Force -Path $workRoot, $assets, $outputDir | Out-Null
$normalizeArgs = @(
    (Join-Path $repo 'importers\normalize_game.py'),
    '--input', $sourcePath,
    '--title', $Title,
    '--game-id', $GameId,
    '--output-zip', $normalizedZip,
    '--output-manifest', $manifestPath
)
& $python @normalizeArgs
$normalizeExitCode = $LASTEXITCODE
if ($normalizeExitCode -ne 0) {
    if (Test-Path $manifestPath) {
        Copy-Item $manifestPath $reportPath -Force
    }
    throw "Game import failed with exit code $normalizeExitCode. Incompatibilities are recorded in $reportPath when available."
}

Copy-Item -Path (Join-Path $template '*') -Destination $runtimeRoot -Recurse -Force
Copy-Item $normalizedZip (Join-Path $assets 'game.zip') -Force
Copy-Item $manifestPath (Join-Path $assets 'game.json') -Force
Copy-Item $ControlProfile (Join-Path $assets 'controls.json') -Force

$stringsPath = Join-Path $runtimeRoot 'app\src\main\res\values\strings.xml'
[xml] $strings = Get-Content -LiteralPath $stringsPath -Raw
$appName = $strings.SelectSingleNode('/resources/string[@name="app_name"]')
$sourceUrl = $strings.SelectSingleNode('/resources/string[@name="source_code_url"]')
$privacyUrl = $strings.SelectSingleNode('/resources/string[@name="privacy_policy_url"]')
if (-not $appName -or -not $sourceUrl -or -not $privacyUrl) {
    throw 'Runtime strings.xml is missing app_name, source_code_url, or privacy_policy_url.'
}
$appName.InnerText = $Title
$sourceUrl.InnerText = 'https://github.com/GITitdoneboi/Dos4Android'
$privacyUrl.InnerText = 'https://github.com/GITitdoneboi/Dos4Android/blob/main/documentation/PRIVACY.md'
$strings.Save($stringsPath)

$manifest = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
$manifest | Add-Member -NotePropertyName applicationId -NotePropertyValue $ApplicationId -Force
$manifest | Add-Member -NotePropertyName versionCode -NotePropertyValue $versionCode -Force
$manifest | Add-Member -NotePropertyName versionName -NotePropertyValue $VersionName -Force
$manifest | Add-Member -NotePropertyName buildType -NotePropertyValue $buildType -Force

if (-not $SkipNativeBuild) {
    & (Join-Path $repo 'build-tools\Build-Upstream.ps1') -Abis $Abis
}

$packageBuild = Join-Path $workRoot 'build'
foreach ($abi in $Abis) {
    $sourceLibrary = Join-Path $repo "upstream\whereq-dosbox\build\android\$abi\libdosbox.so"
    if (-not (Test-Path -LiteralPath $sourceLibrary)) {
        throw "Native library for $abi is missing: $sourceLibrary"
    }
    $abiDir = Join-Path $packageBuild "android\$abi"
    New-Item -ItemType Directory -Force -Path $abiDir | Out-Null
    Copy-Item $sourceLibrary (Join-Path $abiDir 'libdosbox.so') -Force
}

$gradleProps = @(
    "-Pdos2androidApplicationId=$ApplicationId",
    "-Pdos2androidAbis=$($Abis -join ',')",
    "-Pdos2androidVersionName=$VersionName",
    "-PappVersionCode=$versionCode",
    "-PappVersionName=$VersionName"
)
Push-Location $runtimeRoot
try {
    & '.\gradlew.bat' ':app:testDebugUnitTest' ":app:$taskName" '--console=plain' @gradleProps
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle failed with exit code $LASTEXITCODE"
    }
} finally {
    Pop-Location
}

$builtApk = Join-Path $runtimeRoot "app\build\outputs\apk\$buildType\app-$buildType.apk"
if (-not (Test-Path -LiteralPath $builtApk)) {
    throw "Gradle reported success but the APK was not created: $builtApk"
}
$buildTools = Join-Path $sdk 'build-tools\37.0.0'
$aapt = Join-Path $buildTools 'aapt.exe'
$apksigner = Join-Path $buildTools 'apksigner.bat'
$badging = & $aapt dump badging $builtApk
if ($LASTEXITCODE -ne 0) {
    throw 'Could not inspect the generated APK manifest.'
}
$packageLine = $badging | Select-String "^package: name='$([Regex]::Escape($ApplicationId))'"
if (-not $packageLine) {
    throw "Generated APK package ID does not match $ApplicationId."
}
& $apksigner verify --verbose $builtApk | Out-Host
if ($LASTEXITCODE -ne 0) {
    throw 'APK signature verification failed.'
}

Copy-Item $builtApk $apkPath -Force
$manifest | Add-Member -NotePropertyName apkSha256 -NotePropertyValue (Get-FileHash $apkPath -Algorithm SHA256).Hash -Force
$manifest | Add-Member -NotePropertyName apkPath -NotePropertyValue $apkPath -Force
$json = $manifest | ConvertTo-Json -Depth 20
[IO.File]::WriteAllText($reportPath, $json + [Environment]::NewLine, [Text.UTF8Encoding]::new($false))
Write-Host "Verified $buildType APK: $apkPath"
Write-Host "Application ID: $ApplicationId"
Write-Host "Build report: $reportPath"
