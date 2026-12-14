# Control profiles

`default.json` is packaged into the app and defines an optional virtual
keyboard fallback and a direct-touch mouse mode. The pointer mode maps touches
through the letterboxed game viewport, sends mouse motion/click/drag events,
and converts a stationary long press to a right click. Complete `.jsdos`
bundles retain their own js-dos control layers, which the app does not replace.
The selected keyboard/pointer fallback mode is persisted separately for each
local game. Paddle profiles, relative-mouse tuning, external gamepad remapping,
and per-button mapping overrides remain future work.
