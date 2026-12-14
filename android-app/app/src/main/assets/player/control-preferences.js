const keyPrefix = "dos4all-control-mode:";
const modes = new Set(["keyboard", "pointer"]);

function storageKey(gameId) {
  if (typeof gameId !== "string" || gameId.length === 0) {
    throw new TypeError("A game identifier is required for control preferences.");
  }
  return `${keyPrefix}${encodeURIComponent(gameId)}`;
}

export function readControlMode(storage, gameId) {
  const mode = storage.getItem(storageKey(gameId));
  if (mode === null) return null;
  if (!modes.has(mode)) throw new Error("The saved control override is invalid.");
  return mode;
}

export function writeControlMode(storage, gameId, mode) {
  const key = storageKey(gameId);
  if (mode === null) {
    storage.removeItem(key);
    return;
  }
  if (!modes.has(mode)) throw new Error("The control override is invalid.");
  storage.setItem(key, mode);
}
