# Dos4All progress

The single-app library scope and “Dos4All” name replace the earlier per-game
APK-generator plan. Previous verified baseline commits remain in history; the
legacy packager and Windows GUI files have been removed from the active tree.
The WhereQ native baseline remains available only as an optional reference.

**Two sampled importer blockers resolved:** Cartels and Cutthroat$ supplies
both `BASICA.COM` and `BASICA.EXE`; the prior importer treated them as
ambiguous. Validated batch helpers now follow the pinned native shell's
COM/EXE/BAT order, while bare main startup selection remains conservative
and nested batches/missing helpers remain explicit errors. Castlevania's
original `CONFIG -set "tandy=on"` stays in its Tandy menu branch. Only
registered Tandy on/off/auto values, optional explicit CONFIG.COM, and
terminal literal EXIT are supported; local CONFIG shadowing and other
CONFIG commands are rejected.

All 31 focused provider tests and the Android debug build pass. The current
host-compiled importer translated both unchanged provider archives.
Native validation reused the unchanged packaged backend from `9684a72`
in a fresh owned Android 15 x86_64 emulator with the tool versions below.
Cartels ran BASICA and displayed the new-game prompt/initialized-data-diskette
notice; Castlevania received menu key `2`, ran CEGA and displayed its title.
Both reported no native panic. A synthetic COM/EXE fixture independently
read back `COM`, explicit `EXE`, and native CONFIG `tandy=on`.
Original batches and supplied executables were not modified or replaced;
no protection was bypassed. Screenshots and readbacks are retained under
session evidence `importer-two-20261216`. These are worker-API startup
observations, not full gameplay, audio-quality, save-file, library-UI or
physical-device claims. Retroid installation remains deferred.
The owned AVD, debug-port forward and five temporary archive/bundle files
were removed after verification; existing emulator 5554 was left running.

**Ten random eXoDOS startup checks:** Tested a clean APK from `9684a72`
on a disposable Android 15 x86_64 emulator, WebView 124.0.6367.219,
Android Emulator 37.3.10.0 and ADB 37.0.3-16887417 on Windows.
APK SHA-256:
`26dd03acba526e3f9af226096e02e38c854aad52ad418a3691b139d4b3044b79`.
All 47 packaged runtime files match the local runtime build; unrelated
dirty controller files were excluded. Retroid and existing emulator 5554
were not modified.

The ten titles were selected once with seed `20261216092104` from a
bounded set of 2,950 parser-eligible, uniquely matched metadata candidates.
The selection record notes that auxiliary ZIPs were initially mistaken
for game ZIPs; paths were corrected without changing the selected titles.
All final game ZIPs came from the supported `eXoDOS/eXo/eXoDOS/` provider
path, with exact index sizes/SHA-1 and valid ZIP checks. Each selected title
was retained, including failures; this is not a random sample of the
entire catalogue or of oversized archives.

Seven displayed normal startup/menu/game screens: Arya Vaiv, Computer Quiz,
Dismal Passages, Strider, The Maniac, Perfect Worlds and Round 42.
Project-X ran its animated intro and then requested a copy-protection code;
no code was guessed or protection bypassed. Cartels and Cutthroat$ was
blocked by the importer's ambiguous BASICA helpers, and Castlevania by the unsupported
batch command `CONFIG -set "tandy=on"`. These are importer/startup results,
not proof the underlying games cannot run.

The eight launched native programs remained identifiable and reported no
panics. Captured screenshots show their actual startup states; recorded
key inputs advanced several prompts. Longer follow-ups resolved apparent
black/intro transitions. Airplane mode was enabled and captured WebView
requests contained no external URLs. Launches used the packaged worker API,
not the launcher UI. Full gameplay, audio quality, physical controllers,
changed-file persistence and physical-device compatibility were not tested.
The per-title matrix is in `COMPATIBILITY.md`; source checksums, sampling
record, raw results and screenshots are retained in session evidence.
The owned AVD, clean-source export and all 18 temporary game ZIP/bundle
files were removed after verification; the tested debug APK is retained.

**Further configuration audit:** The packaged DOSBox already implements
Sound Blaster `sbtype`, `sbbase`, `dma`, `hdma`, `sbmixer`, `oplmode` and
`oplemu`, but the eXoDOS importer rejected them. It now preserves registered
values, including `sbtype=none`, instead of replacing hardware/audio choices.
The native registered `386_prefetch` CPU is also accepted with normal/auto
cores, including the default core. The simple core remains explicitly
incompatible; `486_prefetch` is not registered in this backend and stays
rejected. Unsupported `oplemu=nuked` is not replaced with another OPL engine.
Evidence is the pinned DOSBox `528578d5a6f76afd4d5ef4e722b5670826f1183a`:
`src/dosbox.cpp` property registration, `src/hardware/sblaster.cpp` hardware
selection, `src/hardware/adlib.cpp` OPL handlers and `src/cpu/cpu.cpp`
prefetch/core selection. The runtime CMake source list includes these modules.

Both default and hypothetical selected-SF2 audits completed all 7,666
source configs. Named-executable lookup increased from 3,783 to 3,816;
all previously eligible configs remained eligible. Across each mode, 94
profiles passed their previous first rejection, but only 33 reached lookup:
other profiles exposed subsequent unsupported settings/startup requirements.
This uses an empty game ZIP, not gameplay or proof of available game assets.
The metadata snapshot SHA-256 is
`f5d6f3faeee457d35d56a8702e5eb5c932162bca8f2d7f2f0b28d2e9a0bf2da1`.
All 27 focused provider tests pass on Windows with Microsoft JDK 21.0.13.
No physical-device launch or installation was performed for this audit.

Leading default-mode first blockers remain SoundCanvas bank requests (758),
Staging MCB policies (700), MT-32 settings/devices (657) and enabled GUS (369).
These are first-error counts, not complete diagnoses of each profile.
Selecting a bank did not increase eligibility in this snapshot: mixed ECE
profiles still encounter MT-32 ROM-directory settings or other unsupported
ECE options. This remains an importer limitation, not evidence that a ROM
directory alone activates MT-32 hardware. Startup helpers, multiple mounts,
native networking, explicit MIDI disable and other controls need separate
semantic checks; no settings were silently ignored to inflate these counts.

**Previous-session launch stall:** Breakfree (1995)'s actual installed bundle
starts and relaunches with its existing configuration; the user also confirmed
that restarting the app allowed it to run. The same "Preparing game files"
stall was reproduced with synthetic previous sessions in the shipped APK.
Overlapping save requests could pass the same pre-await check and overwrite
one another's filesystem completion callback. A save requested after DOS
exited could also wait forever for a terminated worker.
The protocol now deduplicates snapshots after the asynchronous sockdrive
query, rejects persistence against an ended session, and rejects outstanding
save requests when it exits. Shutdown can finish instead of trapping the next
launch. Previously persisted bytes remain unchanged; final unsaved data from
an already-ended worker cannot be recovered and is reported as an error.

The full-player Android 15 x86_64 regression failed before both fixes and
now passes: overlapping snapshots settle consistently, a seeded 127-byte
save remains byte-identical, and the next DOS session reads its synthetic
file. Concurrent save/shutdown settles without hanging. Existing shutdown
ordering and mouse-check regressions also pass. This reproduces a matching
lifecycle defect, not the exact unobserved sequence on Retroid. The user's
running physical-device session was not interrupted or updated.

**Missing mouse-check helper:** A cached Adult Film Cameraman (1994)
archive contains a `CAMMAN.BAT` mouse-presence guard but no `MOUSECHK`
utility. This is a confirmed representative, not proof of the originally
reported title. The original utility and its complete semantics were not
available. An original `Z:\MOUSECHK.COM` now implements the documented
INT 33h driver-status contract, returning DOS errorlevel 0/1 after checking
for null and IRET-only vectors. It is not a mouse driver or an unconditional
success stub. No original utility or game data is bundled.
The provider permits this fallback only for the missing argument-free
`mousechk`/`mousechk.com` followed immediately by an errorlevel-1 guard.
Provided helpers retain precedence; other missing helpers and arguments
remain explicit errors. Literal batch `CD` tracks existing directories and
preserves DOS's unchanged working directory after a failed change.
Directory changes with nonterminal branches remain unsupported.

The actual source configuration and unmodified batch now pass translation.
Synthetic programs in the packaged Android 15 x86_64 WebView verified an
installed driver, null vector, IRET-only vector, real handler reporting
absence, local-helper precedence and failed-CD behavior. All five scenarios,
seven existing audio regressions and 37 focused Android tests passed.
This is not a physical-device gameplay observation. The separate A-Pac
missing `mt32\SoundCanvas.sf2` selection error is not fixed or bypassed.

**Persistent eXoDOS file index:** Validated file metadata now survives app
restarts in a bounded 24-hour disk cache. Fresh memory/disk copies avoid
another index download; opening the cached index does not extend its age.
**Refresh index** explicitly bypasses both copies. Downloads are validated
before atomic replacement, so failed/invalid refreshes preserve the last
good cache. Invalid cached data reports the refresh action rather than
silently hiding the failure. Artwork-title memory entries remain keyed to
their source archive when a refreshed index changes that archive.
Cache lifecycle, persistence and recovery are covered by focused synthetic
tests; no physical-device cache behavior or timing is claimed.

**Optional local SoundFont integration:** The packaged classic worker now
routes DOS MPU-401 MIDI through official FluidSynth into its existing mixer.
Per-game **SoundFont settings** accepts an explicitly selected local SF2;
the original game archive, touch configuration, save identity and default
audio remain separate and unchanged. Banks are capped at 128 MiB and are not
bundled. Removing a bank does not remove saves. Missing source-requested banks
yield a local-selection error; choosing another bank is an explicit override,
not an exact SoundCanvas match, MT-32 emulation or complete GS compatibility.
Unknown synth options and MT-32 requests remain explicit errors.

Validation used the actual packaged WebView on the disposable Android 15
x86_64 emulator, not a physical Retroid. A synthetic MPU-401 tone produced
178,688 samples (RMS 0.002642, peak 0.023468); default MIDI remained exactly
silent. Shareware Doom 1.9, configured for General MIDI with SFX, OPL and
speaker disabled, reached E1M1: 154 rendered frames, running program `DOOM`,
659,456 PCM samples (RMS 0.007396, peak 0.099152), no panic or clipping.
The captured frame shows the actual level, not just a menu. A missing SF2
rejected startup promptly with the actionable native bank error instead of
hanging; an invalid-but-present SF2 also rejected with that error.
The seven audio/WebView tests and 31 focused Android tests passed.
These are short functional PCM observations, not audible-quality
or performance measurements. The earlier 3,783/7,666 default-configuration
audit is not a selected-bank compatibility count.

The integrated worker is 1,664,190 bytes, versus 1,459,002 before synthesis.
FluidSynth and GCEM source pins, licences, integration sources and rebuild/
relink instructions are shipped with the runtime. No SoundFont or ROM is bundled.
TimGM6mb is only the explicitly identified GPL-2 fixture used for validation.
Physical Retroid synthesis remains unverified.

**Earlier offline FluidSynth feasibility (before integration):** An isolated
build of official FluidSynth 2.6.4, commit
`38a823746e55b19aa703efaecd5933e214bc2d6f`, successfully rendered actual
SoundFont PCM in WebAssembly. This establishes that an offline synth
dependency is practical; it does not establish DOSBox, Android or game
compatibility. The pinned DOSBox-X vendored implementation is guarded by
`!C_FLUIDSYNTH && defined(WIN32)`. Setting `C_FLUIDSYNTH` requests an external
library; it does not enable that Windows implementation for WASM.

The official LGPL-2.1-or-later library built with Emscripten 5.0.2,
`MinSizeRel`, static linking and the `cpp11` OS abstraction. Device audio/MIDI
drivers, networking, threaded rendering, OpenMP, DLS, SF3 and optional effects
dependencies were disabled. GCEM revision
`012ae73c6d0a2cb09ffe86475f5c6fba3926e200` supplies Apache-2.0-licensed
compile-time table calculations; the upstream downloader verifies its SHA-256.
Any production source/notice package must account for both dependencies.

| Measured isolated component | Bytes | Boundary |
|---|---:|---|
| Linked synth-probe WASM | 241,973 | Not an integrated worker or APK size delta |
| Node probe JavaScript | 69,922 | Includes host-filesystem test support, not shipping browser glue |
| TimGM6mb SF2 | 5,969,788 | Separate GPL-2 bank; not SoundCanvas and not included in the app |

The bank came from Debian's `timgm6mb-soundfont_1.3.orig.tar.gz`, verified
against the published source checksum
`af8f3a00e416dfb262bcaa904a1c84df04a51b72bbc1313aed012bc754bdf99b`.
The extracted bank SHA-256 is
`c5378b62028c920cb11e4803327983fee2f2cdff5dc89c708e39da417e51c854`.
Debian's copyright record identifies Tim Brechbill and David Bolton and
provides GPL-2 distribution terms. This is a usable separately identified
GM-bank candidate, not permission to rename it to a requested SoundCanvas
bank. GeneralUser GS also permits software distribution, but its own licence
discloses sample-origin uncertainty; it is not an identity match either.

The probe ran under Node 24.16.0 on Windows 11 x64, with a configured 64 MiB
initial WASM heap. Piano, violin and lead presets each rendered 102,400
stereo frames at 48 kHz. Peaks were 773, 1,375 and 1,245 respectively;
all-sounds-off reduced dry output to peak 1. This is synthetic MIDI-to-PCM
validation, not audible WebView playback, DOS MPU-401/mixer validation,
Retroid testing or a RAM/performance benchmark. Source and configure/build/
playback logs are retained with the session evidence.

**Release decision:** No APK update or production synth support is claimed.
The classic worker still needs an explicit MIDI-to-mixer adapter, offline
bank staging, actionable missing/invalid-bank errors instead of silent MIDI
fallback, source/notice packaging and real game/WebView validation. All 1,492
source SoundFont requests name the external `mt32\soundcanvas.sf2`; the
per-game importer does not stage a matching shared bank. A third-party
installer renames Patch93's SC-55 bank to this filename, but that is not
authoritative eXoDOS bank identity or redistribution evidence. Its Archive
metadata has no explicit licence grant and describes bank-0-only GM, not
full GS. No SC-55 bank or Roland ROM was downloaded or bundled.

The safest next implementation is an explicitly selected, named GM bank or
a user-selected exact bank, connected to the existing mixer and enabled only
for an explicit synth selection. Preserve existing default MIDI behavior,
keep MT-32 separate, and never silently map SoundCanvas to TimGM/GeneralUser.
Provider acquisition policies and device data are unchanged.

Evidence sources: [FluidSynth release and source](https://github.com/FluidSynth/fluidsynth/tree/38a823746e55b19aa703efaecd5933e214bc2d6f),
[TimGM copyright/licence](https://sources.debian.org/data/main/t/timgm6mb-soundfont/1.3-5/debian/copyright),
[TimGM source archive/checksums](https://deb.debian.org/debian/pool/main/t/timgm6mb-soundfont/),
[GeneralUser GS licence](https://github.com/mrbumpy409/GeneralUser-GS/blob/684543d5e5efaef08d02be50dcda8d552478fa60/documentation/LICENSE.txt),
[third-party filename alias](https://github.com/obrie/retrokit/blob/f6c391c80a042c2d5c9b8e63d892b0ca7d7ca2fd/bin/setup/systems/pc/soundfonts.sh),
and [SC-55 provider metadata](https://archive.org/metadata/sc-55).

**Largest remaining dependency blockers (bounded investigation):** No safe
allow-list-only improvement was found for external SoundFonts, MT-32 or MCB
`deny`. Coverage remains 3,783 of 7,666 configurations reaching named-file
lookup, not 3,783 working games. No further APK was installed by this
investigation; the last delivery is the verified native-rate milestone.

| Requirement | First blockers | Total source occurrences | Current boundary |
|---|---:|---:|---|
| `fluid.soundfont` | 740 | 1,492 | Active classic worker has no FluidSynth/SoundFont synthesizer |
| `mcb_fault_strategy=deny` | 700 | 705 | Staging memory-fault policy is not implemented by the pinned backend |
| `mididevice=mt32` | 655 | 694 | Active classic worker has no MT-32 synthesizer or supplied control/PCM ROM set |

These are overlapping source counts, not additional compatible titles.
All 740 first-blocking SoundFont configurations leave the MIDI device and
MPU-401 mode unspecified; none explicitly disables MIDI. Treating their
bank paths as unused would therefore be an unverified audio downgrade.
All 700 first-blocking MCB configurations also request Staging video memory
settings (`vmemsize=auto`: 697; `8`: 2; `1`: 1), so implementing MCB `deny`
alone would not make those configurations eligible.

The actual build graph compiles classic `src/gui/midi.cpp`: it selects
platform MIDI handlers and can fall back to `Midi_none`, whose playback
methods do nothing. The WebAssembly build has no classic FluidSynth/Munt
handler; accepting a device name or providing a bank file does not create
one. The tree's DOSBox-X sources include optional synthesis code, but this
is not a validated drop-in app backend or a license to supply external banks
or Roland ROMs. A future integration needs a reproducible offline synth
backend and an explicitly redistributable or user-selected matching bank;
MT-32 also needs a permitted control/PCM ROM set. Do not silently substitute
another SoundFont, OPL, silence, or a different memory policy.

Existing focused provider/staging regressions remain passing. Five focused
compiled-translator probes separately confirmed rejection of MT-32,
FluidSynth, a SoundFont path, an MT-32 ROM directory and MCB `deny`. Exact
public source configurations for A-Pac (1999), 3D Bomber (1998) and 1st Chess
Tutor (1992) were also checked and rejected at their corresponding
requirements. These were configuration checks using an empty archive,
not game launches; no unsupported setting was removed to force a launch.
No bank, ROM or additional game archive was acquired or committed.

**Native audio rates / MCB policy boundary:** The pinned `dosbox.cpp`
registers 49716 Hz for both the mixer and OPL. The actual compiled
`native/jsdos/dosbox/jsdos-mixer.cpp` reads the configured mixer rate and
reports it unchanged to the worker; the packaged worklet resamples that
source clock to the Android audio output clock. Translation now preserves
all eight declared native mixer/OPL rates, without replacing 49716 with
44100 or 48000. The same source inspection found fixed 2048-frame streaming
blocks, not a configurable desktop audio device: other `mixer.blocksize`
values are now explicitly rejected instead of being accepted but unused.

The actual source configurations include 537 mixer-rate requests for 49716,
546 OPL-rate requests for 49716, and 705 `mcb_fault_strategy=deny` requests.
Staging 0.81.1's `deny` policy is not equivalent to this backend's fixed MCB
checks, particularly upper-memory process cleanup and coalescing. It remains
rejected with an explicit capability explanation; no memory-fault policy is
silently discarded. Supporting it properly would require separate backend
work, not an allow-list alias.

The full 7,666-config structural audit now reaches named-file lookup for
3,783 configs, up from 3,781; no previously eligible config regressed.
Removing a first blocker is not a successful import: most affected
high-rate configs next require external SoundFonts/MIDI/GUS or another
unsupported feature. Current leading first blockers include external
SoundFont (740), MCB `deny` (700), MT-32 MIDI (655) and GUS (357).

Both newly eligible games, Flash Facts Add Subtract (1993) and Flash Facts
Drill (1994), were acquired through the public Archive item API, matched to
their exact source configurations and verified against provider size/SHA-1.
The production translator/writer preserved `rate=49716`; both packaged
workers reached their information/registration screens, reported 49716 Hz,
and kept their expected FLASH1/FLASH executables running without panic.
These are startup observations, not sustained gameplay or audible-device
quality checks. Game data and screenshots remain session-only.

On the Windows-hosted API 35 x86_64 emulator (Android Emulator 37.3.10.0,
SwiftShader, Vulkan disabled), synthetic packaged-worker tones reported
49716 Hz and measured approximately 436.56 Hz for the PC-speaker tone and
440.02 Hz for the OPL tone (420-460 Hz acceptance range). Five-second
packet-window throughput was approximately 50,154 and 50,276 samples/second,
within the existing 6% clock tolerance. Worklet simulation also resampled
49716 to 48000 with no underruns or pitch drift outside its tolerance.
These checks use emulators 8.5.3 with the existing audio/aspect patches;
they are not physical Retroid measurements or compilation-based benchmarks.

**eXoDOS startup/config audit:** Inspected all 7,666 primary `dosbox.conf`
files in the acquired metadata snapshot. Collection-root mounts and game
mounts without a subsequent `cd` now resolve the explicitly named executable
inside the selected archive, while preserving rejection of host paths,
traversal, different-game mounts and genuine ambiguity. Explicit executable
extensions remain authoritative. Validated batch commands can retain literal
DOS-name arguments, such as `run adentra`; absent helper programs are not
silently skipped.

The corpus identified common desktop-only SDL preferences, empty PCI
markers, native machine modes, CPU cycle steps, DOS memory flags, mixer
block sizes and Sound Blaster IRQs. These are now recognized conservatively;
native game settings are preserved, while Android-managed desktop
preferences are omitted. After the path fixes, expanding the setting
allow-list raised configurations reaching named-file lookup from 3,479 to
3,781. This audit used an empty game ZIP and is structural eligibility only,
not proof that those games import or run. Foreign MCB fault policies,
external MIDI/SoundFont/GUS assets, unsupported audio/network settings,
dynamic cores, disk images and missing helpers still need explicit handling.

For actual startup checks, four seeded random selections (`20261216`) from
existing cached game ZIPs at or below 2 MiB were combined with three recent
failures, yielding seven unique archives. Checksums matched the provider
metadata. The production JVM translator and bundle writer produced six
bundles; all six reached the following observed screens using the packaged
emulators 8.5.3 worker in Android WebView on the Windows-hosted API 35 x86_64
emulator (Android Emulator 37.3.10.0, SwiftShader, Vulkan disabled):

| Game | Observed startup |
|---|---|
| $100,000 Pyramid | EGA title screen and Return prompt |
| Advanced NetWars | Single/multiplayer selection |
| Adventure Math | Setup menu |
| Advantage Tennis | Language selection |
| Adentrator | Title/menu through batch `run adentra` |
| Cosmo's Cosmic Adventure | Episode-one Apogee/Cosmo intro |

These are startup observations, not sustained gameplay, audio validation or
physical-device verification. Adult Film Cameraman was not launched:
its batch requires `mousechk`, which is absent from the selected archive,
and now reports that actual missing dependency instead of the earlier
collection-root mount rejection. Synthetic regressions cover the supported
paths/settings and unsafe, absent or ambiguous alternatives. Downloaded
game data and diagnostic screenshots remain outside the repository.

**Aspect-corrected rendering/artwork:** A synthetic raw-frame reproduction
confirmed that the backend advertised hardware scaling for a software surface:
320x200 content occupied only 200 rows of a 320x240 framebuffer. A reproducible
backend patch now uses DOSBox's existing aspect-aware scaler. Packaged-worker
regressions cover every scanline at 320x200 and 640x480 with aspect on/off and
partial updates. On the Android x86_64 emulator, eXoDOS Cosmo's episode-one
intro fills its 320x240 frame with no stale lower strip, while its original
`aspect=true` and `normal2x` configuration remains intact. Alien Carnage's
existing non-eXoDOS install also reaches its intro at 320x200. Overlay layout
changes retain 4:3 geometry and unchanged paused framebuffer pixels. These are
emulator observations, not physical-device gameplay verification.

Online artwork loading now observes completed layouts and retries an I/O
failure once after two seconds. Cosmo's screenshot appeared before installation
with its image and title-mapping caches absent, then remained visible after
installation and offline All/Favorites/All filtering. The first eXoDOS artwork lookup
still needs the shared public title-mapping member; network latency, missing
art and provider failures can still leave placeholders.

**Audio timing:** A reproducibly patched js-dos mixer and latency-aware
worklet passed sample-clock checks and short real-game audio-buffer tests on
the Android x86_64 emulator and Retroid Pocket 6. The user reported that it
sounds "a lot better"; sustained gameplay and independent audible pitch and
tempo measurements remain unverified. See `BUILD.md` for measurements and
build provenance.

**Library/menu polish:** Compact navigation, selected filters, and Play/Manage
cards are implemented. The game menu can favorite/unfavorite and save a running
provider bundle to Local Installs without fetching it again, and shows install
state. The x86_64 emulator exercised native favoriting, persistence across
restart, Favorites filtering, controller-A unfavoriting, and saving the loaded
Captain Comic bundle after Wi-Fi/mobile data were disabled. A duplicate install
attempt with no active network left its catalogue row and bundle timestamp/size
unchanged. Pause and gamepad panels passed bounds, 48-pixel target, hit-testing,
and controller reachability checks at 960x540, 640x360, 480x270, and 360x640 CSS
viewports. Longer menus scroll; system bars/cutouts are padded. Focused Node
tests and JVM favorite/install/save-preservation tests pass. These are emulator
results, not physical Retroid UI verification.

1. **Research provider interfaces — complete.** Official js-dos docs, DOS.Zone
   public pages/robots rules, Internet Archive Search/Metadata APIs, and
   catalogue pages from ClassicReload, PlayDOSGames, and Classic DOS Games were
   checked. See `documentation/PROVIDER_COMPATIBILITY.md`.
2. **Inspect js-dos bundle/runtime source — complete.** js-dos 8.5.4 source at
   `f9ab5b3afc2f8bb748a8cd688d8d3603df270351` was inspected from an ignored
   research checkout. The `.jsdos` contract, in-memory editor launch, local
   runtime asset path, touch layers, and save hooks are recorded.
3. **Android library app with local js-dos WebView runtime — implemented and
   verified on x86_64 emulator.** The app has a local bundle library/import
   flow, SHA-256 deduplication, ZIP path/size validation, and an isolated
   WebView player shell. The pinned 8.5.4 runtime and emulator WASM build into
   app assets; external WebView requests are blocked. Focused JVM tests pass
   and a debug APK builds. Imported bundles can be removed with confirmation;
   removal leaves their separate save data intact.
4. **Launch a configured bundle — synthetic offline smoke test passed.** A
   temporary 372-byte `.jsdos` fixture imported, launched, and displayed its
   DOS program in the Android 15 x86_64 emulator with Wi-Fi and mobile data
   disabled. The library entry survived app restart. Pause/resume and the
   progress-save action were exercised; the save action reported success, but
   no changed DOS files were available to verify persistence across relaunch.
   This is runtime plumbing evidence, not commercial-game compatibility,
   audio, or performance evidence. The Retroid Pocket 6 accepted a fresh APK
   install, but its lock screen remained active, so no physical UI/gameplay
   result is claimed. Temporary fixture files were removed.
5. **Online providers — initial integrations.** Internet Archive's documented
   search API supports title/year search and browsing records marked for
   DOSBox; supported public ZIP releases can launch locally. RGB Classic Games (owner-authorized test)
   now feeds a home-screen launcher: `online.html` is parsed into cards with
   the site's screenshot and name, and each game's js-dos 6 player page is
   parsed for its archive, `dosbox.conf` and startup command, then launched in
   the local js-dos 8 player. A parser survey of the live site found 376
   games: 347 with a compatible js-dos page (14 using multi-line batch
   startups, unverified), 22 using the unsupported Boxedwine player, and 7
   missing or broken pages; unsupported games show a clear message with an
   "Open on site" option. On the Android 15 x86_64 emulator, Alien Carnage
   reached its title screen and Captain Comic its start menu, and Alien Force
   showed the Boxedwine message. Other games are parsed but not individually
   verified. Online sessions require internet and do not yet save progress;
   audio, gameplay and physical-device behavior remain unverified.
   Internet Archive acquisition is no longer limited to a rights allowlist.
   Restricted items and unsupported archive or startup shapes remain blocked.
   Public availability is not a license.
   The dedicated eXoDOS source indexes individual ZIPs from `exodos-full`
   and translates a restricted subset of per-game DOSBox configurations.
   The selected Alien Carnage release installed and relaunched offline in an
   x86_64 Android emulator, reaching the intro/title with rendering artifacts.
   The Cosmo release reached its original episode menu and episode-one intro
   through the provider in the Android emulator, using a narrowly validated
   DOS batch file. Its title screenshot loaded from the metadata archive.
   A synthetic DOS save survived an immediate stop/relaunch in the emulator;
   this does not verify physical-device behavior or audio.
   Changed DOS save persistence and Retroid gameplay remain unverified.
6. **Initial catalogue UI — implemented, broader discovery incomplete.** The
   home screen supports title search, paginated result cards, metadata and
   item-specific rights notices, and opening source pages. The local library
   has a responsive grid with neutral no-art placeholders, title search,
   alphabetical/import order, and random launch from the currently filtered
   local collection. Archive results support an optional exact-year filter.
   Genre filtering, licensed artwork, and integrated discovery across providers remain
   incomplete; popularity is not invented.
7. **Provider one-tap launch — partial.** Local bundles launch in the offline
   player. RGB Classic Games launcher cards use the local player with
   session-only archive bytes; verified Archive ZIPs use a separate cache.
   Save to device writes a local `.jsdos` and lists it under Installed for
   offline relaunch. DOS file saves are keyed by stable game id. Physical
   install/save rounds are not yet verified.
8. **Fallback touch controls — partial.** Bundle-defined js-dos controls remain
   available. An opt-in JSON-profiled virtual keyboard sends directional and
   action keys; an optional pointer mode maps the letterboxed game area to
   normalized mouse coordinates, supports click/drag, and turns a stationary
   long press into right click. Unit tests cover geometry, event balance, and
   long-press cancellation. The emulator loaded and toggled both modes with a
   synthetic bundle; actual mouse effects inside a game remain unverified.
   Keyboard/pointer mode choice now persists by local game ID; focused tests
   pass, and the emulator restored pointer mode after relaunching the same
   synthetic bundle. Generic Android gamepad buttons and axes have per-game
   key overrides. On the emulator, injected Start down/up reached the js-dos
   Enter key interface, and the mapping dialog restored an edited choice.
   Game-specific bindings, real hardware, paddle profiles and gameplay input
   remain unverified or incomplete. The revised debug APK was installed in
   place on the connected ARM64 Retroid; installed and local SHA-256 both
   equal `8a33523f1a138d65189d4c5c4d3b2b6d23861ebecf14696f08998f894ad52162`.
   The device was locked, so no physical gameplay was tested.
   Retroid SkyRoads startup was measured at the source's 3000 cycles/ms and
   an opt-in fixed 20000; higher-speed gameplay correctness remains unverified.
   The former Max override caused an apparent stall on that device and has
   been disabled; source configuration remains the default. A temporary
   inspection build on the Retroid displayed the legacy-Max warning, used
   3000 cycles and reached a level where injected controller input moved the
   ship. See COMPATIBILITY.md for measurements and limitations.
9. **Permitted downloads, storage policy, and offline launch — not started.**
10. **Favourites and recents — implemented for imported local games.**
    Favorite IDs and the 25 most recently launched game IDs persist separately
    from bundle bytes and saves. Additional providers remain outstanding.
11. **UI/performance validation and optional native comparison — in progress.**
    The emulator library layout, favorite toggle, recent filter, fallback
    keyboard/pointer modes, pause/resume, save-progress feedback, and returning
    to the library after gameplay were smoke-tested. No physical-device
    gameplay or performance measurements are available.
12. **Signed installable Dos4All APK — not started.** The current artifact is a
   debug APK; release signing and distribution checks remain future work.

Research and licensing details are in `documentation/PROVIDER_COMPATIBILITY.md`
and `LICENSING.md`. Previous ARM64/Retroid and x86_64 evidence belongs to the
legacy WhereQ-based smoke app only; it is not evidence for the new WebView app.
