# Control profiles

`default.json` is packaged into the app and defines an optional virtual
keyboard fallback and a direct-touch mouse mode. The pointer mode maps touches
through the letterboxed game viewport, sends mouse motion/click/drag events,
and converts a stationary long press to a right click. Complete `.jsdos`
bundles retain their own js-dos control layers, which the app does not replace.
The selected keyboard/pointer fallback mode is persisted separately for each
local game. Paddle profiles and relative-mouse tuning remain future work.

`catalogue.json` is a versioned offline snapshot of RGB Classic Games online
identifiers. The app matches provider IDs, never game titles; local imports
and games not in the snapshot have unknown controls. An `unknown` entry is not
a researched mapping. A `documented` entry identifies sources and their
limitations, documented DOS keys and separate suggested controller bindings.
Doom's recommendation is based on the DOS 1.8 manual and published Linux Doom
defaults; the provider's DOS 1.9 release has not been independently checked
and game configuration can change bindings. SkyRoads has only an unsourced
secondary account, so it remains unknown. Other entries have no source-backed
recommendation.

The player uses an existing per-game mapping first, otherwise the suggested
game profile if enabled, otherwise the editable global default. Profile
recommendations only override their listed inputs. The Gamepad screen displays
the selection and evidence; Reset to default discards the per-game mapping and
disables the recommendation, while Use game recommendation opts back in.
Editing creates a per-game mapping. The snapshot is bundled locally and
requires an app update to change; the app does not fetch profiles from GitHub
at runtime. Invalid or unavailable profile data is reported in Gamepad
settings and falls back to saved mappings or the global default.
