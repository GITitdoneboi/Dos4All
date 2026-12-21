# Player session state audit

**Reviewed:** 2026-12-21
**Scope:** Android activity launch, readiness, lifecycle and provider-staging state.
**Status:** Analysis only. No session lifecycle code changed by this audit.

## Summary

The current activity represents a player session using several nullable objects and independent booleans. Local and installed launches explicitly queue their launch request until the WebView reports that the player page is ready. Provider-staged launches do not use the same readiness gate: `launchStagedSession()` calls `evaluateJavascript()` immediately.

Because the WebView is created and begins loading asynchronously during `onCreate()`, a provider download that completes before the initial player page finishes loading may attempt to call `window.Dos4AllPlayer.launch()` too early. This is a race condition to reproduce and test, not yet a confirmed user-visible failure.

## Current state inventory

| Field | Current role | Notes |
|---|---|---|
| `activeGame` | Active local-library game | Used for title, ID, library state and `isPlaying()`. |
| `pendingGame` | Local game waiting for player readiness | Set by `playGameReady()`; cleared by `launchPendingGame()`. |
| `activeInstalled` | Active installed-provider game | Used for active title, ID and `isPlaying()`. |
| `pendingInstalled` | Installed game waiting for player readiness | Set by `playInstalledReady()`; cleared by `launchPendingInstalled()`. |
| `activeProviderSession` | Provider-staged game and its install metadata | Set by `launchStagedSession()`; used by the JS bridge's Save to library action. |
| `activeHostedGame` | Broad “hosted launch/player active” flag | Set before provider preparation completes, so it is not strictly an “emulation is running” flag. It also makes `isPlaying()` true while a provider download is in progress. |
| `playerReady` | Initial player page has completed loading | Set by the WebView page-finished callback. It is not reset because the WebView is created once per activity. |
| `stagedLocalUrl` | Optional session-bundle URL for selected local audio assets | Cleared before local preparation and on return to library. |
| `hostedLoadGeneration` | Cancellation/stale-result token for local and provider launch preparation | Incremented on a new operation, return to library and activity destruction. |
| `installGeneration` | Cancellation/stale-result token for Save to device | Separate from player launch generation. |
| `savingGameId` | Current Save to device operation | This is installation progress, not an emulator save operation or active player session. |

### Legacy hosted-page path

A source-wide reference audit found no assignment that gives a non-null value to `pendingHostedLaunch`, no assignment setting `pendingHostedGame` to true, and no non-null assignment to `hostedArchive` or `hostedArchiveName`. The associated `launchPendingHostedGame()` method is therefore not reachable through the current native flow.

The old `/hosted/` asset handler and JavaScript `launchHosted()` wrapper remain, but current provider play flows prepare a complete bundle, stage it under `/sessions/`, and use `launchStagedSession()`. Treat the old path as a cleanup candidate only after the readiness fix and its regression tests are in place; it is deliberately not removed in this change.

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
3. `launchStagedSession()` records the launch, sets `activeProviderSession`, marks the hosted game active, clears the local/installed state, and calls `player.evaluateJavascript()` immediately.
4. Unlike the local and installed paths, this method does not check `playerReady` and does not queue a pending provider session for the page-finished callback.

**Risk:** if provider preparation finishes before the first `player.html` load has completed, the JavaScript launch expression may run before `window.Dos4AllPlayer` exists. The expression uses a guard, so this could fail silently and leave the activity displaying the loading state. The timing window may be uncommon, but the paths are inconsistent and should be made consistent.

## Other lifecycle coordination

- `returnToLibrary()` increments `hostedLoadGeneration`, requests player stop, hides the WebView, clears active/pending session fields, clears `stagedLocalUrl`, and returns to the library.
- `onDestroy()` marks the activity destroyed, increments the launch/install generations, stops the player and destroys the WebView.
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

