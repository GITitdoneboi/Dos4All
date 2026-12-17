# Dos4All provider and runtime compatibility

Research checked 2026-12-14. “Not found” means no supported public interface
was found in the cited documentation/pages; it is not a claim that none exists.
No catalogue pages were crawled or game assets committed. The published Alien
Carnage ZIP was downloaded for the owner's requested local-player test.

## Catalogue providers

| Provider | Discovery and metadata | Art and genres | Bundle/launch/download surface | Restriction and Dos4All decision |
|---|---|---|---|---|
| DOS.Zone | Public catalogue and hosted player. Official js-dos documentation describes DOS.Zone as the default player/community bundle repository; publication requests go through the listed community channels. No public catalogue API was documented in the checked material. | Game pages and site presentation may include metadata/art; no supported art API verified. The reviewed public pages advertise mobile/offline play but do not document a reusable feed schema. | Official js-dos bundle examples exist; no supported bulk catalogue/download API was found. Site robots disallows `/rep/`, `/app/`, `/studio/`, and `/player/`; do not crawl those paths or work around access limits. | Start as a link-out only. Do not treat free hosted play or an example bundle as permission to redistribute its game content. Revisit only with a documented API or permission. |
| Internet Archive (softwarelibrary_msdos_games) | Official Advanced Search endpoint supports query/field selection; `collection:softwarelibrary_msdos_games` returned 8,945 records in the checked response. Search fields include identifier, title, year, creator, description, and mediatype; values vary by item. Official Metadata API returns item metadata, files, sizes, formats, and checksums. | No consistent genre or screenshot field was established. Item files may include thumbnails, but file presence does not grant artwork rights. No reliable popularity metric was returned in the checked query. | Metadata includes item file inventory; Archive documentation directs clients to `/download/{identifier}/{filename}` rather than constructing data-node URLs. Files may be ZIP or other formats; `.jsdos` presence and startup compatibility must be checked per item. | Documented read APIs are used for browse and acquisition. Public downloadability is not a license. The user audits rights. Restricted items stay blocked. Public DOSBox ZIPs require checksums and supported startup commands; large downloads require approval. If several usable ZIPs exist, the user chooses one. |
| eXoDOS (Internet Archive `exodos-full`) | The public item file index supplies individual root game ZIP names, sizes and SHA-1 hashes. Title search and 100-item pages use that index. | Public `XODOSMetadata.zip` members supply LaunchBox mappings and title screenshots; ambiguous or missing matches use a placeholder. Cache directives are respected. | Download the shared `!DOSmetadata.zip` and the selected game ZIP. Supported configurations may call a strictly validated DOS batch menu; Windows launcher scripts are never executed. Artwork uses individual ZIP members rather than the complete metadata archive. | Restricted or missing metadata, oversized files, ambiguous matches and unsupported configurations are rejected. The user audits rights; public availability does not establish a license. An installed copy can be launched offline. |
| ClassicReload | Public game and category pages expose title, platform, year, publisher, developer, and descriptions. No supported public catalogue API was found in the checked pages. | Oregon Trail page includes a screenshot and Action category; genre/art remain page-specific. No general art API or reuse permission was found. | Page links to an external player; the reviewed Oregon Trail page does not offer a game archive download. No supported bundle API was found. | Link out only unless a documented integration and applicable rights are confirmed. “Free in browser” is not a redistribution license. |
| PlayDOSGames | Public pages include title, publisher/developer, release year, category, language, and a displayed license label (for example Shareware). No supported public catalogue API was found in the checked pages. | Multiple screenshots and category links are displayed; no general API or reuse grant was found. | The Garamond page exposes an online player and a ZIP download link. The page labels the game Shareware; a download link alone does not authorize caching/repackaging. | Treat as link-out only by default. Offline acquisition requires item-level permission covering the intended use; website terms/API were not verified in this research. |
| Classic DOS Games / RGB Classic Games | Public game pages provide platform, release/version history, developer/publisher, and availability notes. The homepage says its downloads are shareware, freeware, or public domain, but no supported public catalogue API was found. | Some pages include screenshots and genres; no reusable art API was found. | Game pages expose version-specific ZIP files and some online-player links. No `.jsdos` export/API was documented. | Check the exact release license. “Abandonware” is not a license. Alien Carnage’s page calls it freeware, but its linked license permits playing the released game and expressly forbids using its materials in other projects. |
| Local files | User-selected `.jsdos` or ZIP; metadata comes from bundle configuration or optional user-entered details. | Use bundle art only when included and authorized, otherwise a neutral placeholder. | Local import requires no provider acquisition. A js-dos v7+ bundle is a ZIP containing required `.jsdos/dosbox.conf`, optional `.jsdos/jsdos.json`, and game files; pass complete bytes to `DosProps.editor.open(Uint8Array)` without game-specific config translation. | User controls the source and rights. Validate file structure and report incompatible configurations; never silently fetch missing game files. |

### Product implications

- Internet Archive metadata can reference one additional ZIP as drive D: via
  `dosbox_drive_d=identifier/file.zip`. Its item and file must be public, unique
  and SHA-1 verified, and its source is shown before launch. The game archive
  and helper archive are validated separately and combined under a reserved,
  collision-checked directory; offline installs retain both. Startup on D:
  executes with C: still current. Other drive letters, complex references,
  missing programs, protected archives and multi-image setups remain explicit
  errors. A physical extra disk or unavailable companion is never invented.
- eXoDOS directory-backed A:/B: floppy mounts are accepted only for existing
  directories inside the selected game archive. A mount requiring a different
  game's directory, such as Bard's Tale II's Bard's Tale I transfer disk,
  remains unsupported; the app does not import another game's saves.
  Headless packaged-worker tests used verified original archives and production
  staging: Biri Quest and Jack of Hartz reached their title screens using D:,
  and Bard's Tale I reached its character screen with A:. These are brief
  desktop-worker observations, not proof of sustained or physical gameplay.
- eXoDOS startup accepts `mount c .\eXoDOS\` and a matching
  `mount c .\eXoDOS\<game>` with or without a trailing slash. The generated
  mount stays inside the isolated bundle. Resolve only the configured program
  in the configured directory or the matching mounted-game layout; do not
  search the archive for an arbitrary executable. An explicit `.exe`, `.com`
  or `.bat` extension is authoritative; a bare startup name must be unique.
  `CALL` may name those executable types. Inside a validated batch, bare
  executable helpers follow the pinned DOS shell's current-directory
  `.COM`, `.EXE`, `.BAT` search order; provided `.COM` and `.EXE` files
  are not ambiguous. Nested batches remain unsupported. Batch executables may
  have literal DOS-name arguments. Shared command parsing accepts DOS input,
  output and append redirection (`<`, `>`, `>>`), including compact forms such
  as `/s>tmp.txt`, relative/rooted bundle paths and `NUL`/`CON` devices.
  The original batch retains the redirection; it is not stripped at runtime.
  Input must exist in the archive or have been created by redirection on every
  incoming path. Output directories must exist. Command chaining, pipes,
  numbered streams, quoted redirection filenames, executable generation,
  environment-expanded filenames, traversal and missing helpers remain
  explicit errors. These checks are provider-wide, not title exceptions.
- Validated batches may retain `CONFIG -set "tandy=on"`, `off` or `auto`,
  including the explicit `CONFIG.COM` form and mixed-case native values.
  The native builtin executes inside the original branch; the importer does
  not hoist it into static configuration. A locally shadowed CONFIG command,
  other CONFIG properties/options, and settings-only batches are rejected.
  Literal `EXIT` is accepted only as the final nonempty batch command;
  `EXIT /b` is not supported.
- A missing argument-free `mousechk` or `mousechk.com` immediately followed
  by `if errorlevel 1 goto <label>` may use the original packaged
  `Z:\MOUSECHK.COM`. It checks the INT 33h vector and documented reset/status
  response, returning DOS status 0 for an installed mouse driver or 1 for
  absence. It does not install a driver or skip the guard. Local game helpers
  keep precedence. The unavailable original utility's other options or
  semantics are not claimed. Literal batch `CD` follows archive directories;
  a nonexistent directory leaves the working directory unchanged, as in DOS.
  Bounded control-flow analysis follows directory-changing menu branches and
  literal TRUE/FALSE variables initialized on every incoming path.
  Bare `CD`/`CHDIR` displays the current directory and is not an executable.
  It does not consume the configured startup slot before `CALL`; directory
  arguments use the same command recognizer in autoexec and batch validation.
  Literal directory paths normalize `.`/`..`, rooted paths and compact
  `CD\directory` syntax inside the virtual bundle.
  The cached Adult Film Cameraman startup was verified without changing its
  batch, but gameplay was not tested. See the [INT 33h interface reference](https://www.ctyme.com/intr/rb-5956.htm).
- Shared redirection/directory regressions were checked against six original
  cached menus: Tolkien II, Police Quest II, Highway Patrol II, Elvira I,
  ElfLand and Word Rescue. All six pass batch validation. Word Rescue's
  original config also translates with its original menu and a synthetic
  archive path inventory; no game executables were run by this audit.
  A separate headless run of the packaged native DOSBox worker verified
  synthetic COM stdout, append, stdin, `NUL`, quoted literal `>` and bare
  directory commands. These are importer/runtime checks, not physical-device
  gameplay evidence. Fourteen of the 7,666 primary configs in the metadata
  snapshot contain bare directory-display commands; this is exposure, not
  fourteen confirmed playable games.
- A later first-blocker scan covered all 7,666 primary configs in the same
  snapshot with compatibility and built-in-audio approvals simulated and an
  empty archive: 5,375 reached executable lookup, versus 4,449 before this
  compatibility pass. This does not verify game archives, menu scripts, or
  playable games. Six real SHA-1-verified archives were then passed through
  the production translator and session bundle staging. 007: Licence to Kill,
  1st Chess Tutor, High Stakes, Word Rescue and Elvira reached the packaged
  headless DOS worker. Actual title/intro frames appeared for all five after
  selecting the applicable menu options. The worker did not report panics in
  those brief runs; sustained gameplay, audio, Android WebView and physical
  device behavior remain unverified. 1830 still fails batch validation and was
  not launched. Multi-disc mounts, other unsupported startup commands, missing
  hardware and settings can still block games; none are silently bypassed.
- Additional eXoDOS settings preserve native CGA/EGA/Tandy/PCjr and supported
  SVGA modes, CPU cycle-step values, `keyboardlayout=none`, XMS/EMS/UMB booleans and Sound Blaster
  IRQs. Native Sound Blaster types, I/O bases, DMA channels, mixer enable
  and OPL modes/engines are preserved, including explicit sound disable.
  `386_prefetch` works with the normal/auto core, not simple; unregistered
  `486_prefetch` and unsupported `oplemu=nuked` remain rejected rather than
  falling back unless the user approves compatibility mode: Nuked OPL uses
  the classic default OPL implementation, and `core=dynamic` uses the normal
  interpreter. Approved Staging Voodoo multithreading, automatic joystick
  calibration and recognized FluidSynth gain are omitted; the user is warned
  that performance, graphics, controls and audio may differ. The Staging
  `[fluidsynth] soundfont` is mapped to the selected local SoundFont, or
  explicit approval is required to disable MIDI and use AdLib instead. No
  SoundFont is silently supplied. Mixer and OPL sample rates retain the native values 8000, 11025,
  16000, 22050, 32000, 44100, 48000 and 49716; 49716 is not replaced with
  44100 or 48000. The packaged js-dos mixer uses fixed 2048-frame blocks:
  only a matching `mixer.blocksize=2048` is accepted, not unused desktop
  device block sizes. Recognized desktop SDL resolution, renderer,
  Native GUS enable, sample rate, base, IRQ, DMA and `ultradir` settings are
  preserved where the value is in the pinned core allow-list. Patch files at
  `ultradir` are not inferred or bundled; missing GUS patches remain a real
  game limitation. Safe batch `SET`, `REM`, `IF EXIST/NOT EXIST GOTO`, `COPY`,
  `CALL`, `CONFIG` and existing mouse/helper branches are retained when their
  targets and arguments pass validation. Unknown batch executables and
  shell/environment expansion remain rejected.
  Direct isolated-emulator startup evidence: checksum-verified Ishar 1
  reached the real "Ishar 1" title frame. The same harness reached a real
  frame for checksum-verified Acid Warp with `gus=true`; GUS patch audio was
  not claimed. Ishar remains unclaimed for sustained gameplay, audio or
  compatibility with every Staging-only setting. These observations use the
  isolated emulator, not the physical Retroid. The direct harness used
  manually staged compatibility configs, not the app's end-to-end eXoDOS
  provider translation; therefore they do not prove provider approval UI or
  MCB/VMEM/monochrome end-to-end behavior.
  fullscreen, input-lock/scancode and priority preferences are omitted:
  Android/js-dos manages those desktop concerns. Empty `[pci]` markers
  require no translation; actual Voodoo settings are still rejected.
  Startup `echo off`, `echo.` and `cls` are accepted before the program.
- A structural audit inspected all 7,666 primary configs in the acquired
  metadata snapshot. The latest native Sound Blaster/prefetch checks increased
  configs reaching named executable lookup from 3,783 to 3,816, without
  regressing previously eligible profiles. Hypothetical selected-bank mode
  reached the same count: mixed ECE SoundFont/MT-32 settings still face
  additional importer limitations; choosing a bank alone does not unblock them.
  This used an empty game archive: it measures config eligibility, not
  successful imports or game compatibility. Remaining blockers include
  foreign `mcb_fault_strategy`, external MIDI/SoundFont/GUS requirements,
  unsupported audio settings, dynamic CPU cores, network startup, disk
  images and unavailable helpers. Actual sampled startup observations are
  recorded in `PROGRESS.md`.
- `dosbox.mcb_fault_strategy=deny` may be replaced with the classic core's
  existing checks only after the user approves a warning. A saved game retains
  that choice in its generated configuration; the provider's original
  configuration is not changed. The warning explains that behavior differs
  and crashes are possible. Other MCB policies remain unsupported.
  [DOSBox Staging 0.81.1](https://raw.githubusercontent.com/dosbox-staging/dosbox-staging/v0.81.1/src/dos/dos_memory.cpp)
  triages conventional and upper-memory MCB corruption according to this
  policy. The pinned DOSBox has different fixed checks: for example,
  its upper-memory process cleanup stops on a non-middle block, whereas
  Staging validates the block and exits under `deny`. Its coalescing
  validation also occurs at different points. Dropping the setting would
  not implement the requested policy; no repair/report/allow behavior is
  invented or silently substituted. Other unsupported settings remain errors:
  `dosbox.vmemsize=auto` may be replaced with the pinned backend's classic
  fixed video-memory behavior only after explicit approval. This is not
  a claim that the Staging video-memory value is reproduced. Numeric and
  unknown `vmemsize` values remain unsupported. Ishar 1 still requires
  real compatibility evidence beyond this setting; it is not claimed playable.
  `render.monochrome_palette=white|amber|green|gray|grey` is preserved in the
  provider source and translated with an explicit generated comment. It is not
  silently mapped to a classic-core setting; Hercules F11 hue control remains
  the backend-supported mechanism where available. For `green`, this is a
  warned compatibility approximation, not evidence of a pixel-identical
  DOSBox-Staging palette. Unknown values and the
  misspelled `monochrome_pallet` key remain unsupported.

  **Recorded 7,666-config structural coverage:** The acquired snapshot
  audit reached named-file lookup for 3,783 configurations. Leading first
  blockers were external Fluid/SoundFont requirements (740 configurations,
  1,492 source occurrences), Staging MCB `deny` (700 first blockers, 705
  occurrences), MT-32 (655 first blockers, 694 occurrences), and GUS in later
  ranked audits (357/369 source occurrences depending on profile mode). These
  counts overlap and are not working-game counts. The audit used empty game
  archives and structural lookup only. `vmemsize=auto` appeared in 697 of the
  700 MCB profiles and numeric values `8` and `1` appeared in the remaining
  profiles. Real gameplay remains unverified except for separately recorded
  emulator startup observations.
  A later live public metadata scan found 7,745 primary `dosbox.conf`
  entries. It also confirmed 660 GUS-enabled configurations. Named-file lookup
  is not remeasured for this 7,745-entry live sample, so it must not be
  substituted for the recorded 3,783/7,666 structural count.
- The classic worker includes optional offline FluidSynth 2.6.4 synthesis.
  Open the game's **SoundFont settings**, explicitly choose a local SF2
  (maximum 128 MiB), and configure the DOS game's own setup for General MIDI
  where required. Selection alone does not convert FM-only music to MIDI.
  The selected name is shown per game; **Remove / use default** restores its
  original audio configuration. Banks are stored separately from saves and
  download cache and staged only into temporary launch bundles.
  Source `fluid.soundfont`, `[fluid] soundfont` and SF2 `midiconfig` requests
  require that explicit choice, with an actionable error when absent.
  Unknown synth settings remain errors. No bank or ROM is bundled.
  A different bank is an explicit override, not an exact SoundCanvas match
  or a promise of complete Roland GS compatibility. TimGM6mb was used only
  as a separately named GPL-2 test fixture, never a silent substitution.
  MT-32 devices and ROM settings remain unsupported: SF2 is not MT-32 emulation.
  Real Doom General MIDI produced nonzero PCM in the packaged Android
  emulator WebView; physical-device synthesis remains unverified.
- eXoDOS CPU cycles accept `auto`, bare `max`, or a fixed value from 1 to
  100000. `max` retains DOSBox's adaptive maximum-cycle mode; it is not
  silently converted to `auto` or a fixed speed.
- The eXoDOS file index is cached on disk for 24 hours and reused across
  app restarts, including offline browsing while fresh. **Refresh index**
  bypasses both memory and disk copies. Only validated metadata (at most
  16 MiB) replaces the cache; a failed refresh leaves the previous copy
  intact and reports the error. Invalid cache data requests an explicit
  refresh. This cache is separate from downloaded bundles and game saves.
- The eXoDOS configuration archive is limited to 32 MiB, each selected game
  archive to 64 MiB, and each extracted configuration to 64 KiB. Multiple
  DOSBox configurations, other drives, unsupported settings, unsupported
  scripts and ambiguous executables require a different import path. Configuration and
  selected game downloads are checksum-verified. On an Android x86_64
  emulator, the Alien Carnage release installed and reached its intro/title
  offline, with visible rendering artifacts; changed DOS saves and physical
  gameplay were not verified.
- Internet Archive browse defaults to `softwarelibrary_msdos_games`, sorted by
  download count. A different collection identifier or `archive.org/details/`
  URL changes scope; an empty field searches all software collections. Search
  excludes indexed item-level access restrictions before pagination. File-level
  restrictions or changes not represented in the index are checked when an
  item is opened and cannot reliably be hidden in advance. Title, newest, and
  year sorts are also available. Cards use
  public screenshot-named files from item metadata when available, otherwise
  a neutral fallback; thumbnails are cached separately from game data.
  Records can also be inspected for local play.
  Generated startup changes into a nested executable's directory before
  running it. SPIN 1.33 beta's README requires this for MOD/S3M music discovery;
  its original modules are preserved. An isolated x86_64 emulator comparison
  produced module-dependent audio after this correction. Retroid playback
  after this change has not been verified.
  Local Installs backfills and persists provider artwork with the installed
  game while cache freshness permits. Expired or non-cacheable art falls back
  offline; imported bundles currently display a placeholder.
  Acquisition is not limited to a curated rights allowlist. A public item can
  be cached when it is DOSBox software, has a chosen public ZIP at or under
  64 MiB, has an Archive SHA-1, and has a supported startup command. Several
  usable ZIPs are a choice, not a failure. Extra drives, other emulators,
  restricted items, and unsafe startup commands are rejected. Public
  availability is not recorded as permission. Archive sessions require
  internet for metadata checks. Installed copies can launch later offline.
- The user identified RGB Classic Games as their site and requested a test.
  Its published online catalog opens in a separate online WebView. The Alien
  Carnage action fetches the published ZIP for a session and uses the supplied
  startup settings in the locally packaged player. Save to device keeps a
  local `.jsdos` for the Local Installs tab. DOS file changes are stored by
  stable game id and are not deleted with the installed copy. Emulator save
  states are not provided, and physical save/reload is not yet verified.
- Keep DOS.Zone, ClassicReload, and PlayDOSGames as
  link-only providers until their supported API, integration terms, and content
  rights are established. Do not replace missing APIs with scraping.
- Normalize only fields actually supplied. Keep source records and alternate
  releases distinct; use a content digest for binary deduplication where allowed.
- “Popular” requires a provider-supplied count/rank. None was verified for the
  reviewed interfaces, so the app must not fabricate a popularity row.
- `js-dos` is an emulator/player backend, not a game catalogue provider.

## js-dos runtime and bundle interface

| Capability | Verified behavior | Dos4All consequence |
|---|---|---|
| Bundle format | v7+ `.jsdos` is a ZIP. `.jsdos/dosbox.conf` is required; `.jsdos/jsdos.json` is optional and may hold control-layer config. | Accept complete bundles first; explicitly reject missing config or unsupported external disk dependencies. |
| In-memory launch | v8.5.4 `DosProps.editor.open(Uint8Array)` validates a nonempty ZIP, reads bundle config, and stores the original bytes; `editor.start()` boots it. | Local files and authorized downloads can launch without URL conversion or application-specific rewrapping. |
| Runtime assets | Player option `pathPrefix` selects emulator deployment files; the documented default points to `https://v8.js-dos.com/latest/emulators/`. | Package a version-pinned runtime locally and configure a local path prefix; verify offline launch with network disabled. |
| Controls | js-dos v7 bundles support layers and virtual Key, Keyboard, Switch, ScreenMove, PointerButton, and NippleActivator controls. v8 documents compatibility with v7 controls. | Preserve existing bundle control definitions; use app-level fallback controls only when bundle controls are absent or unusable. |
| Persistence | v8 offers `fsChanges` pull/push/delete hooks and OPFS defaults. Saves are filesystem changes; DOSBox-X has optional quick save-state controls. | Store each game's filesystem save data separately from downloaded bundle cache. Do not promise universal CPU/RAM save states. |
| Mobile maturity | js-dos overview marks v8 mobile support WIP and v7 production; the mobile page says v8 supports v7 mobile configs. | Prototype and physically test on the Retroid before selecting the production version/backend. |
| License | js-dos 8.5.4 `package.json` declares GPL-2.0; its `emulators` dependency is 8.5.3 and the emulator repository is GPL-2.0. | Pin exact sources, preserve notices, provide corresponding source/offer as required, and assess whole-app distribution obligations before release. |

## Primary sources

- [js-dos overview](https://js-dos.com/overview.html)
- [js-dos Player API](https://js-dos.com/player-api.html)
- [js-dos bundle format](https://js-dos.com/jsdos-bundle.html)
- [js-dos mobile support](https://js-dos.com/mobile-support.html) and [v7 controls](https://js-dos.com/mobile-support-v7.html)
- [js-dos save/load](https://js-dos.com/save-load-game-progress.html)
- [js-dos 8.xx source](https://github.com/caiiiycuk/js-dos/tree/8.xx), inspected at `f9ab5b3afc2f8bb748a8cd688d8d3603df270351`; [package metadata](https://raw.githubusercontent.com/caiiiycuk/js-dos/8.xx/package.json)
- [emulators source and license](https://github.com/caiiiycuk/emulators)
- [DOS.Zone](https://dos.zone/), [mobile](https://dos.zone/mobile/), [offline](https://dos.zone/offline), [robots.txt](https://dos.zone/robots.txt), and [js-dos publishing guidance](https://js-dos.com/doszone.html)
- [Internet Archive Advanced Search](https://archive.org/advancedsearch.php), [Metadata API](https://archive.org/developers/metadata.html), [Metadata Read](https://archive.org/developers/md-read.html), [record fields/download service](https://archive.org/developers/md-record.html), [MS-DOS collection](https://archive.org/details/softwarelibrary_msdos_games)
- [ClassicReload](https://classicreload.com/) and [The Oregon Trail page](https://classicreload.com/oregon-trail.html)
- [PlayDOSGames](https://www.playdosgames.com/) and [Garamond page](https://www.playdosgames.com/online/garamond/)
- [Classic DOS Games](https://www.classicdosgames.com/) and [Alien Carnage page](https://www.classicdosgames.com/game/Alien_Carnage.html) / [specific release license](https://www.classicdosgames.com/files/licenses/Alien_Carnage_Freeware_License.txt)
- [WhereQ-DOSBox](https://github.com/whereq/whereq-dosbox) and [DOSBox Pure](https://github.com/schellingb/dosbox-pure) are optional native comparison references.
