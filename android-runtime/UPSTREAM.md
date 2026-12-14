# Optional native reference: upstream and divergence

`template/` is derived from the Android application module in WhereQ-DOSBox
commit `1c9a6f995a238fd64666422f52660e9efc48edd6`, licensed GPL-2.0. Its
original source tree is retained separately at `../upstream/whereq-dosbox`.
The original GPL text and notices are under `template/app/src/main/assets/`.

This template is retained for optional native-backend comparison only; the
current Dos4All app does not build from it.

Historical runtime divergences from that upstream are:

1. `app/build.gradle` accepts generated application ID, version, and native ABI
   properties while retaining the `com.whereq.dosbox` code namespace required
   by the JNI exports.
2. `WhereqDosboxActivity` formerly installed a bundled `game.zip` into
   app-private storage and applied validated DOSBox configuration and touch
   defaults. This behavior belongs to the retired per-game generator branch
   and is not part of Dos4All.
3. Package-generated app labels, source links, and privacy links point to the
   DOS2Android project. The upstream privacy test is adapted because its
   repository-root assumptions do not hold for this runtime-only template;
   the replacement checks offline permission and the DOS2Android policy link.
4. The notification permission request is deferred until the SDL window gains
   focus so a first-run system prompt cannot preempt bundled-game startup.
5. Trailing whitespace and extra end-of-file blank lines in copied template
   files are normalized; no emulator logic is changed by this cleanup.

The pinned emulator sources are never patched. Do not treat this template as
the current product build path.
