
## 1.1.2 (2026-12-23)

- Add a publisher filter alongside genre, year and compatibility for the eXoDOS catalogue. Publisher options are sourced from the shared description archive, deduplicated and sorted, and compose with all existing filters.
- Load and parse the eXoDOS description index once to produce both publisher and genre maps instead of performing one metadata lookup per game.
- Move RGB Classic catalogue filtering, favourites/compatibility/year predicates and sorting to the background catalogue worker.
- Guard thumbnail scans against an uninitialised local scroll view and callbacks arriving during Activity teardown.
- Binary-search the visible child range for classic, archive, eXoDOS and local artwork grids; track only near-viewport image targets and release provider thumbnails as they leave the range.

# Changelog

## 1.1.1 (2026-12-23)

### Follow-up (2026-12-23)

- Align the initial eXoDOS selection with the already sorted and filtered
  catalogue, then focus the first visible game once the initial catalogue
  load completes. Later refreshes do not steal selection or focus.
- Reapply the DOS action-button theme when the selected game's details
  panel is refreshed, preventing Play, Install and related actions from
  reverting to square native Android buttons.
- Add a generation-guarded loading fallback for sessions where js-dos
  reports readiness but the first rendered frame is not observed. The
  fallback clears the loading screen without enabling touch controls before
  a real frame is visible.
- Reset the pause-menu Close game button and its in-progress closing flag
  after the previous player session has stopped and before a new session
  launches. Reusing the WebView no longer carries a stale Closing state
  into the next game.
- Add focused regression coverage for initial catalogue focus, action-button
  styling, and per-launch close-state reset.
- Restore the touchscreen mouse-button selector alongside the controller
  LB/RB assignment modes. Touch input defaults to left-click; switching to
  right-click updates the active pointer controller and switching back
  restores left-click. Add live js-dos pointer-event coverage at four
  landscape viewport sizes.

- Change controller Mouse mode to a simple ON/OFF toggle. LB now always holds
  DOS left-click and RB always holds DOS right-click simultaneously; the
  original Q/E shoulder mappings return when Mouse mode is off.

- Add per-artwork loading indicators for queued, fetching, retrying and unavailable
  artwork. Add artwork thumbnails to DOS list rows and feed visible rows through
  the existing viewport-prioritized loader so selection is not required to fetch.

- Add catalogue sorting and filtering controls, with Random as the default order and filters for compatibility, favourites, release-year range and eXoDOS genres.
- Split combined eXoDOS genre metadata into individual filterable tags.
- Refine catalogue cards and game details with compact compatibility badges and clearer year, size and status presentation.
- Improve eXoDOS DOSBox configuration selection, including deterministic preference for the canonical dosbox.conf when variant files are present.
- Extend the stepped DOS visual treatment across the in-game Menu, Mouse and Joystick toolbar actions, with distinct pressed-state feedback.
- Polish launcher and in-game controls, catalogue search/sort actions and compatibility presentation.
- Bound artwork lookup to the near-viewport range in both catalogue layouts and append eXoDOS pages without rebuilding existing cards or rows.
- Standardise the launcher typography, semantic palettes, spacing and panel treatments in `documentation/UI_STYLE_GUIDE.md`; correct the Local Installs save-retention helper hierarchy.
## 1.1.0 (2026-12-22)

- Add selectable Original, Classic DOS Blue and Amber CRT launcher themes,
  a home-screen Theme shortcut, and System UI, Android Monospace and Spleen
  8x16 DOS bitmap font choices.
- Refine Local Installs with a compact search/action toolbar, a horizontal
  selected-game strip, larger artwork cards and artwork extraction from
  supported imported bundles.
- Standardise provider card titles to two lines with ellipsis and centre the
  compatibility badge independently of year and file-size metadata.
- Add a guided MT-32/CM-32L setup that selects the Control ROM and then
  automatically prompts for the matching PCM ROM, validating the pair.
- Add native DOS joystick mode, per-game controller mapping improvements and
  configurable LB/RB left-click assignment in pointer mode.
- Improve eXoDOS catalogue metadata, artwork loading, configuration
  compatibility reporting, search controls and in-game compatibility editing.
- Improve provider launch readiness, stale-request handling, artwork routing
  and catalogue rendering.

## 1.0.0

- Ship the first Dos4All Android release: one library for supported online
  catalogues, imported `.jsdos` bundles and offline installs.
- Add verified Internet Archive drive-D ZIP companions and eXoDOS floppy
  directories already present in the selected archive. Cross-game media
  dependencies remain unsupported.
- Add a year-range filter, shuffled catalogue tiles, last-played history,
  touchscreen mouse-button switching and confirmation for large downloads.

- Follow pinned native COM/EXE/BAT precedence for provided eXoDOS batch
  helpers without relaxing ambiguous startup selection. Preserve narrowly
  validated Tandy CONFIG commands in their original branches and allow
  terminal literal EXIT. Cartels and Cutthroat$ and Castlevania now translate
  unchanged and reach their startup screens in the Android emulator.
- Preserve verified native eXoDOS Sound Blaster hardware, mixer and OPL
  settings, including explicit disable; accept registered `386_prefetch`
  CPUs with normal/auto cores. Keep invalid values and unsupported OPL
  engines explicit. Re-audit all 7,666 configs without eligibility regressions.
- Fix next-game launches stuck at "Preparing game files" when overlapping
  saves overwrite their completion callback or the previous DOS worker has
  exited. Keep stored saves unchanged and report unavailable final changes.
- Provide an original DOS mouse-status probe for a verified missing eXoDOS
  `MOUSECHK` guard, without skipping the check or overriding a local helper.
  Validate literal batch directory changes with actual DOS failure semantics;
  reject ambiguous directory-changing branches and unsupported helper options.
- Cache the validated eXoDOS file index across app restarts for 24 hours;
  add an explicit refresh without discarding the last good copy on failure.
- Add optional offline FluidSynth MIDI with an explicitly chosen per-game
  local SF2. Keep banks separate from saves/cache and permanent game bundles;
  preserve default audio and report missing banks or unsupported settings.
  Do not substitute SoundCanvas or claim MT-32/complete GS compatibility.
- Preserve native eXoDOS mixer/OPL sample rates, including 49716 Hz,
  with packaged-worker PC-speaker/OPL pitch and worklet-resampling checks.
  Explain unsupported DOSBox Staging MCB fault policies explicitly.
- Accept only the packaged mixer's actual fixed 2048-frame block size,
  rather than claiming to apply other desktop audio device block sizes.
- Resolve supported eXoDOS collection/game mounts against the named startup
  executable, including game mounts without `cd`, explicit extensions and
  validated batch commands with literal arguments. Keep true ambiguity and
  missing helpers explicit instead of selecting another executable.
- Audit 7,666 eXoDOS configurations; recognize additional desktop-only SDL
  preferences and empty PCI sections, and preserve supported native machine,
  CPU-step, DOS-memory, mixer-block and Sound Blaster IRQ settings.
- Accept and preserve eXoDOS `cpu.cycles=max`, supported by the packaged
  DOSBox, instead of rejecting those games before launch.
- Fix incomplete aspect-corrected DOSBox frames by selecting the existing
  software scanline scaler, preserving source settings and letterboxing.
  Schedule online artwork after card layout and retry a failed thumbnail
  request once without requiring installation or rebuilding the library.
- Support validated DOS batch menus in eXoDOS startup, load unambiguous
  eXoDOS title screenshots, restore artwork after local filter changes, and
  wait for game-file saves and shutdown before a rapid relaunch.
- Add a dedicated eXoDOS source with 100-item pages, per-game selection,
  checksum-verified downloads, conservative DOSBox configuration translation,
  offline installation and explicit unsupported-configuration errors.

- Compact the library header, highlight active tabs and filters, and keep Play
  prominent on local cards. Move favorites/removal into Manage; keep saves on
  removal. Group the pause menu into progress and performance sections, with
  responsive scrolling layouts, system-inset padding and visible focus indicators.
- Add favorite/unfavorite and Save to library to the game menu, showing current
  state. Save the running provider game's staged bundle without a new download;
  skip duplicate complete installs. Support controller navigation of pause and
  gamepad menus, including offscreen actions and selection changes.
- Start nested Internet Archive executables in their own directory so games
  such as SPIN find their bundled MOD/S3M music and relative data files.
  Existing installs with the exact old generated startup are repaired at
  launch; custom configurations, imported bundles and saves are preserved.
- Close the keyboard and apply the current query on Search, Done or Enter in
  local and online search fields, without clearing the query or moving focus.
- In Pointer mode, use either analog stick for mouse movement, L1 for left
  click/drag and R1 for right click/drag. Reserve those controls from keyboard
  mappings only in this mode; release held input on mode changes or disconnect.
  Touch and controller clicks share button ownership.
- Prevent reused local session URLs from loading another game's stale OPFS
  bundle. Always read current Android-owned bundle bytes; retain existing
  installs and per-game saves.
- Write parent directories into generated provider bundles so nested archive
  paths such as Street Rod SE's Mac resource sidecars extract correctly.
  Existing affected installs need Save to device again to rebuild their bundle;
  saved game files are retained.
- Show provider cover artwork in Local Installs, persist it while provider
  cache freshness allows, and backfill older installs. Imported bundles use
  an artwork-unavailable placeholder.
- Separate provider catalogues into Browse Online and place downloaded games
  and imported bundles together in Local Installs.
- Default Internet Archive browsing to Software Library: MS-DOS Games and
  hide items marked as access-restricted in the search index. Other
  collections and all-collection browsing remain available.
- Show 100 Internet Archive results per page.
- Browse Internet Archive across all software collections by default, sorted by
  download count. A collection ID or details URL still narrows the search.
  When the only archive problem is several usable public ZIPs, choose one.
  Restricted, oversized, checksum-less, and unsupported items stay blocked.
- Add an Installed library filter. Supported Internet Archive and RGB Classic
  Games releases can be saved as local `.jsdos` bundles and launched later
  without fetching provider metadata. Removing an installed copy does not
  delete DOS save files. Incomplete, cancelled, and failed installs are not
  listed as playable.
- Persist DOS in-game file changes for local, installed, and provider sessions
  under the stable game id. Saves flush on pause, backgrounding, and exit.
  Emulator save states are not provided. Physical save/reload is not yet
  verified.
- Remove the Internet Archive curated rights allowlist and rights warning.
  Public DOSBox ZIP items with a supported startup command can be acquired.
  Restricted, oversized, ambiguous, and unsupported items are still rejected.
  Public availability is not recorded as a license.

- Add Internet Archive collection selection, paginated screenshot grids and
  bounded artwork caching.

- Add Internet Archive source selection, API metadata checks and local-player
  launch of supported public DOSBox archives. Restricted or incompatible items
  show an explicit message; session saves remain unsupported.
- Correct the js-dos DOSBox push mixer sample clock and size the audio worklet
  buffer for reported output latency. The combined change has emulator audio
  measurements; physical-device verification is pending.
- Keep rightward game-grid navigation in the list instead of jumping to the top.
- Add editable global gamepad defaults, per-game reset, and remove the D-pad
  Center mapping option while preserving existing per-game mappings.
- Use the supplied artwork for the Dos4All Android launcher icon.
- Cache RGB Classic Games thumbnails in a bounded, seven-day Android cache,
  separate from game bundles and saves.
- Hide gameplay chrome after five seconds without touchscreen input and resize
  the game into the available space at its native frame aspect ratio. A touch
  brings controls back after release without consuming it; Dos4All menus stay
  visible. Direct-touch mapping follows the rendered canvas.
- RGB Classic Games launcher now shows all games in one continuously
  scrolling grid with debounced search and visible-only thumbnail loading
  (sampled RGB_565 decoding); the page-based pager was removed.
- Added truthful loading phases and byte progress for catalogue fetch, game
  archive download, runtime initialisation and wait-for-first-picture, plus
  `Dos4AllTiming`/`Dos4All timing:` log lines for measurement.
- js-dos 6 player-page `cycles` options are now carried into the generated
  DOSBox configuration (js-dos 6 default `max` when omitted; the page's own
  `cycles=` still wins). All 35 sampled RGB pages specify `cycles:"auto"`, so
  this preserves their existing speed.
- Added a per-game "Emulated CPU speed" choice in the pause menu: Original
  (default, game config), 386 (fixed 8000) and 486 (fixed 20000). Choices
  persist per game and apply via js-dos backend events after start. The
  former Max override is disabled with an on-screen notice because it stalled
  SkyRoads on a Retroid Pocket 6; existing Max selections use the game's
  configuration until the user chooses another setting.
- Added a home-screen "Play online" launcher for RGB Classic Games with site
  screenshots, names, search and random play; supported js-dos games
  launch in the local player, and Boxedwine or broken pages report unsupported.
- Added an Alien Carnage online test using the local player and supplied
  startup settings, plus configurable per-game Android gamepad mappings.
  Online-session saves and physical gamepad verification remain unavailable.
- Added an online RGB Classic Games catalog/player view and Internet Archive
  browsing for DOSBox-hosted records, separate from the offline player.
- Replaced the per-game APK generator product scope with Dos4All, one universal
  Android DOS game library and player.
- Researched documented provider APIs, `.jsdos` bundle/player integration,
  mobile controls, persistence hooks, and provider/content-rights boundaries.
- Removed the legacy per-game packager and Windows GUI from the active tree;
  their earlier commits remain in Git history.
- Added the initial Dos4All local-bundle importer, offline js-dos WebView
  runtime build, and synthetic emulator launch verification.
- Added an unmodified, versioned WhereQ-DOSBox 1.0.0.27 source baseline.
- Recorded GPL-2.0 provenance and reference-project licensing/capability
  research.
- Added Windows Android SDK bootstrap and pinned native build scripts.
- Verified ARM64 compilation, original unit tests, APK signing, and an
  x86_64 Android emulator launch at the DOS prompt.
- Added the requested project skeleton and baseline documentation.
### DOS visual consistency (2026-12-23)

- Standardise native loading and download progress on the same recessed, segmented blue-to-green DOS meter. Indeterminate loading now animates the exposed length of that same fill instead of switching to a different spinner-like colour treatment.
- Keep the native meter's custom gradient and segment texture intact when applying launcher themes.
- Give shared dialog frames a directional bevel: brighter top/right edges, darker bottom/left edges, and a subtle offset shadow.
- Extend the stepped framed surface to the eXoDOS full-page game details view, artwork hero and gameplay/trailer panel.
- Add focused regression tests for shared progress styling, dialog bevels and detail-page framing.
### View-switch responsiveness (2026-12-23)

- Stop reapplying the launcher theme recursively to the entire home-screen hierarchy after each catalogue refresh, details update or online catalogue page append. Refreshes now style only the rebuilt library/details areas or newly added cards.
- Add timing warnings for catalogue refreshes and theme traversals that exceed their UI-thread budgets, making future slow view switches diagnosable from logcat.
- Move the full eXoDOS catalogue filter/sort across its 7,666-entry index to a serial background worker. Keep the current screen responsive while preparation runs, and discard stale results after a catalogue or filter change.
- Add focused regression tests to prevent whole-home theme walks from returning to routine view-switch paths.

### End-of-catalogue scroll responsiveness (2026-12-23)

- Bound table and grid artwork scanning to the visible and near-viewport children using binary search over laid-out row bounds; a scroll frame no longer walks every loaded game or queues artwork for offscreen cards.
- Make eXoDOS Load More append the next 60 rows/cards in place in both table and grid modes instead of destroying and rebuilding all previously displayed items. Preserve the current selection, scroll position and visible-ID list.
- Add scan and incremental-append diagnostics plus regression tests for both end-of-list paths.

### UI style reference and local-save typography (2026-12-23)

- Added `documentation/UI_STYLE_GUIDE.md` as the UI reference for all launcher themes, player overlays, typography, effective theme scaling, colours, borders, spacing and save-related copy hierarchy. Added a maintenance rule to `AGENTS.md`.
- Corrected the Local Installs save-retention helper from 14sp to 11sp. The DOS theme scales native non-button TextViews by 1.32, so the old helper rendered at 18.48sp while its 12sp section heading rendered at 15.84sp. The new helper renders at 14.52sp, below its heading.
