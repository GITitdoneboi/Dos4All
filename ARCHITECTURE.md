# Architecture

```mermaid
flowchart LR
    A[Directory or ZIP] --> D[Importer pipeline]
    B[.jsdos bundle] --> D
    C[DOSBox config] --> D
    D -->|manifest, assets, incompatibilities| P[APK packager]
    K[Control profile] --> P
    G[Game profile] --> P
    U[WhereQ-DOSBox upstream] --> R[DOS2Android Android runtime]
    R --> P
    P --> O[Unique signed APK]
    O --> E[Offline standalone install]
    E --> S[Private persistent game data and saves]
```

## Boundary

`upstream/whereq-dosbox` is immutable within the milestone. Project-owned Android
code belongs in `android-runtime/`; it will link to or stage the pinned native
library while retaining WhereQ's GPL obligations. Browser `.jsdos` support is
an import translation concern, not a mandate to embed js-dos at runtime.

## Packaging model

Each game build will receive:

- a unique Android application ID;
- unique display name, icon, version metadata, and catalog ID;
- a copy of the authorized game payload inside that APK;
- a validated DOSBox launch definition;
- a JSON control profile;
- a private persistent save location derived from the unique package ID;
- signing, verification, and build-report artifacts.

An incompatibility is an explicit, structured report. The packager must not
silently drop unsupported images, missing executables, unsupported DOSBox
features, paths outside the game root, or unknown `.jsdos` metadata.

## Future runtime responsibilities

The runtime layer will add standalone startup, metadata injection, pause and
settings UI, save-state controls, and normalized touchscreen adapters around
WhereQ's native entry points. The emulator core itself remains upstream.
