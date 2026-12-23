# Dos4All 1.1.2

Hotfix release for startup artwork callback safety, catalogue responsiveness and eXoDOS filtering.

## Android package

- Application ID: `com.dos4all.library`
- Version code: `5`
- Version name: `1.1.2`
- Minimum Android version: Android 8.0 (API 26)
- APK: `Dos4All-1.1.2.apk`
- APK SHA-256: `3bf10ac4e3027d54de959b4171cd9a010c74fed914ed03a9a8b95c4365c4cbbf`
- Signing certificate SHA-256: `bce2c00b7bf39c859e0437d89c9caf70e4bd9979a9af12ea1684ec37e4c680ea`
- Signing: production RSA-3072 certificate matching releases 1.1.0 and 1.1.1; APK Signature Scheme v2 and v3 verified.

## What's changed

- Fix the startup crash caused by artwork scanning accessing `localGamesScroll` before the local catalogue view was initialised. Defer and cancel scroll callbacks safely across Activity teardown.
- Restrict artwork scans for classic, Archive, eXoDOS and local grids to binary-searched visible/near-viewport child ranges. Track near-viewport artwork targets and release provider bitmaps as they leave that range.
- Add an eXoDOS publisher filter alongside genre, year and compatibility. Publisher options are sourced from the description archive, deduplicated and sorted. Publisher selection composes with search, genre, year and compatibility/favourites.
- Parse the shared eXoDOS description XML once to build publisher and genre indexes instead of looking up the same cached map once per game.
- Move RGB Classic filtering, favourites/compatibility/year matching and sorting to the background catalogue executor, with stale-result protection.
- Render RGB Classic in 60-item pages and append subsequent pages in place in table/grid modes, including D-pad page extension.
- Keep thumbnail delivery guarded against detached targets and a destroyed Activity.

## Verification

- Node regression suite: 115 passed, 0 failed; 8 tests skipped because disposable browser/emulator fixtures were not configured.
- Android JVM unit tests: passed (`:app:testDebugUnitTest`).
- Release build: passed (`:app:assembleRelease`); package metadata verified as `com.dos4all.library`, version code 5, version name 1.1.2, minimum SDK 26.
- APK signature: verified with Android SDK `apksigner`; signing certificate matches the production 1.1.0/1.1.1 identity.
- Retroid Pocket 6: upgraded in place from 1.1.2 test build, no uninstall or data reset. Startup had no crash/ANR; eXoDOS initial preparation took 33 ms off-main in the final build.
- RGB Classic: 376-entry filter/sort preparation took 6 ms off-main. The UI initially rendered 60 games; subsequent 60-item appends took 23 ms and 21 ms. Repeated scrolling/appending produced no logged skipped-frame or thumbnail-scan warnings; `dumpsys activity lastanr` reports no ANR since boot.
- eXoDOS Publisher filter: description index populated 7,662 publisher values across 7,666 entries; selecting `-MWD- Software` filtered the catalogue to one matching game and the details pane showed the publisher.

No commercial games or MT-32 ROM files are included.
