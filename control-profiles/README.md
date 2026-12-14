# Control profiles

`default.json` is packaged into the app and defines an optional virtual
keyboard fallback. Complete `.jsdos` bundles retain their own js-dos control
layers, which the app does not replace. Add a profile mode only when its input
mapping is implemented and covered by tests; direct-touch geometry, paddle,
relative-mouse overrides, and gamepad remapping remain future work.
