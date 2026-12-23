[CmdletBinding()]
param(
    [string]$SourceDirectory = 'build\jsdos-8.5.4',
    [string]$EmulatorsSourceDirectory = 'build\emulators-8.5.3'
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if (-not [System.IO.Path]::IsPathRooted($SourceDirectory)) {
    $SourceDirectory = Join-Path $repositoryRoot $SourceDirectory
}
$sourceRoot = [System.IO.Path]::GetFullPath($SourceDirectory)
$runtimeRoot = Join-Path $repositoryRoot 'build\dos4all-runtime'
$patchedEmulators = Join-Path $repositoryRoot 'build\emulators-audio'
$repositoryUrl = 'https://github.com/caiiiycuk/js-dos.git'
$pinnedCommit = 'f9ab5b3afc2f8bb748a8cd688d8d3603df270351'
$cachePatch = Join-Path $PSScriptRoot 'patches\jsdos-8.5.4-local-bundle-cache.patch'

foreach ($command in @('git', 'node', 'corepack')) {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        throw "Required build tool '$command' was not found on PATH."
    }
}

if (-not (Test-Path $sourceRoot)) {
    New-Item -ItemType Directory -Force -Path (Split-Path $sourceRoot -Parent) | Out-Null
    & git clone --no-checkout $repositoryUrl $sourceRoot
    if ($LASTEXITCODE -ne 0) {
        throw "Could not clone the pinned js-dos source from $repositoryUrl"
    }
    & git -C $sourceRoot checkout --detach $pinnedCommit
    if ($LASTEXITCODE -ne 0) {
        throw "Could not check out pinned js-dos commit $pinnedCommit"
    }
}

if (-not (Test-Path (Join-Path $sourceRoot '.git'))) {
    throw "SourceDirectory is not a js-dos Git checkout: $sourceRoot"
}
$actualCommit = (& git -C $sourceRoot rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or $actualCommit -ne $pinnedCommit) {
    throw "Expected js-dos commit $pinnedCommit, found '$actualCommit'."
}

$changes = (& git -C $sourceRoot diff HEAD --binary --unified=0) -join "`n"
if ($LASTEXITCODE -ne 0) { throw 'Checking js-dos source changes failed.' }
$expected = [IO.File]::ReadAllText($cachePatch).Replace("`r`n", "`n").TrimEnd()
if (-not $changes) {
    & git -C $sourceRoot apply --unidiff-zero --check $cachePatch
    if ($LASTEXITCODE -ne 0) { throw 'The local bundle cache patch does not apply to the pinned source.' }
    & git -C $sourceRoot apply --unidiff-zero $cachePatch
    if ($LASTEXITCODE -ne 0) { throw 'Applying the local bundle cache patch failed.' }
} elseif ($changes.TrimEnd() -ne $expected) {
    throw "js-dos source has changes other than the expected local bundle cache patch: $sourceRoot"
}

Push-Location $sourceRoot
try {
    $jsDosVersion = (Get-Content 'package.json' -Raw | ConvertFrom-Json).version
    if ($jsDosVersion -ne '8.5.4') {
        throw "Expected js-dos 8.5.4, found '$jsDosVersion'."
    }

    & corepack yarn install --frozen-lockfile
    if ($LASTEXITCODE -ne 0) {
        throw 'Installing the pinned js-dos dependencies failed.'
    }
    $emulatorsVersion = (Get-Content 'node_modules\emulators\package.json' -Raw | ConvertFrom-Json).version
    if ($emulatorsVersion -ne '8.5.3') {
        throw "Expected emulators 8.5.3, found '$emulatorsVersion'."
    }

    $emulatorDistribution = Join-Path $sourceRoot 'node_modules\emulators\dist'
    $publicEmulators = Join-Path $sourceRoot 'public\emulators'
    if (-not (Test-Path (Join-Path $emulatorDistribution 'wdosbox.wasm'))) {
        throw "The pinned emulators package is missing its DOSBox WebAssembly runtime."
    }
    New-Item -ItemType Directory -Force -Path $publicEmulators | Out-Null
    Copy-Item -Path (Join-Path $emulatorDistribution '*') -Destination $publicEmulators -Recurse -Force
    & (Join-Path $PSScriptRoot 'Build-EmulatorsAudio.ps1') -SourceDirectory $EmulatorsSourceDirectory
    foreach ($asset in @(
        'emulators.js', 'emulators.js.map',
        'wdosbox.js', 'wdosbox.js.symbols', 'wdosbox.wasm',
        'wdosbox-x.js', 'wdosbox-x.js.symbols', 'wdosbox-x.wasm',
        'wdosbox-x-jspi.js', 'wdosbox-x-jspi.js.symbols', 'wdosbox-x-jspi.wasm',
        'wlibzip.js', 'wlibzip.wasm'
    )) {
        Copy-Item (Join-Path $patchedEmulators $asset) $publicEmulators -Force
    }

    & corepack yarn run build
    if ($LASTEXITCODE -ne 0) {
        throw 'Building the pinned js-dos player failed.'
    }

    $jsDosBuild = Join-Path $sourceRoot 'dist'
    foreach ($asset in @('js-dos.js', 'js-dos.css')) {
        $sourceAsset = Join-Path $jsDosBuild $asset
        if (-not (Test-Path $sourceAsset)) {
            throw "The js-dos build did not produce required asset '$asset'."
        }
        New-Item -ItemType Directory -Force -Path $runtimeRoot | Out-Null
        Copy-Item $sourceAsset -Destination $runtimeRoot -Force
    }

    $runtimeEmulators = Join-Path $runtimeRoot 'emulators'
    New-Item -ItemType Directory -Force -Path $runtimeEmulators | Out-Null
    Copy-Item -Path (Join-Path $emulatorDistribution '*') -Destination $runtimeEmulators -Recurse -Force
    foreach ($asset in @(
        'emulators.js', 'emulators.js.map',
        'wdosbox.js', 'wdosbox.js.symbols', 'wdosbox.wasm',
        'wdosbox-x.js', 'wdosbox-x.js.symbols', 'wdosbox-x.wasm',
        'wdosbox-x-jspi.js', 'wdosbox-x-jspi.js.symbols', 'wdosbox-x-jspi.wasm',
        'wlibzip.js', 'wlibzip.wasm'
    )) {
        Copy-Item (Join-Path $patchedEmulators $asset) $runtimeEmulators -Force
    }

    $licenses = Join-Path $runtimeRoot 'licenses'
    New-Item -ItemType Directory -Force -Path $licenses | Out-Null
    Copy-Item (Join-Path $sourceRoot 'node_modules\emulators\LICENSE') `
        (Join-Path $licenses 'emulators-GPL-2.0.txt') -Force
    Copy-Item (Join-Path $sourceRoot 'mcp\notices\libzip-LICENSE') `
        (Join-Path $licenses 'libzip-LICENSE.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-audio-SOURCE.txt') `
        (Join-Path $licenses 'emulators-audio-SOURCE.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-aspect.patch') `
        (Join-Path $licenses 'emulators-aspect.patch') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-joystick.patch') `
        (Join-Path $licenses 'emulators-joystick.patch') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-joystick-SOURCE.txt') (Join-Path $licenses 'emulators-joystick-SOURCE.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-sockdrive-cache-SOURCE.txt') (Join-Path $licenses 'emulators-sockdrive-cache-SOURCE.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-sockdrive-cache.patch') (Join-Path $licenses 'emulators-sockdrive-cache.patch') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-large-files.patch') (Join-Path $licenses 'emulators-large-files.patch') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-large-files-SOURCE.txt') (Join-Path $licenses 'emulators-large-files-SOURCE.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\jsdos-8.5.4-local-bundle-cache-SOURCE.txt') `
        (Join-Path $licenses 'jsdos-local-bundle-cache-SOURCE.txt') -Force
    Copy-Item $cachePatch (Join-Path $licenses 'jsdos-local-bundle-cache.patch') -Force
    Copy-Item (Join-Path $repositoryRoot 'build\fluidsynth-2.6.4\LICENSE') `
        (Join-Path $licenses 'FluidSynth-LGPL-2.1.txt') -Force
    Copy-Item (Join-Path $repositoryRoot 'build\fluidsynth-2.6.4\gcem\LICENSE') `
        (Join-Path $licenses 'GCEM-Apache-2.0.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-fluidsynth-SOURCE.txt') `
        (Join-Path $licenses 'emulators-fluidsynth-SOURCE.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-fluidsynth.patch') `
        (Join-Path $licenses 'emulators-fluidsynth.patch') -Force
    Copy-Item (Join-Path $PSScriptRoot 'native\dos4all-midi.cpp') $licenses -Force
    Copy-Item (Join-Path $PSScriptRoot 'native\dos4all-dosbox.cpp') $licenses -Force
    Copy-Item (Join-Path $repositoryRoot 'build\munt-2.8.4\mt32emu\COPYING.LESSER.txt') `
        (Join-Path $licenses 'Munt-LGPL-2.1.txt') -Force
    Copy-Item (Join-Path $repositoryRoot 'build\munt-2.8.4\mt32emu\COPYING.txt') `
        (Join-Path $licenses 'Munt-GPL-2.0.txt') -Force
    Copy-Item (Join-Path $repositoryRoot 'build\munt-2.8.4\mt32emu\src\sha1\sha1.cpp') `
        (Join-Path $licenses 'Munt-SHA1-NOTICE.txt') -Force
    Copy-Item (Join-Path $PSScriptRoot 'patches\emulators-8.5.3-munt-SOURCE.txt') $licenses -Force
    Copy-Item (Join-Path $PSScriptRoot 'native\dos4all-mt32.cpp') $licenses -Force
}
finally {
    Pop-Location
}

foreach ($required in @(
    'js-dos.js',
    'js-dos.css',
    'emulators\emulators.js',
    'emulators\emulators.js.map',
    'emulators\wdosbox.js',
    'emulators\wdosbox.js.symbols',
    'emulators\wdosbox.wasm',
    'emulators\wdosbox-x.js',
    'emulators\wdosbox-x.js.symbols',
    'emulators\wdosbox-x.wasm',
    'emulators\wdosbox-x-jspi.js',
    'emulators\wdosbox-x-jspi.js.symbols',
    'emulators\wdosbox-x-jspi.wasm',
    'emulators\wlibzip.js',
    'emulators\wlibzip.wasm',
    'licenses\emulators-GPL-2.0.txt',
    'licenses\emulators-audio-SOURCE.txt',
    'licenses\emulators-aspect.patch',
    'licenses\emulators-joystick.patch',
    'licenses\emulators-joystick-SOURCE.txt',
    'licenses\emulators-sockdrive-cache-SOURCE.txt',
    'licenses\emulators-sockdrive-cache.patch',
    'licenses\emulators-large-files.patch',
    'licenses\emulators-large-files-SOURCE.txt',
    'licenses\jsdos-local-bundle-cache-SOURCE.txt',
    'licenses\jsdos-local-bundle-cache.patch',
    'licenses\libzip-LICENSE.txt',
    'licenses\FluidSynth-LGPL-2.1.txt',
    'licenses\GCEM-Apache-2.0.txt',
    'licenses\emulators-fluidsynth-SOURCE.txt',
    'licenses\emulators-fluidsynth.patch',
    'licenses\Munt-LGPL-2.1.txt',
    'licenses\Munt-GPL-2.0.txt',
    'licenses\Munt-SHA1-NOTICE.txt',
    'licenses\emulators-8.5.3-munt-SOURCE.txt',
    'licenses\dos4all-mt32.cpp',
    'licenses\dos4all-midi.cpp',
    'licenses\dos4all-dosbox.cpp'
)) {
    if (-not (Test-Path (Join-Path $runtimeRoot $required))) {
        throw "Generated runtime is incomplete; missing '$required'."
    }
}

Write-Output "Built local js-dos 8.5.4 runtime from $pinnedCommit"
Write-Output "Runtime assets: $runtimeRoot"
