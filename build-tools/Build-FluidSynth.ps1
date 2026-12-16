[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$source = Join-Path $root 'build\fluidsynth-2.6.4'
$build = Join-Path $root 'build\fluidsynth-wasm'
$commit = '38a823746e55b19aa703efaecd5933e214bc2d6f'
$gcemCommit = '012ae73c6d0a2cb09ffe86475f5c6fba3926e200'
$emccOutput = & emcc --version
$version = $emccOutput | Select-Object -First 1
if ($LASTEXITCODE -ne 0 -or $version -notmatch '\b5\.0\.2\b') {
    throw 'Activate the pinned Emscripten 5.0.2 toolchain first.'
}
if (-not (Test-Path $source)) {
    & git clone --quiet --depth 1 --branch v2.6.4 https://github.com/FluidSynth/fluidsynth.git $source
    if ($LASTEXITCODE -ne 0) { throw 'Cloning pinned FluidSynth failed.' }
}
if ((& git -C $source rev-parse HEAD).Trim() -ne $commit) {
    throw 'FluidSynth source does not match the pinned commit.'
}
& git -C $source diff --quiet HEAD
if ($LASTEXITCODE -ne 0) { throw 'FluidSynth source has local changes.' }
& git -C $source submodule update --init --depth 1 gcem
if ($LASTEXITCODE -ne 0) { throw 'Obtaining the pinned GCEM source failed.' }
$gcem = Join-Path $source 'gcem'
if ((& git -C $gcem rev-parse HEAD).Trim() -ne $gcemCommit) {
    throw 'GCEM source does not match the pinned commit.'
}
& git -C $gcem diff --quiet HEAD
if ($LASTEXITCODE -ne 0) { throw 'GCEM source has local changes.' }
$options = @(
    '-DCMAKE_BUILD_TYPE=MinSizeRel', '-DBUILD_SHARED_LIBS=OFF', '-Dosal=cpp11',
    '-DCMAKE_C_FLAGS=', '-DCMAKE_CXX_FLAGS=', "-DGCEM_INCLUDE_DIR=$gcem\include"
)
foreach ($feature in @('alsa','aufile','dbus','jack','network','threads','libsndfile',
        'ladspa','readline','openmp','sdl3','signalsmith','native-dls','oss',
        'pulseaudio','pipewire','portaudio','oboe')) {
    $options += "-Denable-$feature=OFF"
}
& emcmake cmake -S $source -B $build -G Ninja @options
if ($LASTEXITCODE -ne 0) { throw 'Configuring offline FluidSynth failed.' }
& cmake --build $build --target libfluidsynth --parallel 4
if ($LASTEXITCODE -ne 0) { throw 'Building offline FluidSynth failed.' }
Write-Output "Built LGPL FluidSynth $commit at $build"
