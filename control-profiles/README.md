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
and games not in the snapshot have no researched mapping. An `unknown` entry
has no recommended gamepad mapping, even if some mouse controls are known.
A `documented` entry identifies sources and their
limitations, documented DOS keys and separate suggested controller bindings.
Doom's recommendation is based on the DOS 1.8 manual and published Linux Doom
defaults; the provider's DOS 1.9 release has not been independently checked.
The 1993 Holiday Lemmings demo, Captain Comic revision 5, and Maddog Williams
profiles cite documentation in their respective provider release archives, as
do Castle Adventure, the Commander Keen 6 demo and Catacomb.
The Hexxagon shareware manual supports undo, redo and menu bindings; playing
the board still needs pointer input.
Hugo's House of Horrors movement uses tap-to-start and tap-to-stop arrows,
with typed commands. Jetpack's manual documents jetpack and phase-shifter
keys. Jump 'n Bump's partial profile covers one rabbit; inherited global
bindings may control another.
Abuse has a partial movement-only profile from the provider description.
The Micro Machines demo profile uses the provider's keyboard description;
the release's in-game help has not been independently checked.
Robbo, Alpha Man and Aspetra recommendations draw on their original release
instructions; note Robbo's Escape key restarts the level at a cost of a life.
Balloon Challenge, Body Blows, Brix, Bust-A-Move 2 and Capture the Flag
also have partial release-manual recommendations. Body Blows diagonals need
separate keys that its suggested controller directions do not send. Blind Wars
remains without a gamepad recommendation because its manual describes mouse
control.
Charlie the Duck, Crazy Shuffle, Crusher, Crusher Castle II, CyClones and both
Cybersphere releases have partial mappings from release manuals. CyClones
movement and Cybersphere paddle play still need separate mouse/keypad input;
Cybersphere's Escape key resets the game.
D/Generation, Dotso, Electro Man and Evasive Maneuvers have partial
release-manual profiles; D/Generation movement still needs numeric-keypad
input.
Recommendations can be incomplete and game settings can change bindings:
read each profile's evidence. SkyRoads has only an unsourced secondary account,
so it remains unknown. Other entries have no source-backed recommendation.

The optional `research` array records dated source checks and their scope.
Provider-page keyword screening is not a full manual search, and an entry
without research records has not yet been individually screened. Archive
references identify documentation without distributing the game files.

The player uses an existing per-game mapping first, otherwise the suggested
game profile if enabled, otherwise the editable global default. Profile
recommendations only override their listed inputs. The Gamepad screen displays
the selection and evidence; Reset to default discards the per-game mapping and
disables the recommendation, while Use game recommendation opts back in.
Editing creates a per-game mapping. The snapshot is bundled locally and
requires an app update to change; the app does not fetch profiles from GitHub
at runtime. Invalid or unavailable profile data is reported in Gamepad
settings and falls back to saved mappings or the global default.
