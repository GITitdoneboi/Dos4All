[CmdletBinding()]
param(
    [string]$SourceDirectory = 'build\emulators-8.5.3',
    [string]$OutputDirectory = 'build\emulators-audio'
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if (-not [IO.Path]::IsPathRooted($SourceDirectory)) { $SourceDirectory = Join-Path $root $SourceDirectory }
if (-not [IO.Path]::IsPathRooted($OutputDirectory)) { $OutputDirectory = Join-Path $root $OutputDirectory }
$source = [IO.Path]::GetFullPath($SourceDirectory)
$output = [IO.Path]::GetFullPath($OutputDirectory)
$patch = Join-Path $PSScriptRoot 'patches\emulators-8.5.3-audio.patch'
$aspectPatch = Join-Path $PSScriptRoot 'patches\emulators-8.5.3-aspect.patch'
$fluidPatch = Join-Path $PSScriptRoot 'patches\emulators-8.5.3-fluidsynth.patch'
$joystickPatch = Join-Path $PSScriptRoot 'patches\emulators-8.5.3-joystick.patch'
$sockdrivePatch = Join-Path $PSScriptRoot 'patches\emulators-8.5.3-sockdrive-cache.patch'
$largeFilesPatch = Join-Path $PSScriptRoot 'patches\emulators-8.5.3-large-files.patch'
$commit = 'e6f4e5449a5b17ae3ea0fdccfd453c8d299e9ea5'

foreach ($command in @('git', 'node', 'corepack', 'emcc', 'emcmake', 'cmake', 'ninja')) {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        throw "Required build tool '$command' was not found on PATH. Activate Emscripten 5.0.2 first."
    }
}
$emccOutput = & emcc --version
$emccVersion = $emccOutput | Select-Object -First 1
if ($LASTEXITCODE -ne 0 -or $emccVersion -notmatch '\b5\.0\.2\b') {
    throw "Expected Emscripten 5.0.2, found '$emccVersion'."
}

if (-not (Test-Path $source)) {
    New-Item -ItemType Directory -Force -Path (Split-Path $source -Parent) | Out-Null
    & git clone --no-checkout https://github.com/js-dos/emulators.git $source
    if ($LASTEXITCODE -ne 0) { throw 'Cloning emulators source failed.' }
    & git -C $source checkout --detach $commit
    if ($LASTEXITCODE -ne 0) { throw 'Checking out the pinned emulators source failed.' }
}
if (-not (Test-Path (Join-Path $source '.git'))) {
    throw "SourceDirectory is not an emulators Git checkout: $source"
}
$actualCommit = (& git -C $source rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or $actualCommit -ne $commit) {
    throw "Expected emulators commit $commit, found '$actualCommit'."
}

$existingSubmodules = & git -C $source submodule status --recursive
if ($LASTEXITCODE -ne 0 -or ($existingSubmodules | Where-Object { $_ -match '^[+U]' })) {
    throw 'An existing emulator submodule is conflicted or at an unexpected commit.'
}
& git -C $source submodule foreach --quiet --recursive 'git diff --quiet && git diff --cached --quiet'
if ($LASTEXITCODE -ne 0) { throw 'An emulator submodule contains local changes.' }
& git -C $source -c 'url.https://github.com/.insteadOf=git@github.com:' submodule update --init --recursive
if ($LASTEXITCODE -ne 0) { throw 'Initializing pinned emulator submodules failed.' }
$submodules = & git -C $source submodule status --recursive
if ($LASTEXITCODE -ne 0 -or ($submodules | Where-Object { $_ -match '^[-+U]' })) {
    throw 'An emulator submodule is missing, conflicted, or at an unexpected commit.'
}

$changes = (& git -C $source diff HEAD --binary --unified=0 -- . ':(exclude)src/build.ts') -join "`n"
if ($LASTEXITCODE -ne 0) { throw 'Checking emulator source changes failed.' }
function Get-OrderedPatchText([string[]]$PatchPaths) {
    $sections = @()
    foreach ($patchPath in $PatchPaths) {
        $contents = [IO.File]::ReadAllText($patchPath).Replace("`r`n", "`n").TrimEnd()
        foreach ($section in [regex]::Split($contents, '(?m)(?=^diff --git )')) {
            if ($section -match '^diff --git a/([^ ]+) b/') {
                $sections += [PSCustomObject]@{ Path = $Matches[1]; Text = $section.TrimEnd() }
            }
        }
    }
    return (($sections | Sort-Object Path | ForEach-Object { $_.Text }) -join "`n")
}

$audioChanges = Get-OrderedPatchText @($patch)
$expected = Get-OrderedPatchText @($aspectPatch, $patch)
$withFluid = Get-OrderedPatchText @($aspectPatch, $patch, $fluidPatch)
$withJoystick = Get-OrderedPatchText @($aspectPatch, $patch, $fluidPatch, $joystickPatch)
$withSockdrive = Get-OrderedPatchText @($aspectPatch, $patch, $fluidPatch, $joystickPatch, $sockdrivePatch)
$withLargeFiles = Get-OrderedPatchText @($aspectPatch, $patch, $fluidPatch, $joystickPatch, $sockdrivePatch, $largeFilesPatch)
if (-not $changes) {
    & git -C $source apply --unidiff-zero --check $patch
    if ($LASTEXITCODE -ne 0) { throw 'The audio patch does not apply to the pinned source.' }
    & git -C $source apply --unidiff-zero $patch
    if ($LASTEXITCODE -ne 0) { throw 'Applying the audio patch failed.' }
}
if (-not $changes -or $changes.TrimEnd() -eq $audioChanges) {
    & git -C $source apply --unidiff-zero --check $aspectPatch
    if ($LASTEXITCODE -ne 0) { throw 'The aspect-scaler patch does not apply to the pinned source.' }
    & git -C $source apply --unidiff-zero $aspectPatch
    if ($LASTEXITCODE -ne 0) { throw 'Applying the aspect-scaler patch failed.' }
} elseif ($changes.TrimEnd() -ne $expected -and $changes.TrimEnd() -ne $withFluid -and
          $changes.TrimEnd() -ne $withJoystick -and $changes.TrimEnd() -ne $withSockdrive -and
          $changes.TrimEnd() -ne $withLargeFiles) {
    throw "Emulator source has changes other than the expected audio, aspect and joystick patches: $source"
}

$changes = (& git -C $source diff HEAD --binary --unified=0 -- . ':(exclude)src/build.ts') -join "`n"
if ($changes.TrimEnd() -ne $withFluid -and $changes.TrimEnd() -ne $withJoystick -and
    $changes.TrimEnd() -ne $withSockdrive -and $changes.TrimEnd() -ne $withLargeFiles) {
    & git -C $source apply --unidiff-zero --check $fluidPatch
    if ($LASTEXITCODE -ne 0) { throw 'The optional FluidSynth patch does not apply.' }
    & git -C $source apply --unidiff-zero $fluidPatch
    if ($LASTEXITCODE -ne 0) { throw 'Applying the FluidSynth patch failed.' }
}
$changes = (& git -C $source diff HEAD --binary --unified=0 -- . ':(exclude)src/build.ts') -join "`n"
if ($LASTEXITCODE -ne 0) { throw 'Checking joystick emulator source changes failed.' }
if ($changes.TrimEnd() -ne $withJoystick -and $changes.TrimEnd() -ne $withSockdrive -and
    $changes.TrimEnd() -ne $withLargeFiles) {
    & git -C $source apply --unidiff-zero --check $joystickPatch
    if ($LASTEXITCODE -ne 0) { throw 'The DOS joystick input patch does not apply to the pinned emulator source.' }
    & git -C $source apply --unidiff-zero $joystickPatch
    if ($LASTEXITCODE -ne 0) { throw 'Applying the DOS joystick input patch failed.' }
}
$changes = (& git -C $source diff HEAD --binary --unified=0 -- . ':(exclude)src/build.ts') -join [char]10
if ($LASTEXITCODE -ne 0) { throw 'Checking Sockdrive cache changes failed.' }
if ($changes.TrimEnd() -ne $withSockdrive -and $changes.TrimEnd() -ne $withLargeFiles) {
    & git -C $source apply --unidiff-zero --check $sockdrivePatch
    if ($LASTEXITCODE -ne 0) { throw 'The bounded Sockdrive cache patch does not apply to the pinned emulator source.' }
    & git -C $source apply --unidiff-zero $sockdrivePatch
    if ($LASTEXITCODE -ne 0) { throw 'Applying the bounded Sockdrive cache patch failed.' }
}
$changes = (& git -C $source diff HEAD --binary --unified=0 -- . ':(exclude)src/build.ts') -join [char]10
if ($LASTEXITCODE -ne 0) { throw 'Checking file-backed large bundle changes failed.' }
if ($changes.TrimEnd() -ne $withLargeFiles) {
    & git -C $source apply --unidiff-zero --check $largeFilesPatch
    if ($LASTEXITCODE -ne 0) { throw 'The file-backed large bundle patch does not apply to the pinned emulator source.' }
    & git -C $source apply --unidiff-zero $largeFilesPatch
    if ($LASTEXITCODE -ne 0) { throw 'Applying the file-backed large bundle patch failed.' }
}
Copy-Item (Join-Path $PSScriptRoot 'native\dos4all-midi.cpp') (Join-Path $source 'native\jsdos\dosbox\dos4all-midi.cpp') -Force
Copy-Item (Join-Path $PSScriptRoot 'native\dos4all-mt32.cpp') (Join-Path $source 'native\jsdos\dosbox\dos4all-mt32.cpp') -Force
Copy-Item (Join-Path $PSScriptRoot 'native\dos4all-dosbox.cpp') (Join-Path $source 'native\jsdos\dosbox\dos4all-dosbox.cpp') -Force
& (Join-Path $PSScriptRoot 'Build-FluidSynth.ps1')
if (-not $?) { throw 'Building the pinned FluidSynth dependency failed.' }
& (Join-Path $PSScriptRoot 'Build-Munt.ps1')
if (-not $?) { throw 'Building the pinned Munt dependency failed.' }
$fluidSource = Join-Path $root 'build\fluidsynth-2.6.4'
$fluidBuild = Join-Path $root 'build\fluidsynth-wasm'
$muntBuild = Join-Path $root 'build\munt-wasm'

Push-Location $source
try {
    & corepack yarn install --frozen-lockfile --non-interactive
    if ($LASTEXITCODE -ne 0) { throw 'Installing pinned emulator build dependencies failed.' }
    & emcmake cmake -S . -B build\wasm -G Ninja -DCMAKE_BUILD_TYPE=Release -DDOSBOX_DEBUG=OFF `
        "-DDOS4ALL_FLUID_SOURCE=$fluidSource" "-DDOS4ALL_FLUID_BUILD=$fluidBuild" "-DDOS4ALL_MUNT_BUILD=$muntBuild"
    if ($LASTEXITCODE -ne 0) { throw 'Configuring the emulator WebAssembly build failed.' }
    & node -e "require('ts-node/register/transpile-only');require('./gulpfile.ts/wasm').wasm(false,false)(e=>{if(e){console.error(e);process.exitCode=1}})"
    if ($LASTEXITCODE -ne 0) { throw 'Building the pinned WebAssembly runtime targets failed.' }
    & node (Join-Path $PSScriptRoot 'test-file-backed-save-archive.cjs') (Join-Path $source 'build\wasm\wlibzip.js')
    if ($LASTEXITCODE -ne 0) { throw 'The file-backed save archive regression test failed.' }
    & node -e "require('ts-node/register/transpile-only');require('./gulpfile.ts/emulators').compileJs(e=>{if(e){console.error(e);process.exitCode=1}})"
    if ($LASTEXITCODE -ne 0) { throw 'Compiling the emulator and Sockdrive JavaScript failed.' }
    & node -e "require('ts-node/register/transpile-only');require('./gulpfile.ts/emulators').emulators(false)(e=>{if(e){console.error(e);process.exitCode=1}})"
    if ($LASTEXITCODE -ne 0) { throw 'Assembling the DOSBox and DOSBox-X worker scripts failed.' }

    New-Item -ItemType Directory -Force -Path $output | Out-Null
    $assets = @(
        'dist\emulators.js', 'dist\emulators.js.map',
        'build\wasm\wlibzip.js', 'build\wasm\wlibzip.wasm',
        'dist\wdosbox.js', 'dist\wdosbox-x.js', 'dist\wdosbox-x-jspi.js',
        'build\wasm\wdosbox.wasm', 'build\wasm\wdosbox.js.symbols',
        'build\wasm\wdosbox-x.wasm', 'build\wasm\wdosbox-x.js.symbols',
        'build\wasm\wdosbox-x-jspi.wasm', 'build\wasm\wdosbox-x-jspi.js.symbols'
    )
    Copy-Item $assets $output -Force
    foreach ($workerName in @('wdosbox.js','wdosbox-x.js','wdosbox-x-jspi.js')) {
        & node --check (Join-Path $output $workerName)
        if ($LASTEXITCODE -ne 0) { throw "The generated emulator worker '$workerName' is invalid JavaScript." }
    }
} finally {
    Pop-Location
}

Write-Output "Built patched emulators 8.5.3 from $commit"
Write-Output "Runtime assets: $output"
