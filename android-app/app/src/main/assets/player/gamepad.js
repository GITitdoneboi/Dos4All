export const gamepadInputs = [
  ["key:19", "D-pad up", 265], ["key:20", "D-pad down", 264],
  ["key:21", "D-pad left", 263], ["key:22", "D-pad right", 262],
  ["key:96", "A", 32], ["key:97", "B", 341], ["key:98", "C", 67],
  ["key:99", "X", 342], ["key:100", "Y", 340], ["key:101", "Z", 90],
  ["key:102", "L1", 81], ["key:103", "R1", 69],
  ["key:104", "L2", 90], ["key:105", "R2", 88],
  ["key:106", "Left stick press", 67], ["key:107", "Right stick press", 86],
  ["key:108", "Start", 257], ["key:109", "Select", 256], ["key:110", "Mode", null],
  ["axis:lx-", "Left stick left", 263], ["axis:lx+", "Left stick right", 262],
  ["axis:ly-", "Left stick up", 265], ["axis:ly+", "Left stick down", 264],
  ["axis:hx-", "Hat left", 263], ["axis:hx+", "Hat right", 262],
  ["axis:hy-", "Hat up", 265], ["axis:hy+", "Hat down", 264],
  ["axis:rx-", "Right stick left", 65], ["axis:rx+", "Right stick right", 68],
  ["axis:ry-", "Right stick up", 87], ["axis:ry+", "Right stick down", 83],
  ["axis:lt+", "Left trigger", 90], ["axis:rt+", "Right trigger", 88]
];

export const keyChoices = [
  [null, "Unmapped"], [256, "Escape"], [257, "Enter"], [258, "Tab"],
  [259, "Backspace"], [32, "Space"], [340, "Shift"], [341, "Ctrl"], [342, "Alt"],
  [265, "Up"], [264, "Down"], [263, "Left"], [262, "Right"],
  ...Array.from({ length: 26 }, (_, index) => [65 + index, String.fromCharCode(65 + index)]),
  ...Array.from({ length: 10 }, (_, index) => [48 + index, String(index)]),
  ...Array.from({ length: 12 }, (_, index) => [290 + index, `F${index + 1}`])
];

const inputIds = new Set(gamepadInputs.map(([id]) => id));
const validKeys = new Set(keyChoices.map(([key]) => key));
const storagePrefix = "dos4all-gamepad-map:";
const defaultStorageKey = "dos4all-gamepad-default";

function storageKey(gameId) {
  if (typeof gameId !== "string" || !gameId) throw new Error("A game identifier is required.");
  return storagePrefix + encodeURIComponent(gameId);
}

function readSavedMapping(storage, key) {
  const raw = storage.getItem(key);
  const saved = raw === null ? {} : JSON.parse(raw);
  if (!saved || typeof saved !== "object" || Array.isArray(saved) ||
      Object.entries(saved).some(([id, value]) =>
        (id !== "key:23" && !inputIds.has(id)) || !validKeys.has(value))) {
    throw new Error("The saved gamepad mapping is invalid.");
  }
  return saved;
}

export function readDefaultGamepadMapping(storage) {
  const saved = readSavedMapping(storage, defaultStorageKey);
  return Object.fromEntries(gamepadInputs.map(([id, , key]) =>
    [id, Object.prototype.hasOwnProperty.call(saved, id) ? saved[id] : key]));
}

export function readGamepadMapping(storage, gameId) {
  const defaults = readDefaultGamepadMapping(storage);
  const saved = readSavedMapping(storage, storageKey(gameId));
  return Object.fromEntries(gamepadInputs.map(([id]) =>
    [id, Object.prototype.hasOwnProperty.call(saved, id) ? saved[id] : defaults[id]]));
}

function validateMapping(mapping) {
  if (!mapping || typeof mapping !== "object" || Array.isArray(mapping) ||
      Object.keys(mapping).length !== gamepadInputs.length ||
      Object.entries(mapping).some(([id, key]) => !inputIds.has(id) || !validKeys.has(key))) {
    throw new Error("The gamepad mapping is invalid.");
  }
}

export function writeDefaultGamepadMapping(storage, mapping) {
  validateMapping(mapping);
  storage.setItem(defaultStorageKey, JSON.stringify(mapping));
}

export function writeGamepadMapping(storage, gameId, mapping) {
  validateMapping(mapping);
  storage.setItem(storageKey(gameId), JSON.stringify(mapping));
}

export function hasGamepadMapping(storage, gameId) {
  return storage.getItem(storageKey(gameId)) !== null;
}

export function resetGamepadMapping(storage, gameId) {
  storage.removeItem(storageKey(gameId));
}

export function resetDefaultGamepadMapping(storage) {
  storage.removeItem(defaultStorageKey);
}

export function axisDirections(axis, value, threshold = 0.5) {
  if (!["lx", "ly", "hx", "hy", "rx", "ry", "lt", "rt"].includes(axis) ||
      !Number.isFinite(value)) throw new Error("Invalid gamepad axis.");
  return [[`axis:${axis}-`, value < -threshold], [`axis:${axis}+`, value > threshold]];
}
