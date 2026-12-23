# Dos4All architecture

Dos4All is one Android application that combines a game library with reusable
emulator backends. Provider/catalogue code is independent from the player; a
provider may support search and metadata without offering downloads or local
play.

```mermaid
flowchart LR
    U[Library UI] --> P[Provider interface]
    P --> L[Local provider]
    P --> IA[Internet Archive provider]
    P --> Z[External link providers]
    L --> N[Normalized game records]
    IA --> N
    Z --> N
    N --> DB[Library index, favourites, recents]
    N --> C[Downloaded bundle cache]
    N --> J[js-dos backend interface]
    C --> J
    J --> WV[Local Android WebView]
    WV --> WASM[Packaged js-dos and emulator WASM]
    J --> S[Per-game filesystem saves]
    W[Optional WhereQ native backend] -. later, after comparison .-> J
```

## Boundaries

- The Android application has one stable package identity. Game identifiers,
  source records, alternate releases, save keys, and downloaded assets are
  library data, not separate APK identities.
- Providers own their own catalogue queries, metadata, artwork references,
  launch links, bundle acquisition, caching capabilities, and restrictions.
  Their capabilities must be explicit; an unavailable API must not be replaced
  with unapproved scraping.
- The player backend accepts a normalized launch request and reports supported
  bundle/configuration requirements. It must not depend on a particular
  catalogue or provider.
- The initial backend is js-dos inside an Android WebView with all required
  JavaScript, worker, and WebAssembly runtime assets packaged locally. Game
  runtime launch must not silently fall back to a CDN.
- The pinned DOSBox worker uses a patched push-driven mixer sample clock and
  a WebAudio worklet whose buffering accounts for reported output latency.
  The source patch and rebuild steps are in `build-tools`; game startup
  configuration and per-game speed choices are not rewritten.
- The current Android app imports complete local `.jsdos`/ZIP bundles into
  app-private storage, indexes them by SHA-256, and launches them through that
  local runtime. The Internet Archive provider uses documented search and
  metadata APIs for browsing the MS-DOS Games collection by default, with
  optional all-collection or custom scope, sorted by downloads, and
  screenshot-file discovery. Search excludes indexed access-restricted items
  before pagination; file-level restrictions are checked when opening an item.
  Thumbnails use bounded caching and neutral missing-art placeholders. ZIPs
  use bounded Archive-only HTTPS redirects and SHA-1 verification against the
  item checksum before caching. Supported public DOSBox ZIPs
  launch in the local player. Several usable public ZIPs ask for a choice.
  Restricted downloads and unsupported startup or archive shapes are rejected.
  Public availability is not treated as a license.
  A playable download is wrapped into a local `.jsdos` bundle. Provider play
  stages that bundle for the current session; Save to device stores it under
  the stable provider id and launches it later from the Local Installs tab
  without another metadata request. js-dos filesystem changes are stored in
  IndexedDB under `game:{id}` and flushed on pause, backgrounding, and exit.
  Removing an installed bundle does not delete those saves. This is DOS file
  persistence, not an emulator save state. Physical save/reload has not been
  verified. Offline metadata verification is not supported. The RGB Classic Games provider
  (`ClassicDosGamesCatalog`) parses the site's online catalog and each js-dos 6
  player page, converts its single-archive startup into a js-dos 8
  `dosbox.conf` autoexec, loads the ZIP into memory, and passes it to the
  local player. Unsupported page shapes are rejected explicitly. Provider installs are explicit per game; there is no background download manager.
- Local `.jsdos` bundles are ZIP archives with an embedded
  `.jsdos/dosbox.conf`; `.jsdos/jsdos.json` optionally carries player settings
  and mobile control layers. Dos4All should pass complete bundles to the
  backend without translating game-specific startup configuration.
- Cache/downloaded bundle bytes and per-game save data are separate stores.
  The js-dos local-bundle-cache patch bypasses OPFS bundle reads/writes for
  appassets URLs: Android owns these files, and session URLs can be reused
  after a process restart. Legacy OPFS bundles are left intact but ignored;
  IndexedDB save keys remain `game:{id}` without migration or deletion.
  Installed provider artwork is a bounded, atomic sidecar keyed by stable
  game id. Visible grid cards and DOS list rows backfill missing artwork from
  provider caches or the provider. DOS list rows remain text-only and carry an
  invisible image target used solely to prefetch artwork for visible and near-
  visible rows; selected details consume the warmed memory/disk cache. Visible
  rows outrank near-viewport prefetch. Artwork frames show a non-blocking
  spinner/status while queued or loading, clear it on success, and retain a
  retry/unavailable state on failure. Imported bundles are inspected for supported
  image assets and fall back to a placeholder when none are found.
  Expired or non-cacheable art is not retained offline. Artwork errors do not
  block launch. Removing a cached game must not delete its saves unless the user
  explicitly chooses that action.
- The default control profile preserves bundle-defined js-dos layers and adds
  optional app-level keyboard and direct-touch mouse modes. Mouse movement is
  also available from either Android analog stick in Mouse mode (20% radial dead
  zone, time-based relative movement). LB and RB hold DOS left/right mouse
  buttons simultaneously while Mouse mode is enabled; their configured keyboard
  mappings are restored when it is off. Touchscreen pointer input is normalized
  against the letterboxed game viewport. Keyboard/pointer mode choices persist
  per game. Android controller buttons and axes map to configurable per-game
  keyboard keys; generic defaults are not validated game-specific profiles.
  Paddle profiles remain future work.
- Online catalogue availability is not a grant to redistribute the game.
  The user audits game-content rights. The app still enforces provider access
  restrictions and does not label an item licensed.

## Library identity and provenance

Keep the provider's source identifier and metadata alongside a normalized
record. Deduplicate identical content by cryptographic digest when available;
do not merge alternate releases solely because their titles match. Preserve
source attribution, version, rights link/status, and the original launch or
download URL. Popularity and rankings may be shown only when the provider
supplies a real measure.

## Runtime storage and lifecycle

Use the js-dos Player API for display, input layers, pause/resume, and bundle
startup. The v8 editor API accepts an in-memory ZIP (`Uint8Array`) and exposes
filesystem change hooks; connect those hooks to app-private storage with a
stable per-game key. OPFS is a fallback only if the Android WebView supports it
reliably and the app can report its storage separately. Save-state support is
backend-specific; js-dos documents DOSBox-X quick states, not a universal state
format. The configuration-only online test explicitly disables saves until a
supported persistent change-set path is implemented.

### Player session lifecycle

The Android activity reuses one player WebView across game sessions. The
native return-to-library action hides the player and invokes its JavaScript
`stop()` path. That path releases input, asks the save coordinator to settle
pending save work and attempt a bounded final DOS-file save, then stops the
js-dos runtime and clears the active session references. Save or shutdown
failures are reported; returning to the catalogue does not wait indefinitely
for the player.

Transient pause-menu state belongs to a player launch, not to the lifetime
of the WebView. In particular, `closingGame`, the Close game button's disabled
property, and its **Closing…** label must be reset after the previous session
has stopped successfully and before a new game is exposed. Keep this reset in
the launch lifecycle so one session cannot leak a stale close state into the
next. The close action does not create an emulator save state.

## Optional native backend

WhereQ-DOSBox remains preserved as a tested native baseline, not the current
product architecture. Consider it only after comparing real bundle coverage,
mobile controls, launch reliability, audio, persistence, offline behavior,
performance, and licensing against the local js-dos backend.
