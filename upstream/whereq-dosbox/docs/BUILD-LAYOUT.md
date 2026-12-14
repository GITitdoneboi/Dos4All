# Build layout — where the source lives and where the outputs land

WhereQ-DOSBox is a **hybrid tree**: a vendored C/C++ emulator core (DOSBox,
built with CMake/autotools) plus an Android app (Kotlin + AndroidX, built with
Gradle). The native core compiles to a per-ABI `libdosbox.so`, which the Gradle
app then packages into the APK. This doc is the map: what each directory is
for, which tool writes it, and the one place each build artifact lands.

See also [`BUILDING.md`](../BUILDING.md) for the build toolchain in detail,
[`docs/releases/README.md`](releases/README.md) for the release notes, and
[`downloads/README.md`](../downloads/README.md) for the published APKs.

---

## The one rule that shapes everything: upstream stays pristine at the root

The DOSBox core (`src/`, `include/`, `visualc_net/`, `scripts/`, `docs/` of
upstream origin) is **vendored verbatim at the repo root** so a future DOSBox
re-import stays a clean subtree operation. Everything the port adds lives in its
**own top-level directory** — never mixed into the upstream dirs. That is why
the build outputs do **not** go under `src/`, and why there is a top-level
`build/` rather than an in-source one.

```
WhereQ-DOSBox/
├── src/ include/ visualc_net/ scripts/   vendored upstream DOSBox (do not reorganize)
├── android/      the Gradle app + the CMake/NDK native build (port-owned)
├── native/       desktop-Linux baseline build of the core (proves it builds unpatched)
├── bench/        CPU-core throughput probe
├── toolchain/    rootless dev toolchain (sources env.sh; vendored .debs -> local sysroot)
├── third_party/  SDL2 sources (fetched, gitignored)
├── examples/     example game bundles (the committed .zip is shippable; build/ under each is not)
├── resources/    the launcher icons and the app's images
├── bin/          build.sh (the single entry point), release.sh
├── docs/         project docs (this file, TECHNICAL-REFERENCE.md, USER-GUIDE.md, …)
├── downloads/    the release APK is published from GitHub Releases, not from here
├── keys/         signing keystores — gitignored, OUTSIDE the build trees
├── build/        ← generated: native/desktop/SDL2 + the per-ABI libdosbox.so
└── android/**/build/  ← generated: the Gradle app (the canonical APK)
```

---

## Two generated trees, one job each

There are two `build` directories. This is deliberate — they are produced by two
different build systems — but each has a **single, non-overlapping purpose**, and
no artifact is duplicated between them.

### 1. `build/` — the native / desktop / toolchain tree

Written by `bin/build.sh` and the scripts it drives (`native/build-native.sh`,
`android/build-android.sh`, `android/build-sdl2.sh`). It holds everything the
**C/C++ side** produces. Gitignored as `/build/`.

| Path | Produced by | What |
|---|---|---|
| `build/install/bin/dosbox` | `native` | desktop-Linux baseline binary |
| `build/native/` | `native` | desktop CMake build tree |
| `build/sdl2/<abi>/` | `android` | SDL2 static install prefix, per ABI |
| `build/sdl2-build/<abi>/` | `android` | SDL2 CMake build tree, per ABI |
| **`build/android/<abi>/libdosbox.so`** | `android` | **the native library — the handoff to Gradle** |
| `build/apk/`, `build/apk-work/` | `apk --legacy-apk` | output of the **legacy** no-Gradle APK path only |
| `build/bench/` | bench | benchmark build |

`build/android/<abi>/libdosbox.so` is the seam between the two trees: the native
build writes it here, and the Gradle app stages it from here (see
`android/app/build.gradle` → `stageNativeLibs`). CI uploads/downloads it between
jobs by this exact path, so **do not move it.**

> The legacy `build/apk/` is the one thing under `build/` that is an *app*
> output. It exists only for the `--legacy-apk` javac path (which cannot compile
> Kotlin and is kept for native-only/emergency use). The canonical APK comes from
> Gradle — see below.

### 2. `android/build/` + `android/app/build/` — the Gradle tree

Gradle's own build directories (AGP defaults, kept at the default location so
Android Studio and the AGP tooling work with zero configuration). Gitignored as
`/android/build/` and `/android/app/build/`. This is the **one home of the
packaged app**:

| Path | What |
|---|---|
| `android/app/build/outputs/apk/<type>/app-<type>.apk` | the canonical APK — **the artifact that ships** |
| `android/app/build/generated/jniLibs/<abi>/libdosbox.so` | the native lib, staged in from `build/android/` |

**There is no App Bundle here.** WhereQ-DOSBox is not published through Google
Play: the release artifact is the **APK**, published as a GitHub Release asset
by the release workflow (`.github/workflows/release.yml`). So there is no
`outputs/bundle/`, no `bin/build.sh bundle` target, and no AAB to de-duplicate
against the APK — the Gradle output above is the single source of truth, and CI
reads it directly.

---

## `keys/` — signing material, kept out of the build trees

Keystores live in `keys/`, **not** under `build/`, so that `clean` (which wipes
`build/`) can never delete a signing key. Nothing in `keys/` is committed except
its `README.md`; the repo-wide `.gitignore` ignores `keys/*` and lets the
README back in. See [`keys/README.md`](../keys/README.md).

A release build is signed with the **production key**, and losing it means the
app can no longer be updated in place — a new key is a new signature, and
Android refuses the upgrade. Keep a backup of the keystore **and** of its
password.

---

## The build commands (all through `bin/build.sh`)

`bin/build.sh` sources `toolchain/env.sh` and delegates each step to the script
that owns it:

```
bin/build.sh doctor      report the toolchain + build-tree + signing state
bin/build.sh bootstrap   fetch SDL2 + build the rootless toolchain
bin/build.sh native      desktop baseline   -> build/install/bin/dosbox
bin/build.sh android     native libraries   -> build/android/<abi>/libdosbox.so
bin/build.sh apk         canonical APK      -> android/app/build/outputs/apk/
bin/build.sh all         bootstrap + native + android + apk
bin/build.sh clean       remove BOTH generated trees (keeps toolchain, SDL2, keys/)
bin/build.sh distclean   clean + remove the toolchain and the fetched SDL2
```

The dependency flow:

```
bootstrap ──> toolchain/sysroot + third_party/SDL2
                      │
   native  <──────────┤ (desktop baseline, optional)
                      │
   android ───────────┴──> build/android/<abi>/libdosbox.so
                                     │  (staged by Gradle)
   apk ───────────────────────────────┴──> android/app/build/outputs/apk/
```

`clean` removes **both** trees (`build/` and the Gradle `android/**/build/`), so a
single `bin/build.sh clean` leaves only sources, the toolchain, the fetched SDL2,
and `keys/`.

---

## What is and isn't in git

Everything generated is gitignored; the sources that reproduce it are tracked.

| Gitignored (generated) | Tracked (source) |
|---|---|
| `/build/`, `/android/build/`, `/android/app/build/` | `bin/`, `android/` scripts + Gradle config, `src/`, `native/` |
| `/android/app/src/main/jniLibs/` (staged libs) | `android/CMakeLists.txt`, `android/build-*.sh` |
| `*.keystore`, `*.jks`, `/android/keystore.properties`, `keys/*` | `keys/README.md` |
| `/third_party/SDL2-*/`, `/toolchain/{pkgs,sysroot}/` | `third_party/fetch-sdl2.sh`, `toolchain/bootstrap-sysroot.sh` |
| `downloads/*.apk` (release artifacts go to GitHub Releases) | `downloads/README.md` |
| `examples/*/build/` | `examples/*/dist/*.zip` (the shippable bundle) |
