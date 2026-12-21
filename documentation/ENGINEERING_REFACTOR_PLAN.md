# Engineering refactoring plan

**Status:** Active execution plan; Phase 1 implementation is in progress on the draft pull request.
**Baseline:** `main`, reviewed 2026-12-21.
**Primary target:** `android-app/app/src/main/java/com/dos4all/MainActivity.kt`.

## 1. Objective and constraints

Reduce the size and coupling of the Android activity while preserving the current product behaviour. This is an incremental extraction, not a rewrite or an architecture migration.

The refactor must preserve:

- Existing provider search, pagination, sorting, artwork and launch behaviour.
- Local bundle import, installed-game management and SHA-256 identity.
- The distinction between downloaded bundle bytes and per-game DOS filesystem saves.
- Player startup, pause/resume, save flushing, shutdown and failure handling.
- Controller and keyboard input, focus handling and per-game mappings.
- SoundFont and MT-32 ROM selection, validation and staging.
- WebView URL restrictions, local asset loading and the JavaScript bridge contract.
- Existing configuration translation and runtime patches.

No extraction should be merged unless the existing relevant tests pass and new tests cover any behaviour moved behind a new boundary.

## 2. Current source observations

At the initial main-branch review, `MainActivity.kt` was 3,046 lines and approximately 141 KB. The first extractions have since moved WebView hosting and provider-install sequencing out of the activity. The remaining responsibilities are still highly interconnected; the line count is a baseline measure, not the goal by itself.

| Area | Approximate source lines | Responsibilities currently in the activity |
|---|---:|---|
| Activity setup and home UI | 175–761 | Initialisation, tabs, provider UI, search/filter controls and view construction |
| WebView/player setup | 762–867 | WebView configuration, asset loading, navigation policy, page readiness and settings entry |
| Local library UI/state | 868–1,015 | Library refresh, filtering, sorting, favourites and removal |
| eXoDOS provider flow | 1,016–1,214 | Index loading, search/results, confirmation and launch |
| Internet Archive flow | 1,215–1,619 | Search/pagination, release inspection, compatibility prompts, download and launch |
| RGB Classic Games and artwork | 1,620–2,221 | Provider launch, catalogue display, thumbnail lifecycle and image caching |
| Provider installation/session lifecycle | 2,222–2,518 | Session staging, installation, launch, removal and return to library |
| Audio and file selection | 2,519–2,721 | MT-32 ROM/SoundFont settings, document selection and local bundle import |
| Input, lifecycle and bridge | 2,722–2,941 | WebView responses, immersive mode, Android lifecycle, controller input and JS bridge |
| Shared UI helpers | 2,942–3,046 | Text/buttons, layout helpers, formatting and small data classes |

These ranges are navigation aids, not proposed file boundaries. Several methods cross responsibility boundaries and must be traced before extraction.

The activity currently holds provider-specific state, player/session state, UI references, caches, generation counters, storage objects and asynchronous-operation flags. That makes ownership and lifecycle coupling the main risk—not line count by itself.

## 3. Proposed target boundaries

Use small, explicit collaborators. Keep Android views in UI components and keep provider/network logic out of the activity. Do not introduce a dependency-injection framework solely for this refactor.

### A. Player host and lifecycle

**Implemented:** `PlayerWebViewFactory` and `PlayerWebViewPolicy`

Owns the WebView instance and its configuration, local asset loader, URL allow-list, page-ready state, player JavaScript calls, pause/resume and destruction.

Keep the JavaScript bridge as a narrow adapter. Its methods should validate the active game/session identity and delegate to an application-level callback interface; it should not gain direct access to arbitrary activity state.

**Key tests:** blocked external navigation, allowed local assets, bridge calls for stale game IDs, page readiness, repeated stop/close, pause/resume and WebView destruction.

### B. Game session coordinator

**Candidate:** `GameSessionCoordinator`

Owns the transition between idle, preparing, launching, playing, saving, closing and failed states. It should coordinate local, installed and provider-staged games without taking over catalogue UI.

Represent session state explicitly rather than adding more independent booleans. Before changing the existing fields, write down their valid combinations and current transition behaviour. Preserve current user-visible error and retry paths.

**Key tests:** launch from each source, cancellation during preparation, stale async completion, save-before-close, save failure retaining the session, duplicate close, and transition to the next game.

### C. Provider orchestration

**Candidate:** `ProviderCoordinator`

Owns provider search orchestration, request generations, cancellation and provider-specific result acquisition. Provider classes should continue to own provider protocols and parsing.

Do not combine provider-specific policies into a generic downloader if that would obscure their different restrictions, checksums, source attribution or supported archive shapes.

**Key tests:** pagination, stale result suppression, cancellation, access restrictions, checksum mismatch, unsupported archive shapes and retry after failure.

### D. Installation and import services

**First slice implemented:** `ProviderInstallCoordinator`

Coordinates existing `BundleImporter`, `InstalledGameInstaller`, `HostedArchiveLoader` and session staging components. Keep the existing tested storage/validation classes as the implementation units; this coordinator should sequence them, not duplicate them.

**Key tests:** duplicate content, interrupted import, cleanup of temporary files, install replacement, storage failure and separation of installed bundle removal from DOS save retention.

### E. Library presentation

**Candidate:** `LibraryScreen` plus focused provider screens/adapters.

Move view construction and rendering out of the activity in small slices. The first extraction should be a leaf UI area with limited state coupling, not the entire home screen.

**First provider-card slice implemented:** `ProviderCatalogCardPresenter` and `ProviderCatalogCardFactory`.

- The presenter maps eXoDOS, Internet Archive and RGB Classic Games domain records into a small Android-independent card presentation model.
- The factory builds the three provider card variants and preserves the existing card spacing, typography, thumbnail tags, fallback labels, accessibility descriptions and controller right-navigation binding.
- `MainActivity` retains all domain actions: Archive inspection, eXoDOS confirmation/play/install and Classic play/install. The factory receives callbacks and cannot initiate provider operations itself.
- Four JVM tests cover presentation mapping, unavailable eXoDOS warning state, optional Archive metadata/download counts, and optional Classic artwork.

**Key tests:** preserve filtering, sorting, favourites, recent history, grid navigation, accessibility labels and empty/error states.

### F. Audio asset selection

**Candidate:** `AudioAssetCoordinator`

Coordinate SoundFont and MT-32 ROM document selection and import, while retaining `SoundFontStore` and `Mt32RomStore` as storage/validation authorities. Replace the activity-wide import flag with state owned by this coordinator.

**Key tests:** invalid files, mismatched ROM pairs, cancellation, duplicate selection, lifecycle interruption and ensuring audio selection does not mutate game bundles or save data.

## 4. Recommended extraction order

1. **Baseline and inventory.** Record current main-branch commit, run all currently documented tests, and capture build/test output. Identify stale test instructions and missing coverage before moving code.
2. **Player host boundary.** Extract WebView construction/configuration and low-level player calls. This has a relatively clear platform boundary and can be tested independently.
3. **Session state model.** Document current session transitions and add tests before replacing the existing collection of booleans and nullable fields. This is the highest-risk behavioural area.
4. **Installation/import orchestration.** Reuse existing tested classes; extract sequencing and UI progress/error callbacks.
5. **Provider orchestration.** Separate provider request lifecycle from rendering one provider at a time.
6. **Library UI.** Extract view construction and presentation only after state ownership is clearer.
7. **Audio asset selection.** Extract picker lifecycle and progress state.
8. **Final activity slimming.** Leave `MainActivity` as the Android entry point, lifecycle adapter and composition root.

Do not attempt steps 2–7 in one large change. Each step should be independently reviewable and revertible.

## 5. Immediate risks to address

### Lifecycle and asynchronous work

The activity uses multiple asynchronous mechanisms, including executors, handlers and manually created threads, with generation counters and volatile flags to suppress stale work. These mechanisms currently depend on activity-owned state and callbacks.

Before changing them, map each worker to:
- its owner and lifetime;
- cancellation signal;
- whether it can outlive the activity;
- how it posts results to the main thread;
- who closes streams/connections and deletes temporary files;
- what happens if the user starts a second operation.

Do not replace these with coroutines or a new task framework as part of the first extraction. First preserve and test the existing semantics.

### Player/session state

The current session is represented by several nullable objects and booleans (local, hosted, installed, pending and active session state). This is vulnerable to invalid combinations. Add a transition model and tests before changing ownership.

### JavaScript bridge

The bridge is a security boundary. Keep methods narrow, validate game/session identity, and never expose filesystem paths or general-purpose file operations to JavaScript. Keep WebView external navigation blocked and local assets restricted to the packaged origin.

### Audio state

The SoundFont and MT-32 flows have separate storage, validation and runtime staging rules. Do not merge them into a generic “MIDI file” abstraction that loses ROM-pair validation or the distinction between a General MIDI SoundFont and MT-32 ROMs.

## 6. Test and CI baseline

The repository already has focused Kotlin, Node and Python tests, including WebView-driven player lifecycle, audio, framebuffer, mouse and save-coordinator regressions. Preserve those suites and use synthetic fixtures rather than redistributable commercial game content.

Before the first code extraction:

- Verify the test commands in `tests/README.md` against files that actually exist.
- Run the Android unit suite and the Node suites that do not require a device.
- Run emulator/WebView tests only on a disposable emulator; several reload the player and must not run against an active user game.
- Record which tests require an installed APK, ADB, Chromium, CDP, an external SF2 or a game fixture.
- Add a CI workflow only after the local commands are reliable and deterministic. CI should initially run the portable Kotlin/Node/Python checks and build the debug APK; emulator-dependent tests can be a separate job.

Do not claim physical-device coverage from emulator results. Retroid/ARM64 gameplay, audible audio quality and long-session save durability remain separate validation requirements.

## 7. Definition of done for each extraction

- Behaviour is unchanged unless a separately documented bug fix is explicitly intended.
- Public/internal interfaces are narrow and have one clear owner.
- No new global mutable state is introduced.
- Cancellation and activity destruction are handled.
- Existing tests pass; new boundary tests cover moved behaviour.
- No provider rules, config translation, runtime patches or save keys are changed incidentally.
- Build succeeds from a clean checkout using the documented toolchain.
- The change is small enough to review and revert independently.

## 8. Implemented Phase 1 slices

### WebView host extraction

- `PlayerWebViewFactory.kt` owns WebView creation, packaged asset routing, local bundle/installed/session file handlers, WebView settings, response headers and navigation interception.
- `PlayerWebViewPolicy` holds the HTTPS/app-assets host checks and player entry-point URL.
- `MainActivity` supplies the existing JavaScript bridge and page-ready callback while retaining game/session state and launch callbacks.
- `PlayerWebViewPolicyTest.kt` covers the resource allow-list, navigation allow-list and local player entry-point.

The original resource policy is preserved: resources must use HTTPS and the exact app-assets host; navigation outside that host is rejected; missing local assets return 404; rejected requests return 403; COOP/COEP response headers remain set.

### Provider launch readiness

- `PlayerReadyLaunchQueue` queues provider-staged sessions until the page-ready callback, or dispatches immediately when the page is ready.
- Queue dispatch is exactly once and checks that the target is still the active provider session.
- New local/installed/provider launch preparation, `returnToLibrary()` and `onDestroy()` clear pending provider work.
- Five JUnit tests cover immediate/delayed dispatch, replacement, clear and exactly-once behaviour.

### Obsolete direct-hosted path removal

The old `/hosted/` WebView endpoint, native archive byte-array state, `launchPendingHostedGame()` and JavaScript `launchHosted()` API were unreachable from current native flows and have been removed. Current providers all stage validated js-dos bundles under `/sessions/` and use the standard player launch API. `HostedArchiveLoader` remains because it still performs remote archive acquisition.

### Provider installation coordination

- `ProviderInstallCoordinator` now sequences provider package acquisition, post-acquisition cancellation, the existing transactional `InstalledGameInstaller`, and temporary-source cleanup.
- The activity retains the progress UI, duplicate-install guard, generation token, cancellation ownership, approval prompts and library refresh.
- Four JUnit tests cover successful install/cleanup, cancellation after acquisition, retention of cached sources, and cleanup after install failure.

### Provider artwork dispatch extraction

- `ProviderArtworkFetcher` now owns the provider-selection boundary for thumbnail retrieval.
- Internet Archive screenshot keys and eXoDOS artwork keys are dispatched by their existing prefixes; unprefixed URLs continue to route to RGB Classic Games, preserving the established cache-key format.
- Both catalogue-thumbnail and installed-game-artwork loading paths use the same fetcher. Bitmap decoding, memory/disk caching, retry timing, installed-artwork persistence, and UI-thread delivery remain in `MainActivity` unchanged.
- Three JVM tests cover Archive routing, eXoDOS routing, and the unprefixed RGB Classic Games URL convention.
- This is deliberately a narrow extraction: it does not merge provider network policies or alter their response/cache lifetimes.

### Provider request lifecycle

- `ProviderRequestGate` owns atomic generation tokens for eXoDOS index loading, Internet Archive search/pagination and the RGB Classic Games catalogue.
- `ProviderCatalogCoordinator` now owns the shared worker-to-UI request lifecycle for those catalogue operations. It runs provider calls on a bounded three-thread executor, returns progress/results on the main executor, and suppresses stale or post-destruction callbacks.
- A newer request invalidates older completions. Invalid Archive search input and activity destruction explicitly invalidate affected streams.
- Each provider surface retains an independent gate, so a refresh in one provider does not invalidate another provider's in-flight result.
- Progress callbacks for the RGB Classic catalogue use the same stale-request and lifecycle checks as success/failure callbacks.
- Six JUnit tests cover latest-request wins, invalidation, stale progress, callback-thread delivery, closure and rejected worker submission.
- Provider parsing, source URLs, pagination policies, sorting, compatibility checks and rendering remain in their existing provider/activity code. The coordinator owns request execution and callback delivery; it does not turn provider-specific behavior into a generic network abstraction.

### Validation status

- Clean-clone `git diff --check`: passed.
- Player JavaScript syntax check: passed.
- Portable Node tests: 43 passed, 8 environment-dependent tests skipped, 0 failed.
- Python importer tests: 7 passed, 0 failed.
- Android Kotlin unit tests: passed on the hosted Android runner at PR head `bedea1a` (workflow [#50726483213](https://github.com/GITitdoneboi/Dos4All/actions/runs/50726483213)).
- Pinned js-dos runtime generation: passed.
- Debug APK assembly and artifact upload: passed (artifact `dos4all-debug-apk`, ID `17406714201`).
- The Archive card presentation assertion was corrected to expect the initial `Loading screenshot…` state supplied by `ProviderCatalogCardPresenter`.
## 9. Documentation and test inventory follow-up — completed

`tests/README.md` now describes the Kotlin, portable Node and Python suites that exist today, including the environment variables and safety requirements for emulator/browser tests. The obsolete `tests/test_gui.py` was removed because its `gui.dos2android_gui` module no longer exists in the current repository. Detailed historical milestone evidence remains in `PROGRESS.md`.
