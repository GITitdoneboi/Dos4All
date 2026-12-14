# Android runtime upstream and divergence

`template/` is derived from the Android application module in WhereQ-DOSBox
commit `1c9a6f995a238fd64666422f52660e9efc48edd6`, licensed GPL-2.0. Its
original source tree is retained separately at `../upstream/whereq-dosbox`.
The original GPL text and notices are under `template/app/src/main/assets/`.

The template's only runtime divergences are:

1. `app/build.gradle` accepts generated application ID, version, and native ABI
   properties while retaining the `com.whereq.dosbox` code namespace required
   by the JNI exports.
2. `WhereqDosboxActivity` installs the packager's embedded `game.zip` into the
   app-private game library once on first launch, then launches it in that same
   DOSBox boot. It also applies validated DOSBox config overrides and seeds
   the game's touch mode, D-pad, and relative-mouse sensitivity from the
   profile's `runtimeDefaults`.
   Installation failures are shown in the UI and logged.
3. Package-generated app labels, source links, and privacy links point to the
   DOS2Android project. The upstream privacy test is adapted because its
   repository-root assumptions do not hold for this runtime-only template;
   the replacement checks offline permission and the DOS2Android policy link.
4. The notification permission request is deferred until the SDL window gains
   focus so a first-run system prompt cannot preempt bundled-game startup.
5. Trailing whitespace and extra end-of-file blank lines in copied template
   files are normalized; no emulator logic is changed by this cleanup.

Generated applications copy this template into a per-build working directory.
The pinned emulator sources are never patched.
