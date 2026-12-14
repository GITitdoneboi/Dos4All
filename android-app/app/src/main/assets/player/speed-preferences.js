// Per-game emulated CPU speed overrides. "original" keeps the game's own DOSBox
// configuration; other modes are applied as js-dos backend events after start.
const keyPrefix = "dos4all-cpu-speed:";

export const speedModes = Object.freeze({
  original: { label: "Original (game config)", events: [] },
  "386": { label: "386 · fixed 8000 cycles", events: ["auto_adjust:0", "cycles:8000"] },
  "486": { label: "486 · fixed 20000 cycles", events: ["auto_adjust:0", "cycles:20000"] }
});

function storageKey(gameId) {
  if (typeof gameId !== "string" || gameId.length === 0) {
    throw new TypeError("A game identifier is required for speed preferences.");
  }
  return `${keyPrefix}${encodeURIComponent(gameId)}`;
}

export function readSpeedPreference(storage, gameId) {
  const mode = storage.getItem(storageKey(gameId));
  if (mode === "max") return { mode: "original", disabledMax: true };
  return {
    mode: mode !== null && Object.hasOwn(speedModes, mode) ? mode : "original",
    disabledMax: false
  };
}

export function writeSpeedMode(storage, gameId, mode) {
  if (!Object.hasOwn(speedModes, mode)) throw new Error("The CPU speed setting is invalid.");
  const key = storageKey(gameId);
  if (mode === "original") storage.removeItem(key);
  else storage.setItem(key, mode);
}

/**
 * Returns the backend events needed to switch to [mode]. Returning to "original"
 * mid-game restores the cycles that the game's configuration was running with.
 */
export function speedEvents(mode, originalCycles) {
  if (!Object.hasOwn(speedModes, mode)) throw new Error("The CPU speed setting is invalid.");
  if (mode !== "original") return [...speedModes[mode].events];
  if (!Number.isFinite(originalCycles) || originalCycles <= 0) return [];
  return ["auto_adjust:0", `cycles:${Math.round(originalCycles)}`];
}
