# Player session state audit

**Reviewed:** 2026-12-21
**Scope:** Android activity launch, readiness, lifecycle and provider-staging state.
**Status:** Audit with implemented lifecycle and installation fixes.

## Summary

The current activity represents a player session using several nullable objects and independent booleans. Local and installed launches queue their launch request until the WebView reports that the player page is ready. Provider-staged launches now use the same readiness boundary through `PlayerReadyLaunchQueue`.

The initial source audit found that provider launches called `evaluateJavascript()` immediately, while the WebView was still loading asynchronously. This could invoke the guarded JavaScript call before `window.Dos4AllPlayer` existed, potentially leaving a provider launch stuck on its loading screen. The inconsistency has been corrected in the native dispatch path; end-to-end device timing still needs emulator validation.

## Current state inventory

| Field | Current role | Notes |
|---|---|---|
| `activeGame` | Active local-library game | Used for title, ID, library state and `isPlaying()`. |
| `pendingGame` | Local game waiting for player readiness | Set by `playGameReady()`; cleared by `launchPendingGame()`. |
| `activeInstalled` | Active installed-provider game | Used for active title, ID and `isPlaying()`. |
| `pendingInstalled` | Installed game waiting for player readiness | Set by `playInstalledReady()`; cleared by `launchPendingInstalled()`. |
| `activeProviderSession` | Provider-staged game and its install metadata | Set by `launchStagedSession()`; used by the JS bridge's Save to library action. |
| `activeHostedGame` | Provider game preparation/session active flag | Set before provider preparation completes, so it is not strictly an “emulation is running” flag. It also makes `isPlaying()` true while a provider download is in progress. |
| `playerReady` | Initial player page has completed loading | Set by the WebView page-finished callback. It is not reset because the WebView is created once per activity. |
| `stagedLocalUrl` | Optional session-bundle URL for selected local audio assets | Cleared before local preparation and on return to library. |
| `hostedLoadGeneration` | Cancellation/stale-result token for local and provider launch preparation | Incremented on a new operation, return to library and activity destruction. |
| `installGeneration` | Cancellation/stale-result token for Save to device | Separate from player launch generation. |
| `savingGameId` | Current Save to device operation | This is installation progress, not an emulator save operation or active player session. |

### Former direct-hosted page path — removed

The source audit found that `pendingHostedLaunch`, `pendingHostedGame`, `hostedArchive` and `hostedArchiveName` were never populated by a current native launch path. The old `/hosted/` asset handler and JavaScript `launchHosted()` wrapper were therefore unreachable.

That obsolete path has now been removed from `MainActivity`, `PlayerWebViewFactory` and `player.js`. All current provider flows prepare a complete validated js-dos bundle, stage it under `/sessions/`, and use the standard `Dos4AllPlayer.launch()` API. The separate `HostedArchiveLoader` remains in use for acquiring remote ZIP files; only the obsolete in-memory WebView delivery route was removed.

## Current launch paths

### Local bundle

1. `playGame()` validates the local bundle.
2. `prepareLocalLaunch()` increments `hostedLoadGeneration`, resets `stagedLocalUrl`, displays the player loading UI and stages any required audio assets on a worker thread.
3. On successful completion, `playGameReady()` records the launch, sets `activeGame` and `pendingGame`, and calls `launchPendingGame()` only if `playerReady` is already true.
4. Otherwise, the page-finished callback observes `pendingGame` and dispatches it.
5. `launchPendingGame()` clears the pending field before calling the JavaScript player API.

### Installed bundle

1. `playInstalled()` validates/prepares the installed bundle.
2. It uses `prepareLocalLaunch()` for the same asynchronous audio staging and readiness preparation.
3. `playInstalledReady()` sets `activeInstalled` and `pendingInstalled`.
4. It calls `launchPendingInstalled()` immediately only when `playerReady` is true; otherwise, the page-finished callback dispatches it.
5. `launchPendingInstalled()` clears the pending field before calling the JavaScript player API.

### Provider-staged bundle

1. eXoDOS, Internet Archive and RGB Classic Games launch methods increment `hostedLoadGeneration`, set `activeHostedGame`, and start asynchronous acquisition/preparation.
2. The completion callback calls `launchStagedSession()`.
3. `launchStagedSession()` records the launch, sets `activeProviderSession`, marks the provider session active, clears the local/installed state, and submits the session to `PlayerReadyLaunchQueue`.
4. If `playerReady` is false, `handlePlayerPageReady()` dispatches the pending provider session once. If the player is already ready, dispatch is immediate.

The readiness race identified in the initial audit is fixed at the dispatch boundary. The remaining validation requirement is an end-to-end emulator test that deliberately delays the first player-page load until after provider bundle preparation completes.

## Other lifecycle coordination

- `returnToLibrary()` increments `hostedLoadGeneration`, clears the provider readiness queue, requests player stop, hides the WebView, clears active/pending session fields and `stagedLocalUrl`, and returns to the library.
- `onDestroy()` marks the activity destroyed, increments the launch/install generations, invalidates provider request gates, closes the provider catalogue coordinator, shuts down its bounded worker pool, clears the provider readiness queue, stops the player and destroys the WebView.
- eXoDOS index loads, Internet Archive search/pagination and RGB Classic Games catalogue loads now use `ProviderCatalogCoordinator`. Provider calls run on a bounded three-thread executor; progress, success and failure callbacks are marshalled to the main executor.
- Each catalogue request still uses its own `ProviderRequestGate`. A newer request suppresses an older completion, and closing the coordinator suppresses callbacks queued before activity destruction.
- `onPause()` flushes DOS filesystem saves and pauses the player when `isPlaying()` is true.
- `onResume()` reports deferred download/save errors and resumes the player when `isPlaying()` is true.
- `isPlaying()` currently derives state from `activeGame != null || activeHostedGame || activeInstalled != null`. It does not directly inspect `activeProviderSession`; provider play relies on `activeHostedGame` being set consistently.
- The existing JS save coordinator has its own serialised save/stop behaviour. It should remain separate from Android launch-state refactoring.

## Recommended target model

Do not replace the fields with a sealed state type until the current transitions are covered by tests. The intended model should make one launch target authoritative:

```text
Idle
  -> Preparing(target, generation)
  -> WaitingForPlayerReady(target, staged bundle)
  -> Launching(target)
  -> Active(target)
  -> Closing(target)
  -> Idle
```

The waiting state is optional when the WebView is already ready. Any failure or cancellation returns to Idle after invalidating the relevant generation. Save-to-device progress remains a separate operation, not a player-session state.

A target should identify its source (local, installed or provider-staged), stable game ID, title, launch URL and any provider-only metadata needed for Save to library. The state owner should be the single authority for whether a game is loading, waiting, active or closing. UI visibility and immersive mode should be consequences of state transitions, not additional sources of truth.

## Required regression tests before replacing current fields

1. Provider bundle completes while `playerReady == false`: no JavaScript launch call occurs until readiness; then exactly one launch is dispatched.
2. Provider bundle completes while `playerReady == true`: launch is dispatched immediately and exactly once.
3. A second launch or `returnToLibrary()` invalidates an older preparation result; stale callbacks cannot launch.
4. Local and installed paths retain their current immediate-versus-pending behaviour.
5. A page-ready callback with no pending launch does not initiate a session.
6. A failed provider preparation returns to the library and does not leave the session marked active.
7. A save-to-device failure does not clear or stop the active provider session.
8. Only one source-specific active target can exist at a time, and the active library ID always belongs to that target.

## Provider readiness fix — implemented

The provider path now uses `PlayerReadyLaunchQueue<ProviderSession>`:

- `launchStagedSession()` retains the active provider-session metadata, then submits the session to the queue.
- If `playerReady` is true, the session dispatches immediately.
- If the page is not yet ready, the queue retains the pending target; `handlePlayerPageReady()` dispatches it once.
- Dispatch checks that the queued session is still the exact active session object, preventing a stale target from launching.
- A new provider/local/installed launch preparation clears any pending provider target. `returnToLibrary()` and `onDestroy()` also clear it.
- The original generation counters and Save to library metadata remain unchanged.

The queue's JUnit tests cover delayed dispatch, immediate dispatch, exactly-once behaviour, replacement by a newer target, cancellation and clearing an older pending target when a newer target is immediately dispatched.

This closes the inconsistency identified above at the dispatch boundary. It does not yet replace the broader activity state fields, nor does it prove full end-to-end behaviour on a physical Android device. The Android Gradle test job is being used to compile and run these tests.

## Provider install coordination — implemented

The non-UI acquisition/install sequence now lives in `ProviderInstallCoordinator`:

- The activity still owns the progress dialog, duplicate-install guard, generation token, cancellation source and UI refresh.
- The coordinator invokes the provider package loader with progress, cancellation and large-download approval callbacks.
- It checks cancellation after package acquisition, then calls the existing transactional `InstalledGameInstaller`.
- It deletes package files marked `deleteAfterUse` in a `finally` block, including cancellation and install-failure paths. Cached package sources remain when `deleteAfterUse` is false.
- `ProviderInstallCoordinatorTest` covers successful install/cleanup, cancellation after acquisition, retention of cached input, and cleanup after install failure.

This extraction intentionally leaves provider-specific acquisition and the Android progress/approval UI in `MainActivity`. It does not duplicate archive validation or the installer's atomic file/index handling.
