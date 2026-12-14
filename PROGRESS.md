# DOS2Android progress

The sequence below is the source of truth. No stage is considered complete until
its verification and persistent commit evidence exist.

1. **Research and inspect — complete for baseline selection.** WhereQ-DOSBox,
   js-dos, DOS.Zone, DOS Browser Player, and DOSBox Pure were inspected.
2. **Clean upstream ARM64 baseline — complete.** ARM64 compilation, clean
   replay, original APK build, unit tests, APK signature, and x86_64 emulator
   execution are verified and committed as the baseline milestone.
3. **Standalone game mode — initial path implemented, still in progress.**
   A synthetic DOS batch game was packaged into a unique, signed debug APK.
   The universal APK contains ARM64 and x86_64 libraries. On an Android 13
   Retroid Pocket 6 and an x86_64 emulator, logs show the embedded game
   installing on first launch, DOSBox loading its configuration, and the SDL
   first frame. The notification permission prompt appeared after startup and
   was left unanswered.
4. **First game APK — blocked on distribution rights.** The requested Alien
   Carnage page calls the release freeware, but its
   [linked license](https://www.classicdosgames.com/files/licenses/Alien_Carnage_Freeware_License.txt)
   says game materials may not be used in other projects. Do not embed that
   release unless the rightsholder authorizes this use; a synthetic game
   remains the current packaging smoke test.
5. **Touchscreen controls — initial profile defaults applied.** The selected
   JSON profile seeds each generated game's initial WhereQ touch mode, D-pad,
   and relative-mouse sensitivity; a Retroid run verified `POINT`/`WASD`
   preferences. Custom coordinate transformations and remaining mapping
   declarations are not interpreted yet.
6. **`.jsdos` importer — initial ZIP-normalization tests pass; format coverage
   remains incomplete.** Actual user bundles have not yet been validated.
7. **Automated Windows CLI packaging — initial debug path verified.** Package
   metadata, app label, signature, unit tests, and build report were checked
   for a synthetic game. Release signing has not been tested.
8. **Additional game tests — not started.**
9. **Separate Windows GUI — initial implementation added.** Tkinter selects
   inputs, profile and ABIs, and invokes the CLI; GUI interaction has not yet
   been exercised in a visible Windows session.
10. **Optimization and benchmarks — not started.**
