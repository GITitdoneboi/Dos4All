[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$source = Join-Path $root 'build\munt-2.8.4'
$build = Join-Path $root 'build\munt-wasm'
$commit = 'f5b968c4faf180c7e687346a4e0ad426eee5f2af'
$emccOutput = & emcc --version
$version = $emccOutput | Select-Object -First 1
if ($LASTEXITCODE -ne 0 -or $version -notmatch '\b5\.0\.2\b') {
    throw 'Activate the pinned Emscripten 5.0.2 toolchain first.'
}
if (-not (Test-Path $source)) {
    & git clone --quiet --depth 1 --branch munt_2_8_4 https://github.com/munt/munt.git $source
    if ($LASTEXITCODE -ne 0) { throw 'Cloning pinned Munt failed.' }
}
if ((& git -C $source rev-parse HEAD).Trim() -ne $commit) {
    throw 'Munt source does not match the pinned commit.'
}
& git -C $source diff --quiet HEAD
if ($LASTEXITCODE -ne 0) { throw 'Munt source has local changes.' }
& emcmake cmake -S (Join-Path $source 'mt32emu') -B $build -G Ninja `
    -DCMAKE_BUILD_TYPE=Release -Dlibmt32emu_SHARED=OFF -DBUILD_TESTING=OFF
if ($LASTEXITCODE -ne 0) { throw 'Configuring offline libmt32emu failed.' }
& cmake --build $build --parallel 4
if ($LASTEXITCODE -ne 0) { throw 'Building offline libmt32emu failed.' }
Write-Output "Built LGPL libmt32emu from Munt $commit at $build"
