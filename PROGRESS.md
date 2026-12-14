# Dos4All progress

The single-app library scope and “Dos4All” name replace the earlier per-game
APK-generator plan. Previous verified baseline commits and optional native
research are preserved. Legacy packager/GUI code is not being extended.

1. **Research provider interfaces — complete.** Official js-dos docs, DOS.Zone
   public pages/robots rules, Internet Archive Search/Metadata APIs, and
   catalogue pages from ClassicReload, PlayDOSGames, and Classic DOS Games were
   checked. See `documentation/PROVIDER_COMPATIBILITY.md`.
2. **Inspect js-dos bundle/runtime source — complete.** js-dos 8.5.4 source at
   `f9ab5b3afc2f8bb748a8cd688d8d3603df270351` was inspected from an ignored
   research checkout. The `.jsdos` contract, in-memory editor launch, local
   runtime asset path, touch layers, and save hooks are recorded.
3. **Android library app with local js-dos WebView runtime — not started.**
   Provider UI must be independent of the player backend. No Dos4All APK exists
   yet.
4. **Launch an existing configured bundle — not started.** Use a licensed
   fixture; preserve its original `.jsdos` configuration and controls.
5. **First online provider — planned: Internet Archive APIs.** Search and
   metadata APIs are documented; per-item rights and bundle compatibility must
   gate acquisition/launch. DOS.Zone and other sites remain link-only pending
   supported catalogue interfaces and content permissions.
6. **Catalogue UI, filters, deduplication, and one-tap launch — not started.**
7. **Touch controls and per-game overrides — not started in the new app.**
8. **Permitted downloads, storage policy, and offline launch — not started.**
9. **Favourites, recents, and additional providers — not started.**
10. **UI/performance validation and optional native comparison — not started.**
11. **Signed installable Dos4All APK — not started.**

Research and licensing details are in `documentation/PROVIDER_COMPATIBILITY.md`
and `LICENSING.md`. Previous ARM64/Retroid and x86_64 evidence belongs to the
legacy WhereQ-based smoke app only; it is not evidence for the new WebView app.
