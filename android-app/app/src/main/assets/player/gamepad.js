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
const profileDisabledPrefix = "dos4all-gamepad-profile-disabled:";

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

export function isGameProfileEnabled(storage, gameId) {
  storageKey(gameId);
  const value = storage.getItem(profileDisabledPrefix + encodeURIComponent(gameId));
  if (value !== null && value !== "1") throw new Error("The gamepad profile preference is invalid.");
  return value === null;
}

export function setGameProfileEnabled(storage, gameId, enabled) {
  storageKey(gameId);
  const key = profileDisabledPrefix + encodeURIComponent(gameId);
  if (enabled) storage.removeItem(key);
  else storage.setItem(key, "1");
}

export function readGamepadMapping(storage, gameId, profile = null) {
  const defaults = readDefaultGamepadMapping(storage);
  const saved = readSavedMapping(storage, storageKey(gameId));
  const recommendation = !hasGamepadMapping(storage, gameId) &&
    isGameProfileEnabled(storage, gameId) && profile?.status === "documented"
    ? profile.recommendation : {};
  return Object.fromEntries(gamepadInputs.map(([id]) =>
    [id, Object.prototype.hasOwnProperty.call(saved, id) ? saved[id]
      : Object.prototype.hasOwnProperty.call(recommendation, id) ? recommendation[id] : defaults[id]]));
}

const joystickStoragePrefix = "dos4all-gamepad-joystick:";

export function readJoystickEnabled(storage, gameId) {
  storageKey(gameId);
  const value = storage.getItem(joystickStoragePrefix + encodeURIComponent(gameId));
  if (value === null) return false;
  if (value !== "0" && value !== "1") throw new Error("The saved joystick preference is invalid.");
  return value === "1";
}

export function writeJoystickEnabled(storage, gameId, enabled) {
  storageKey(gameId);
  if (typeof enabled !== "boolean") throw new Error("Joystick preference must be a boolean.");
  storage.setItem(joystickStoragePrefix + encodeURIComponent(gameId), enabled ? "1" : "0");
}

export function resetJoystickEnabled(storage, gameId) {
  storageKey(gameId);
  storage.removeItem(joystickStoragePrefix + encodeURIComponent(gameId));
}

function validHttpsSource(source) {
  try { return typeof source === "string" && new URL(source).protocol === "https:"; }
  catch { return false; }
}

export function validateControlCatalogue(catalogue) {
  if (!catalogue || catalogue.version !== 1 || !catalogue.games ||
      typeof catalogue.games !== "object" || Array.isArray(catalogue.games)) {
    throw new Error("The packaged game control catalogue is invalid.");
  }
  for (const [id, profile] of Object.entries(catalogue.games)) {
    if (!/^(classicdosgames|internet-archive):[^/\\\x00-\x1f]+$/.test(id) || !profile ||
        typeof profile.title !== "string" || !profile.title.trim() ||
        !["unknown", "documented"].includes(profile.status)) {
      throw new Error(`Invalid game control profile: ${id}.`);
    }
    if (profile.status === "unknown") {
      if (profile.recommendation !== undefined) throw new Error(`Unknown profile has a recommendation: ${id}.`);
      if ((profile.evidence !== undefined || profile.sources !== undefined) &&
          (typeof profile.evidence !== "string" || !profile.evidence.trim() ||
           !Array.isArray(profile.sources) || !profile.sources.length ||
           !profile.sources.every(validHttpsSource))) {
        throw new Error(`Invalid unknown game control profile: ${id}.`);
      }
      continue;
    }
    if (typeof profile.evidence !== "string" || !profile.evidence.trim() ||
        !Array.isArray(profile.sources) || !profile.sources.length ||
        !profile.sources.every(validHttpsSource) ||
        !Array.isArray(profile.controls) || !profile.controls.length ||
        profile.controls.some((control) => !control || !validKeys.has(control.key) ||
          control.key === null || typeof control.action !== "string" || !control.action.trim()) ||
        !profile.recommendation || typeof profile.recommendation !== "object" ||
        Array.isArray(profile.recommendation) || !Object.keys(profile.recommendation).length ||
        Object.entries(profile.recommendation).some(([input, key]) =>
          !inputIds.has(input) || !profile.controls.some((control) => control.key === key))) {
      throw new Error(`Invalid documented game control profile: ${id}.`);
    }
  }
  return catalogue;
}

export async function loadControlCatalogue(fetcher, url) {
  const response = await fetcher(url);
  if (!response.ok) throw new Error(`Could not load game control catalogue: HTTP ${response.status}.`);
  return validateControlCatalogue(await response.json());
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
