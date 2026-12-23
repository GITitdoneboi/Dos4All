# Dos4All

Dos4All is one Android app for discovering and playing a library of existing
DOS games. It prefers complete `.jsdos` bundles and reuses their startup
configuration and touch definitions in a locally packaged js-dos WebView
runtime. Catalogue providers remain separate from the emulator backend;
provider-hosted games can remain link-only when no supported acquisition API
or redistribution permission is established.

## Current state

Provider interfaces, licensing boundaries, `.jsdos` layout, js-dos Player API,
touch controls, and save hooks have been researched and recorded in
[the compatibility matrix](PROVIDER_COMPATIBILITY.md). The
Android app now imports and indexes complete local `.jsdos` ZIP bundles and
builds with the pinned js-dos 8.5.4 WebView runtime packaged locally.
Use **Browse Online** for provider catalogues and **Local Installs** for
downloaded games and imported bundles. Local launches do not fetch provider
metadata. The library's **Settings** menu contains default gamepad mappings and
MIDI sound options. General MIDI uses the bundled GPL-2.0 TimGM6mb SoundFont by
default; Settings selects an optional user-supplied default SF2 or a full MT-32
control and PCM ROM pair. Game-specific SoundFont selections take priority.
Imported bundles with an explicit FluidSynth device and embedded SF2 can use
that bank without overriding their configuration. Local cards
keep **Play** prominent; **Manage** contains favorites and removal (which keeps
saves). The pause menu also offers **Add/Remove favorite** and **Save to library**,
shows the current offline-install state, and saves an online game's already-loaded
bundle without downloading it again. One compact panel contains progress,
library actions and CPU speed. Its **Settings** entry contains gamepad mappings,
this-game/default MIDI SoundFonts and MT-32 ROM options. MIDI changes take effect
on the next game launch; they do not change a game's requested audio device.
**Close game** returns to the library and the player shutdown path attempts
to persist pending DOS-file changes before stopping js-dos. The save and
shutdown steps use bounded waits; failures are reported by the app and do
not keep the catalogue hidden. The pause-menu button briefly shows
**Closing…** while the close request is handed to Android. Its transient
state is reset before each new game starts, so a previous session cannot
leave the next game's close button disabled. This does not save the
emulator's running state.
Touch reveals a full-width number/function-key strip and an aligned Y/N/A-G
column with matching spacing and squarer key corners, reserving game-display
space for both. **Controls** and the emulator keyboard
icon use the same six-row keyboard without overlapping control layers.
In menus, D-pad/stick up/down moves focus, left/right changes a selected value,
A confirms and B returns; touch and keyboard navigation remain available.
Online game launch dialogs initially focus **Play**; B activates the focused
dialog action. Per-game SoundFont settings are also available in library
management, not launch dialogs.
eXoDOS single-track MODE1 CUE/ISO CD mounts retain their image-backed startup.
Image paths, directory extents and startup batches are validated; unsupported
disc layouts report an error rather than silently changing launch commands.
The experimental Munt MT-32 backend uses a user-supplied matching ROM pair;
no ROMs are included. Unsupported MT-32 options are reported instead of
silently changed. Selection checks complete-ROM identity, the chosen control/PCM
type and matching model family before replacing existing ROMs. MT-32 requires
its 512 KiB PCM ROM; CM-32L requires its 1 MiB PCM ROM. Mixing these families
shows a warning with the required correction under **Settings > MT-32 ROMs**.
Previously selected files are checked again for MT-32 launches. Startup failures
replace the loading screen with an error and a route to Settings or Close game,
without silently switching audio devices. Real ROM audio and device performance
have not yet been verified.
Selected ROMs are also staged privately for games that choose MT-32 from their
own sound menu after starting in General MIDI mode. Switching to MT-32 uses
those ROMs, not the inactive app-managed SF2 setting; arbitrary MT-32 parameters
remain unsupported. Explicit AdLib-fallback sessions do not stage MIDI assets.
For eXoDOS configurations selecting MT-32 without a selected ROM pair, or requesting an unavailable SF2,
an explicit **Use AdLib**
warning selects an AdLib (OPL2) fallback and disables MIDI, retaining Sound Blaster
and speaker audio. Select AdLib in the game's own setup where supported;
MIDI-only music is unavailable. This fallback is not MT-32 emulation and does
not include proprietary ROMs, reproduce the requested bank, or convert MIDI music.
Saved fallback games
retain that choice without reactivating a previously selected SoundFont.
Unused MT-32 ROM settings do not block other MIDI devices.
The bundled or explicitly selected SF2 is used for compatible General MIDI
configurations instead of requesting the fallback. TimGM6mb is not an exact
Sound Canvas substitute. See `soundfonts/TimGM6mb-NOTICE.txt` in the APK for
attribution and source.
Directory-backed eXoDOS CD mounts are supported when their safe path stays inside
the selected game's archive and the directory exists.
Directory-backed eXoDOS floppy drives A: and B: are also supported when the
referenced directory is present in that archive. Internet Archive releases can
use a separately published, public, checksum-verified ZIP as drive D:; its source
is shown before launch and the installed copy retains both drives offline.
Validated eXoDOS batches retain literal executable switches and standalone
positional arguments (`%1` through `%9`) for COM/EXE commands. Environment
expansion, chaining and nested batches remain unsupported.
Episode-menu branches, including ElfLand's, track reachable working directories
without rewriting their batches. Missing programs, ambiguous branch targets and
excessively complex directory control flow are rejected. The original menu's
own failed relative-directory changes retain normal DOS behavior.
Bard's Tale II's eXoDOS startup requests a floppy from the separate `bardtal1`
directory; this extra-drive dependency remains unsupported and is not silently
removed.
Boolean-gated optional-save menus, including Lord of the Rings Vol. 2, are
validated without removing their startup commands. Conditional variables must
be initialized to literal TRUE/FALSE values on every path; arbitrary environment
expansion remains unsupported. Transferring saves from another game still
requires those files in the original script's expected location.
DOS batch file redirection is supported across eXoDOS games, including Elvira's
`>tmp.txt` launch commands, append/input redirection and `NUL` output. Original
scripts are preserved; unsafe paths, missing input files, unsupported shell
operators and executable-file generation remain explicit errors.
Directory-display commands (`CD`/`CHDIR`) no longer consume the startup program
slot, fixing Word Rescue's rejected `call run` sequence. Literal directory
changes share normalization across autoexec and batch validation.
Selected tabs/filters and keyboard/controller focus have distinct highlights.
**History**, above the catalogue controls, lists the 10 most recently launched
distinct games, newest first. Local, installed and online provider launches
retain their titles across app restarts; replaying a title moves it to the top.
RGB Classic Games and eXoDOS default to a stable shuffled tile order, with
title sorting available. Results grow in batches of 100 as you scroll; the
first 100 screenshots are prefetched and later artwork loads near the viewport.
The **eXoDOS** source browses the public `exodos-full` item as individual
game ZIPs, with title search. It downloads the shared
configuration index and only the selected game, not the full collection.
Title screenshots are looked up in the public eXoDOS metadata archive when
an unambiguous match exists. A cached public ZIP member listing selects the
actual JPG, PNG or GIF screenshot rather than guessing its filename. Online
browsing does not require installing a game; missing artwork shows a placeholder.
DOS catalogue list rows remain text-only. Visible and near-visible rows quietly
prefetch artwork in the background, so opening a game's details does not have to
start the first artwork request. Artwork windows show a small loading spinner/status
while artwork is queued or fetched, then clear it on success or show an
unavailable/retry state when no image is returned. Some games
require unsupported configurations, multiple drives or scripts and are
reported as unsupported rather than converted silently.
Public availability is not a license.
Games over 512 MiB display a **Continue / Cancel** warning rather than a
download-size rejection, including local imports. Known sizes warn before the
download; unknown or understated sizes warn when the transfer crosses the
threshold. Provider restrictions, checksums, available storage, unsafe-path
checks and the 2 GiB expanded-data safety limit still apply. Session staging
and supported disc inspection use that same expanded-data limit.
Internet Archive browse defaults to the Software Library: MS-DOS Games collection,
in a seeded random page-and-tile order. Enter another collection identifier or
`archive.org/details/` URL, or clear the field for all software collections.
The **Year filter** button is visible on every online catalogue and
opens labeled minimum/maximum sliders in a scrollable dialog. Applying a range
filters the current Archive or eXoDOS catalogue. For RGB, it switches to Archive
because RGB does not supply release years. eXoDOS uses explicit, unambiguous
release years in provider archive names, including publisher suffixes; unknown
or ambiguous years remain visible without a range and are excluded with a range.
Archive uses its year metadata; undated items are excluded when a
range is selected. An optional exact-year field overrides the sliders and
accepts years outside their range. RGB's index does not supply release years.
Archive's random order shuffles identifier-sorted pages and the entries within
each page rather than using its unstable server-side random sort. It is not a
uniform shuffle across all entries. A detected catalogue change requires
restarting the search.
Items marked as access-restricted in Archive's search index are excluded.
File-level restrictions are checked when the item is opened for play or download.
Nested Archive games start in their executable's directory so relative music
and data files are found. Old installs using Dos4All's exact generated startup
are repaired on their next launch, without changing custom configs or saves.
Local Installs tiles persist provider artwork while its cache freshness allows,
and older installs fetch missing artwork when available. Imported bundles show
an honest placeholder. Artwork is separate from DOS saves.
Local bundle launches bypass js-dos's persistent URL cache so a reused session
URL cannot start an earlier game. Existing installs and saves are retained.
Provider bundles now include parent directories required by the runtime's ZIP
extractor. Re-save an older affected install if nested files fail to extract.
Title, newest, and year sorts, title/year search, paginated screenshot cards,
and source-page links are implemented. Screenshots come from public item file
metadata, with a neutral fallback when unavailable. Public DOSBox ZIP items
with a supported startup command can be cached and launched in the local
player. Several usable ZIPs are a choice. Restricted or unsupported
items are rejected explicitly. Public availability is not a license; the user
audits rights. Select the source
on the home screen. The home screen also shows a "Play online" launcher
built from RGB Classic Games' online catalog (owner-authorized test), with
each game's site screenshot and name. Tapping a card reads that game's js-dos
player page, fetches the published archive for the current session, and starts
it in the local player using the page's startup settings, without the site
interface. Games using the site's Windows (Boxedwine) player or without a
compatible js-dos page show a clear unsupported message. Online play requires
internet. DOS save files stay on the device; emulator save states are not provided.
The local collection also has favorites, recent
games, title search, sorting, and random play. Real-game validation remains in
progress. A synthetic bundle has been imported and launched offline in the
x86_64 Android emulator; pause/resume, save-progress feedback, and optional
fallback keyboard/pointer modes were also smoke-tested. Direct-touch geometry
and gestures have focused automated tests, but their effect in a game and save
persistence with changed files remain unverified. A keyboard/pointer mode
choice is saved per local game; automated persistence tests pass, and the
emulator restored pointer mode after relaunching the same synthetic bundle.
When **Mouse** mode is enabled, either analog stick moves the DOS mouse, LB
holds the left button and RB holds the right button for clicking or dragging.
Both shoulder buttons work at the same time; they no longer send their normal
Q/E keyboard mappings in Mouse mode. Turning Mouse off restores the saved
keyboard mappings. Touchscreen pointer input remains available alongside the
controller, with its own Click: Left/Right selector.
In Pointer mode, touchscreen taps and drags default to **left-click**.
The **Click: Left / Right** toolbar control switches them to right-click and
back. Left-click mode still supports long-press right click;
physical mouse and controller button assignments are unchanged.
Through the launcher, Alien Carnage reached its title screen and Captain Comic
its start menu in the local player on the Android emulator;
an injected controller Start press and release reached the js-dos keyboard API.
Gamepad bindings can be changed per game, but the defaults are generic and
physical gameplay and game-specific bindings remain unverified.
The eXoDOS Alien Carnage release was installed and relaunched offline in the
Android emulator; its intro and title screen appeared with visible rendering
artifacts. Changed game-file persistence for this release and physical-device
gameplay remain unverified.
See [PROGRESS.md](../PROGRESS.md) for verified milestones and
[ARCHITECTURE.md](../ARCHITECTURE.md) for component boundaries.

The prior per-game generator and Windows GUI commits remain in Git history, but
those artifacts are removed from the active product tree. The preserved
WhereQ-DOSBox source is an optional native reference backend, not Dos4All's
current player. Alien Carnage is not a redistributable fixture under its posted
license. See [LICENSING.md](../LICENSING.md).

## Repository map

| Path | Purpose |
|---|---|
| `android-app/` | Dos4All Android library application and local bundle player |
| `emulator/jsdos/` | js-dos runtime pin and integration |
| `emulator/native/` | Optional native backend investigation |
| `providers/` | Local, Internet Archive, and future provider adapters |
| `library/`, `metadata/`, `downloads/` | Library records, provenance, bundle cache |
| `control-profiles/` | Reusable touch/controller behavior |
| `tests/` | Licensed fixtures and automated tests |
| `documentation/` | Provider, compatibility, and verification evidence |
| `upstream/whereq-dosbox/` | Optional native reference baseline; do not modify |
| `android-runtime/template/` | Optional native integration reference, not used by Dos4All |

## Optional native reference build

The verified WhereQ-DOSBox native baseline can still be reproduced on Windows
with Microsoft OpenJDK 21 and the pinned Android SDK components:

```powershell
.\build-tools\Bootstrap-AndroidSdk.ps1 -AcceptLicenses
.\build-tools\Build-Upstream.ps1 -Abis arm64-v8a,x86_64 -PackageApk
```

This builds the optional native reference application, not the Dos4All library
app. See [BUILD.md](../BUILD.md) and
[COMPATIBILITY.md](../COMPATIBILITY.md) for the evidence boundary.
