# Dos4All agent instructions

- The product is one universal Android game-library application, not a
  per-game APK generator. Keep one stable app identity and store game metadata,
  versions, saves, and downloaded bundles as per-game library data.
- Keep provider/catalogue logic separate from the emulator backend. Providers
  must declare search, metadata, art, launch, download/cache, and rights
  capabilities explicitly.
- Use documented public APIs, supported integrations, user-selected local
  files, or explicit permission. Do not scrape around blocked paths or missing
  APIs. Preserve provider/source attribution. Record rights fields the provider
  actually supplies, but do not treat unknown rights as an acquisition block
  and do not assert that an item is licensed. The user audits game-content
  rights and identifies unlicensed items.
- Do not bundle/commit commercial game binaries, BIOS files, game saves, or
  unlicensed sample assets. Tests use synthetic or explicitly redistributable
  fixtures. Unknown content rights do not disable acquisition of a publicly
  accessible provider item. Do not bypass provider access restrictions.
- Do not modify files below `upstream/whereq-dosbox/` for project features.
  Keep the verified source/provenance unchanged; consider WhereQ only as an
  optional native backend after an evidence-based comparison with js-dos.
- Package js-dos and all required worker/WebAssembly assets locally. Runtime
  launch must work offline without silently reaching a CDN. Follow GPL-2.0
  source, notice, and corresponding-source obligations for distributed builds.
- Preserve full `.jsdos` startup configuration and embedded touch definitions.
  Report unsupported bundles/settings clearly; do not perform silent
  per-game conversion or invent metadata/popularity.
- Keep downloaded bundle cache and per-game save data separate. Deleting cache
  must not delete user saves unless explicitly requested.
- Add focused tests for provider parsing, bundle validation, controls,
  persistence, and storage policies. Verify physical-device behavior only when
  actually tested; distinguish it from emulator results.
- Record real benchmark evidence with tool versions, host, ABI, and device
  type. Never infer performance from compilation.
- Do not add a per-game APK generator or standalone Windows GUI. The product is
  one universal Android library application.
- Commit only verified milestones. Include the
  `Co-authored-by: Copilot App <223556219+Copilot@users.noreply.github.com>`
  trailer unless the user asks otherwise.

## Working-tree and Git safety

- Inspect git status --short --branch before editing. Treat every existing
  modification and untracked file as user-owned unless the task establishes
  otherwise. Do not use git clean, reset, checkout-overwrite, or broad
  staging (git add -A / git add .) to make a working tree convenient.
- Stage only files required for the requested change. Preserve unrelated
  source edits, tests, screenshots, game bundles, diagnostics and temporary
  files. Do not delete or rewrite user data as cleanup.
- Run git diff --check and inspect the staged diff before committing.
  Confirm the branch and remote state after a push; never claim a push worked
  unless the command result confirms it.
- Respect more specific AGENTS.md files in subtrees. In particular, the
  emulator source/build subtree has its own lint and Node/browser test rules.

## Android player and session lifecycle

- Dos4All uses one Android activity and reuses its player WebView between
  games. Treat JavaScript module variables and DOM controls as WebView-lived
  state, not automatically as per-game state.
- A new launch must await the previous stop(true) path and abort if that
  stop reports that its launch generation was superseded. Only after a
  successful stop, reset every transient per-game flag and control state
  before exposing the next game. This includes closingGame, the Close game
  button disabled property and its Close game / Closing… label.
- Keep the native returnToLibrary() and JavaScript player stop() lifecycle
  coordinated. The native path hides the player and returns to the library;
  the player stop path releases input, settles pending save work, attempts
  bounded DOS-file persistence, stops js-dos and clears active-session state.
  Generation checks must prevent an older asynchronous stop from clearing a
  newer launch.
- Save and shutdown waits must remain bounded. Report save/shutdown failures
  honestly; do not claim files were persisted without a successful result.
  Returning to the catalogue must not be blocked indefinitely by a worker.
- Pause-menu Closing… is a transient hand-off status, not a persistent game
  state. It must not leak into a later launch when the WebView is reused.
  Closing a game is not an emulator save state; preserve the distinction
  between DOS filesystem changes and emulator memory/CPU state.
- Keep downloaded .jsdos bundle cache, game metadata and per-game DOS saves
  in their separate stores. Stopping or removing an installed bundle must
  not delete saves unless the user explicitly requests it.

## Launcher and player UI invariants

- Read `documentation/UI_STYLE_GUIDE.md` before changing visible UI. Reuse its typography roles, semantic palette tokens, dimensions and frame treatments; do not invent one-off sizes or colours without documenting their role. Update the guide and `tests/ui-style-guide.test.mjs` whenever those values or the theme scaling rules change.

- Choose the initial eXoDOS game from the already sorted and filtered visible
  catalogue, not from provider index order. Apply the initial selection and
  controller/keyboard focus once after the first usable catalogue list is
  available; later refreshes must not steal the user's selection or focus.
- When selection refreshes rebuild game-detail views, reapply the shared DOS
  theme to recreated action buttons. Test the refresh path, not only the
  initial render, so native square button backgrounds cannot reappear.
- Loading completion should prefer an observed non-black first frame. Any
  timeout fallback must be generation-guarded and must not enable touch or
  gameplay controls before a real frame has been observed.
- Keep controller and keyboard navigation semantics consistent with touch.
  Release held keys, pointers, mouse buttons and joystick state on pause,
  focus loss, disconnect, mode changes, stop and launch transitions.

## Verification and device deployment

- For JavaScript player changes, run node --check on changed runtime files
  and focused Node regression tests. Add tests for lifecycle regressions,
  including reused-WebView transitions between consecutive game sessions.
- For Android changes, run JVM unit tests and assemble the debug APK:
  :app:testDebugUnitTest :app:assembleDebug. Ensure ANDROID_HOME and
  ANDROID_SDK_ROOT point to the installed SDK when Gradle has no
  local.properties SDK path. Keep runtime asset verification enabled.
- Install development APK updates in place with adb install -r. Never
  uninstall the app, clear package data, or reset app storage to work around
  an install/test problem unless the user explicitly authorizes data loss.
- Distinguish source-level assertions, headless browser tests, Android
  emulator checks and physical Retroid/device checks. Say exactly which
  environment was tested. A build passing is not runtime or gameplay proof.
- If a broader browser suite fails before reaching the changed behavior due
  to an unrelated fixture/setup error, report that blocker accurately and
  retain a focused regression test for the changed behavior; do not describe
  the broader suite as passing.

## Documentation maintenance

- Update the user guide when visible controls, save/close behavior or other
  user-facing workflows change. Update ARCHITECTURE.md for lifecycle,
  storage and subsystem invariants, and CHANGELOG.md for verified changes.
- Document actual behavior, including asynchronous and failure paths. Do not
  claim that a save, install, launch or physical-device test succeeded unless
  its result was observed. Keep unresolved limitations explicit.
