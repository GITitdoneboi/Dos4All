import { createTouchMouseController } from "./touch-mouse.js";
import { readControlMode, writeControlMode } from "./control-preferences.js";
import {
  axisDirections, gamepadInputs, hasGamepadMapping, isGameProfileEnabled, keyChoices,
  loadControlCatalogue, readDefaultGamepadMapping, setGameProfileEnabled,
  readGamepadMapping, resetDefaultGamepadMapping, resetGamepadMapping,
  writeDefaultGamepadMapping, writeGamepadMapping
} from "./gamepad.js";
import { byteProgress, frameHasContent } from "./loading-progress.js";
import { readSpeedPreference, speedEvents, speedModes, writeSpeedMode } from "./speed-preferences.js";
import { createOverlayVisibility } from "./overlay-visibility.js";
import { createGamepadMouse, createMouseButtons } from "./gamepad-mouse.js";
import { createMenuNavigation } from "./menu-navigation.js";
import { createSaveCoordinator } from "./save-coordinator.js";

const loadingNode = document.getElementById("loading");
const loadingTitle = document.getElementById("loading-title");
const loadingPhase = document.getElementById("loading-phase");
const loadingBar = document.getElementById("loading-bar");
const loadingDetail = document.getElementById("loading-detail");
let loadingStartedAt = 0;
let loadingBytes = "";
let loadingTimer = null;
let timingOrigin = 0;

function renderLoadingDetail() {
  const seconds = Math.floor((performance.now() - loadingStartedAt) / 1000);
  loadingDetail.textContent = [loadingBytes, `${seconds} s elapsed`].filter(Boolean).join(" · ");
}

function showLoading(title, phase, loaded = null, total = null) {
  if (loadingNode.hidden) {
    loadingStartedAt = performance.now();
    loadingNode.hidden = false;
  }
  if (title) loadingTitle.textContent = title;
  loadingPhase.textContent = phase;
  const progress = loaded === null ? { fraction: null, text: "" } : byteProgress(loaded, total);
  if (progress.fraction === null) {
    loadingBar.removeAttribute("value");
  } else {
    loadingBar.max = 1;
    loadingBar.value = progress.fraction;
  }
  loadingBytes = progress.text;
  renderLoadingDetail();
  if (loadingTimer === null) loadingTimer = setInterval(renderLoadingDetail, 500);
}

function hideLoading() {
  loadingNode.hidden = true;
  if (loadingTimer !== null) clearInterval(loadingTimer);
  loadingTimer = null;
}

function markTiming(phase) {
  console.info(`Dos4All timing: ${phase} +${Math.round(performance.now() - timingOrigin)}ms`);
}

function monitorStartup(ci, generation) {
  let firstPicture = false;
  let frames = 0;
  let windowStart = performance.now();
  const events = ci.events();
  events.onFrameSize((width, height) => {
    if (generation === launchGeneration) markTiming(`frame-size ${width}x${height}`);
  });
  events.onFrame((rgb, rgba) => {
    if (generation !== launchGeneration) return;
    frames++;
    const now = performance.now();
    if (now - windowStart >= 5000 && now - timingOrigin < 120000) {
      markTiming(`frames/s ${(frames * 1000 / (now - windowStart)).toFixed(1)}`);
      frames = 0;
      windowStart = now;
    }
    if (!firstPicture && (frameHasContent(rgb, 3) || frameHasContent(rgba, 4))) {
      firstPicture = true;
      markTiming("first-picture");
      hideLoading();
      firstPictureVisible = true;
      updateOverlayVisibility();
    }
  });
  const statsTimer = setInterval(async () => {
    if (generation !== launchGeneration || performance.now() - timingOrigin > 120000) {
      clearInterval(statsTimer);
      return;
    }
    const summary = await emulationStats(ci);
    if (summary && generation === launchGeneration) markTiming(`emulation ${JSON.stringify(summary)}`);
  }, 5000);
}

// Reports js-dos CPU metrics without interpreting its tick ratio as host realtime.
async function emulationStats(ci = commandInterface) {
  if (!ci) return null;
  const stats = await ci.asyncifyStats();
  const cpu = stats.cpuMetrics;
  const sum = (values) => values.reduce((total, value) => total + value, 0);
  return {
    cyclesPerMs: cpu ? cpu.cpuMax : null,
    emulatorSpeed: cpu ? cpu.emulatorSpeed : null,
    cpuUsed: cpu ? cpu.cpuUsed : null,
    tickRatio: cpu && sum(cpu.ticksScheduled) > 0
      ? Number((sum(cpu.ticksDone) / sum(cpu.ticksScheduled)).toFixed(3))
      : null,
    framesPerSec: stats.framePerSec,
    sleepPerSec: stats.sleepPerSec,
    sleepMsPerSec: stats.sleepTimePerSec
  };
}

const errorNode = document.getElementById("player-error");
const titleNode = document.getElementById("game-title");
const touchFallback = document.getElementById("touch-fallback");
const directTouch = document.getElementById("direct-touch");
const controlsButton = document.getElementById("controls-button");
const pointerButton = document.getElementById("pointer-button");
const database = "dos4all-player";
const storeName = "game-saves";
let dosPlayer = null;
let commandInterface = null;
let paused = false;
let touchProfile = null;
let touchMouseController = null;
let activeGameId = null;
let hostedSession = false;
let gamepadMapping = null;
let gameControlProfile = null;
let gameControlError = "";
let cataloguePromise = null;
let archiveCataloguePromise = null;
let gamepadSettingsMode = "game";
let gamepadSettingsFromLibrary = false;
let launchGeneration = 0;
const saveCoordinator = createSaveCoordinator((error) => {
  window.Dos4All?.reportSaveFailure?.(error?.message || "Could not save game files.");
  console.error("Dos4All save failed", error);
});
let originalCycles = null;
let firstPictureVisible = false;

function visibleMenu() {
  const gamepad = document.getElementById("gamepad-menu");
  if (!gamepad.hidden) return gamepad;
  const pause = document.getElementById("pause-menu");
  return pause.hidden ? null : pause;
}

function handleBack() {
  if (!document.getElementById("gamepad-menu").hidden) toggleGamepadSettings();
  else setPaused(!paused);
}

const menuNavigation = createMenuNavigation(visibleMenu, handleBack);
document.addEventListener("keydown", event => menuNavigation.keydown(event), true);

const overlayVisibility = createOverlayVisibility((visible) => {
  document.body.classList.toggle("overlay-idle", !visible);
  document.body.classList.toggle("touch-controls-visible", visible);
});

function updateOverlayVisibilityLegacy() {
  overlayVisibility.setEnabled(firstPictureVisible && !paused &&
    document.getElementById("gamepad-menu").hidden);
  const tapShortcuts = document.getElementById("dos4all-tap-shortcuts");
  if (tapShortcuts) {
    tapShortcuts.hidden = !firstPictureVisible || paused ||
      !document.getElementBy("gamepad-menu").hidden;
  }
}

function updateOverlayVisibility() {
  const gamepadMenu = document.getElementById("gamepad-menu");
  overlayVisibility.setEnabled(firstPictureVisible && !paused && gamepadMenu.hidden);
  const tapShortcuts = document.getElementById("dos4all-tap-shortcuts");
  const tapRight = document.getElementById("dos4all-tap-right");
  if (tapShortcuts) tapShortcuts.hidden = !firstPictureVisible || paused || !gamepadMenu.hidden;
  if (tapRight) tapRight.hidden = !firstPictureVisible || paused || !gamepadMenu.hidden;
}

const speedSelect = document.getElementById("speed-select");
const speedStatus = document.getElementById("speed-status");
const speedNotice = document.getElementById("speed-notice");
for (const [mode, { label }] of Object.entries(speedModes)) {
  speedSelect.append(new Option(label, mode));
}

function sendBackendEvents(events) {
  if (!commandInterface) return false;
  for (const event of events) {
    commandInterface.sendBackendEvent({ type: "wc-trigger-event", event });
  }
  if (events.length > 0) console.info(`Dos4All speed: ${events.join(", ")}`);
  return true;
}

// Captures the cycles the game's own configuration runs with before any override,
// then applies the saved per-game speed (no events for "original").
async function applySavedSpeed(ci, generation) {
  try {
    const stats = await emulationStats(ci);
    if (generation !== launchGeneration) return;
    originalCycles = stats?.cyclesPerMs ?? null;
  } catch (error) {
    console.warn("Dos4All could not read the original CPU speed", error);
  }
  if (generation !== launchGeneration) return;
  const { mode, disabledMax } = readSpeedPreference(localStorage, activeGameId);
  speedSelect.value = mode;
  speedStatus.textContent = disabledMax
    ? "The previous Max setting is disabled because it can stall games. The game configuration is in use."
    : "";
  speedNotice.hidden = !disabledMax;
  if (mode !== "original") sendBackendEvents(speedEvents(mode, originalCycles));
}

function setSpeed(mode) {
  if (!activeGameId) return;
  writeSpeedMode(localStorage, activeGameId, mode);
  speedSelect.value = mode;
  const applied = sendBackendEvents(speedEvents(mode, originalCycles));
  speedStatus.textContent = mode === "original"
    ? "Using the game's own configuration."
    : applied
      ? "Applied. Some games run too fast or glitch above their intended speed."
      : "Saved; it will apply when the game starts.";
}
const pressedPointers = new Map();
const pressedKeyCounts = new Map();

async function loadTouchProfile() {
  if (touchProfile) return touchProfile;
  const response = await fetch("../default.json", { cache: "no-store" });
  if (!response.ok) throw new Error(`Touch profile request failed: HTTP ${response.status}`);
  const profile = await response.json();
  if (profile.schemaVersion !== 1 || !Array.isArray(profile.fallbackControls)) {
    throw new Error("The packaged fallback touch profile is invalid.");
  }
  const ids = new Set();
  for (const control of profile.fallbackControls) {
    if (!control || typeof control.id !== "string" || ids.has(control.id) ||
        typeof control.label !== "string" || !Number.isInteger(control.keyCode) ||
        control.keyCode < 0 || control.keyCode > 511 ||
        !["dpad", "actions"].includes(control.group) ||
        !Number.isInteger(control.column) || control.column < 1 || control.column > 3 ||
        !Number.isInteger(control.row) || control.row < 1 || control.row > 3) {
      throw new Error("The packaged fallback touch profile contains an invalid control.");
    }
    ids.add(control.id);
  }
  const directTouchProfile = profile.directTouch;
  if (!Array.isArray(profile.inputModes) || !profile.inputModes.includes("direct-touch") ||
      !directTouchProfile || directTouchProfile.mouseButton !== 0 ||
      directTouchProfile.rightClickButton !== 1 ||
      !Number.isInteger(directTouchProfile.longPressMs) ||
      directTouchProfile.longPressMs < 250 || directTouchProfile.longPressMs > 1500 ||
      !Number.isFinite(directTouchProfile.movementThreshold) ||
      directTouchProfile.movementThreshold <= 0) {
    throw new Error("The packaged direct-touch profile is invalid.");
  }
  touchProfile = profile;
  return touchProfile;
}

function renderBuiltInSoftKeyboard() {
  const softKeyboard = document.querySelector("#player .soft-keyboard");
  if (!softKeyboard || softKeyboard.dataset.dos4allCompact === "true") return;
  softKeyboard.dataset.dos4allCompact = "true";

  const overlay = document.createElement("div");
  overlay.className = "dos4all-soft-overlay";

  const shortcuts = document.createElement("div");
  shortcuts.className = "dos4all-soft-shortcuts";
  const addKey = (parent, label, keyCode, wide = false) => {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "touch-key dos4all-soft-key";
    button.textContent = label;
    button.setAttribute("aria-label", label);
    button.dataset.keyCode = String(keyCode);
    if (wide) {
      button.classList.add("dos4all-soft-key-wide");
      button.style.gridColumn = "span 2";
    }
    parent.appendChild(button);
  };
  for (let digit = 0; digit <= 9; digit++) addKey(shortcuts, String(digit), 48 + digit);
  for (let functionKey = 1; functionKey <= 12; functionKey++) {
    addKey(shortcuts, `F${functionKey}`, 281 + functionKey);
  }

  const keyboard = document.createElement("div");
  keyboard.className = "dos4all-soft-keyboard";
  const rows = [
    [["Esc", 27], ["`", 96], ["1", 49], ["2", 50], ["3", 51], ["4", 52],
      ["5", 53], ["6", 54], ["7", 55], ["8", 56], ["9", 57], ["0", 48],
      ["-", 45], ["=", 61], ["Bksp", 8]],
    [["Tab", 9], ["Q", 113], ["W", 119], ["E", 101], ["R", 114], ["T", 116],
      ["Y", 121], ["U", 117], ["I", 105], ["O", 111], ["P", 112],
      ["[", 91], ["]", 93], ["\\", 92]],
    [["Caps", 1073741881], ["A", 97], ["S", 115], ["D", 100], ["F", 102],
      ["G", 103], ["H", 104], ["J", 106], ["K", 107], ["L", 108],
      [";", 59], ["'", 39], ["Enter", 257]],
    [["Shift", 1073742049], ["Z", 122], ["X", 120], ["C", 99], ["V", 118],
      ["B", 98], ["N", 110], ["M", 109], [",", 44], [".", 46], ["/", 47],
      ["Shift", 1073742053]],
    [["Ctrl", 1073742048], ["Alt", 1073742050], ["Space", 32],
      ["Alt", 1073742050], ["Ctrl", 1073742048], ["←", 263], ["↓", 264],
      ["↑", 265], ["→", 262]]
  ];
  for (const rowKeys of rows) {
    const row = document.createElement("div");
    row.className = "dos4all-soft-row";
    row.style.gridTemplateColumns = `repeat(${rowKeys.length}, minmax(34px, 1fr))`;
    for (const [label, keyCode] of rowKeys) {
      addKey(row, label, keyCode, label === "Enter" || label === "Shift" || label === "Bksp");
    }
    keyboard.appendChild(row);
  }
  overlay.append(shortcuts, keyboard);
  softKeyboard.replaceChildren(overlay);
}

const softKeyboardObserver = new MutationObserver(renderBuiltInSoftKeyboard);
softKeyboardObserver.observe(document.getElementById("player") ?? document.body, {
  childList: true,
  subtree: true
});
renderBuiltInSoftKeyboard();

function renderTapShortcuts() {
  const container = document.getElementById("dos4all-tap-shortcuts");
  if (!container || container.childElementCount > 0) return;
  for (let digit = 0; digit <= 9; digit++) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "touch-key";
    button.textContent = String(digit);
    button.setAttribute("aria-label", `Key ${digit}`);
    button.dataset.keyCode = String(48 + digit);
    container.appendChild(button);
  }
  for (let functionKey = 1; functionKey <= 12; functionKey++) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "touch-key";
    button.textContent = `F${functionKey}`;
    button.setAttribute("aria-label", `Key F${functionKey}`);
    button.dataset.keyCode = String(281 + functionKey);
    container.appendChild(button);
  }
}

renderTapShortcuts();

function renderTapRight() {
  const container = document.getElementById("dos4all-tap-right");
  if (!container || container.childElementCount > 0) return;
  for (const label of ["Y", "N", "A", "B", "C", "D", "E", "F", "G"]) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "touch-key";
    button.textContent = label;
    button.setAttribute("aria-label", `Key ${label}`);
    button.dataset.keyCode = String(label.charCodeAt(0));
    container.appendChild(button);
  }
}

renderTapRight();

function renderTouchControls(profile) {
  const container = document.getElementById("touch-fallback");
  if (container.childElementCount > 0) return;
  const addTouchKey = (parent, label, keyCode, className = "touch-key") => {
    const button = document.createElement("button");
    button.type = "button";
    button.className = className;
    button.textContent = label;
    button.setAttribute("aria-label", label);
    button.dataset.keyCode = String(keyCode);
    parent.appendChild(button);
    return button;
  };

  for (const group of ["dpad", "actions"]) {
    const cluster = document.createElement("div");
    cluster.id = group === "dpad" ? "touch-dpad" : "touch-actions";
    cluster.className = "touch-cluster";
    for (const control of profile.fallbackControls.filter((item) => item.group === group)) {
      const button = addTouchKey(cluster, control.label, control.keyCode);
      button.setAttribute("aria-label", control.id);
      button.style.gridColumn = String(control.column);
      button.style.gridRow = String(control.row);
    }
    container.appendChild(cluster);
  }

  const keyboard = document.createElement("div");
  keyboard.id = "touch-keyboard";
  keyboard.className = "touch-keyboard";
  const keyboardRows = [
    [
      ["Esc", 27], ["`", 96], ["1", 49], ["2", 50], ["3", 51], ["4", 52],
      ["5", 53], ["6", 54], ["7", 55], ["8", 56], ["9", 57], ["0", 48],
      ["-", 45], ["=", 61], ["Bksp", 8]
    ],
    [
      ["Tab", 9], ["Q", 113], ["W", 119], ["E", 101], ["R", 114], ["T", 116],
      ["Y", 121], ["U", 117], ["I", 105], ["O", 111], ["P", 112],
      ["[", 91], ["]", 93], ["\\", 92]
    ],
    [
      ["Caps", 1073741881], ["A", 97], ["S", 115], ["D", 100], ["F", 102],
      ["G", 103], ["H", 104], ["J", 106], ["K", 107], ["L", 108],
      [";", 59], ["'", 39], ["Enter", 257]
    ],
    [
      ["Shift", 1073742049], ["Z", 122], ["X", 120], ["C", 99], ["V", 118],
      ["B", 98], ["N", 110], ["M", 109], [",", 44], [".", 46], ["/", 47],
      ["Shift", 1073742053]
    ],
    [
      ["Ctrl", 1073742048], ["Alt", 1073742050], ["Space", 32],
      ["Alt", 1073742050], ["Ctrl", 1073742048], ["←", 263], ["↓", 264],
      ["↑", 265], ["→", 262]
    ]
  ];
  for (const rowKeys of keyboardRows) {
    const row = document.createElement("div");
    row.className = "touch-keyboard-row";
    for (const [label, keyCode] of rowKeys) {
      const key = addTouchKey(row, label, keyCode);
      if (["Esc", "Tab", "Caps", "Shift", "Enter", "Bksp", "Ctrl", "Alt"].includes(label)) {
        key.classList.add("touch-key-wide");
      }
    }
    keyboard.appendChild(row);
  }
  container.appendChild(keyboard);

  const shortcuts = document.createElement("div");
  shortcuts.id = "touch-shortcuts";
  shortcuts.className = "touch-shortcuts";
  for (let digit = 0; digit <= 9; digit++) {
    addTouchKey(shortcuts, String(digit), 48 + digit);
  }
  for (let functionKey = 1; functionKey <= 12; functionKey++) {
    addTouchKey(shortcuts, `F${functionKey}`, 281 + functionKey);
  }
  container.appendChild(shortcuts);
}

function pressKey(pointerId, keyCode) {
  if (!commandInterface || pressedPointers.has(pointerId)) return;
  pressedPointers.set(pointerId, keyCode);
  const count = pressedKeyCounts.get(keyCode) || 0;
  pressedKeyCounts.set(keyCode, count + 1);
  if (count === 0) commandInterface.sendKeyEvent(keyCode, true);
}

function releasePointer(pointerId) {
  const keyCode = pressedPointers.get(pointerId);
  if (keyCode === undefined) return;
  pressedPointers.delete(pointerId);
  const count = (pressedKeyCounts.get(keyCode) || 1) - 1;
  if (count === 0) {
    pressedKeyCounts.delete(keyCode);
    commandInterface?.sendKeyEvent(keyCode, false);
  } else {
    pressedKeyCounts.set(keyCode, count);
  }
}

function releaseAllKeys() {
  gamepadMouse.release();
  for (const keyCode of pressedKeyCounts.keys()) {
    commandInterface?.sendKeyEvent(keyCode, false);
  }
  pressedPointers.clear();
  pressedKeyCounts.clear();
}

const mouseButton = createMouseButtons(() => commandInterface);
const gamepadMouse = createGamepadMouse(
  () => commandInterface,
  () => Boolean(commandInterface) && !directTouch.hidden && !paused &&
    document.getElementById("gamepad-menu").hidden,
  mouseButton
);

function physicalInput(deviceId, id, down) {
  const pointer = `gamepad:${deviceId}:${id}`;
  if (!directTouch.hidden && (id === "key:102" || id === "key:103")) {
    releasePointer(pointer);
    gamepadMouse.button(deviceId, Number(id.slice(4)), down);
    return;
  }
  if (!down) {
    releasePointer(pointer);
  } else if (commandInterface && !paused && document.getElementById("gamepad-menu").hidden) {
    const key = gamepadMapping?.[id];
    if (key !== undefined && key !== null) pressKey(pointer, key);
  }
}

function releaseGamepad(deviceId = null) {
  menuNavigation.release(deviceId);
  gamepadMouse.release(deviceId);
  const prefix = deviceId === null ? "gamepad:" : `gamepad:${deviceId}:`;
  for (const pointer of pressedPointers.keys()) {
    if (typeof pointer === "string" && pointer.startsWith(prefix)) releasePointer(pointer);
  }
}

function toggleGamepadSettings() {
  const menu = document.getElementById("gamepad-menu");
  if (!menu.hidden) {
    menu.hidden = true;
    if (gamepadSettingsFromLibrary) {
      gamepadSettingsFromLibrary = false;
      document.body.classList.remove("settings-only");
      window.Dos4All.returnToLibrary();
    } else {
      document.getElementById(paused ? "pause-gamepad-button" : "gamepad-button").focus();
    }
    updateOverlayVisibility();
    return;
  }
  if (!activeGameId || !gamepadMapping) return;
  openGamepadSettings("game");
}

function openGamepadSettings(mode, fromLibrary = false) {
  releaseGamepad();
  gamepadSettingsMode = mode;
  gamepadSettingsFromLibrary = fromLibrary;
  document.body.classList.toggle("settings-only", fromLibrary);
  document.getElementById("gamepad-menu").hidden = false;
  renderGamepadSettings();
  document.querySelector("#gamepad-actions button:not([hidden]):not(:disabled)")?.focus();
  updateOverlayVisibility();
}

function renderGamepadSettings() {
  const isDefault = gamepadSettingsMode === "default";
  const mappings = document.getElementById("gamepad-mappings");
  const status = document.getElementById("gamepad-status");
  const description = document.getElementById("gamepad-description");
  const gameButton = document.getElementById("gamepad-game");
  const defaultButton = document.getElementById("gamepad-default");
  const resetButton = document.getElementById("gamepad-reset");
  const recommendationButton = document.getElementById("gamepad-recommendation");
  const evidence = document.getElementById("gamepad-evidence");
  status.textContent = "";
  mappings.replaceChildren();
  gameButton.hidden = gamepadSettingsFromLibrary;
  gameButton.disabled = !isDefault;
  defaultButton.disabled = isDefault;
  resetButton.textContent = isDefault ? "Reset built-in defaults" : "Reset to default";
  recommendationButton.hidden = isDefault || gameControlProfile?.status !== "documented";
  evidence.textContent = isDefault ? "" : gameControlError ||
    (gameControlProfile?.status === "documented"
      ? `${gameControlProfile.evidence} Sources: ${gameControlProfile.sources.join(", ")}`
      : `No game-specific controller recommendation is available; the global default applies unless you saved a custom mapping.${gameControlProfile?.evidence ? ` ${gameControlProfile.evidence} Sources: ${gameControlProfile.sources.join(", ")}` : ""}`);
  let editing;
  try {
    description.textContent = isDefault
      ? "Global default; game-specific mappings or recommendations can override it."
      : hasGamepadMapping(localStorage, activeGameId)
        ? "This game has a custom mapping."
        : gameControlProfile?.status === "documented" && isGameProfileEnabled(localStorage, activeGameId)
          ? "This game uses a suggested game profile over the global default. Editing creates a game-specific mapping."
          : "This game uses the global default. Editing creates a game-specific mapping.";
    editing = isDefault
      ? readDefaultGamepadMapping(localStorage)
      : readGamepadMapping(localStorage, activeGameId, gameControlProfile);
  } catch (error) {
    status.textContent = error?.message || "Could not read gamepad mapping.";
    console.error("Dos4All gamepad mapping read failed", error);
    return;
  }
  for (const [id, label] of gamepadInputs) {
    const row = document.createElement("label");
    const title = document.createElement("span");
    title.textContent = label;
    const select = document.createElement("select");
    for (const [key, name] of keyChoices) {
      const option = document.createElement("option");
      option.value = key === null ? "" : String(key);
      option.textContent = name;
      option.selected = editing[id] === key;
      select.appendChild(option);
    }
    select.addEventListener("change", () => {
      const previous = editing[id];
      editing[id] = select.value === "" ? null : Number(select.value);
      try {
        if (isDefault) writeDefaultGamepadMapping(localStorage, editing);
        else writeGamepadMapping(localStorage, activeGameId, editing);
        if (activeGameId) refreshGamepadMapping();
        renderGamepadSettings();
      } catch (error) {
        editing[id] = previous;
        select.value = previous === null ? "" : String(previous);
        status.textContent = error?.message || "Could not save gamepad mapping.";
        console.error("Dos4All gamepad mapping save failed", error);
      }
    });
    row.append(title, select);
    mappings.appendChild(row);
  }
}

document.getElementById("gamepad-game").addEventListener("click", () => {
  gamepadSettingsMode = "game";
  renderGamepadSettings();
});
document.getElementById("gamepad-default").addEventListener("click", () => {
  gamepadSettingsMode = "default";
  renderGamepadSettings();
});
document.getElementById("gamepad-reset").addEventListener("click", () => {
  try {
    if (gamepadSettingsMode === "default") resetDefaultGamepadMapping(localStorage);
    else {
      setGameProfileEnabled(localStorage, activeGameId, false);
      resetGamepadMapping(localStorage, activeGameId);
    }
    if (activeGameId) refreshGamepadMapping();
    renderGamepadSettings();
  } catch (error) {
    document.getElementById("gamepad-status").textContent =
      error?.message || "Could not reset gamepad mapping.";
    console.error("Dos4All gamepad mapping reset failed", error);
  }
});
document.getElementById("gamepad-recommendation").addEventListener("click", () => {
  try {
    setGameProfileEnabled(localStorage, activeGameId, true);
    resetGamepadMapping(localStorage, activeGameId);
    refreshGamepadMapping();
    renderGamepadSettings();
  } catch (error) {
    document.getElementById("gamepad-status").textContent =
      error?.message || "Could not select game recommendation.";
    console.error("Dos4All gamepad recommendation failed", error);
  }
});

function refreshGamepadMapping() {
  gamepadMapping = readGamepadMapping(localStorage, activeGameId, gameControlProfile);
  const recommended = gameControlProfile?.status === "documented" &&
    !hasGamepadMapping(localStorage, activeGameId) && isGameProfileEnabled(localStorage, activeGameId);
  document.getElementById("gamepad-button").textContent = recommended ? "Gamepad (profile)" : "Gamepad";
}
function hideDirectTouch() {
  gamepadMouse.release();
  touchMouseController?.releaseAll();
  touchMouseController = null;
  directTouch.hidden = true;
  pointerButton.textContent = "Pointer";
}

function saveControlMode(mode) {
  try {
    writeControlMode(localStorage, activeGameId, mode);
  } catch (error) {
    errorNode.textContent = error?.message || "Could not save this game's control override.";
    errorNode.hidden = false;
    console.error("Dos4All control override save failed", error);
  }
}

async function restoreControlMode() {
  try {
    const mode = readControlMode(localStorage, activeGameId);
    if (mode === "keyboard") await toggleControls();
    if (mode === "pointer") await toggleDirectTouch();
  } catch (error) {
    errorNode.textContent = error?.message || "Could not restore this game's control override.";
    errorNode.hidden = false;
    console.error("Dos4All control override restore failed", error);
  }
}

for (const type of ["pointerdown", "pointermove", "pointerup", "pointercancel"]) {
  document.addEventListener(type, (event) => overlayVisibility.pointer(event), { capture: true, passive: true });
}

document.addEventListener("pointerdown", (event) => {
  const button = event.target.closest("[data-key-code]");
  if (!button) return;
  event.preventDefault();
  button.setPointerCapture(event.pointerId);
  pressKey(event.pointerId, Number(button.dataset.keyCode));
});
document.addEventListener("pointerup", (event) => releasePointer(event.pointerId));
document.addEventListener("pointercancel", (event) => releasePointer(event.pointerId));
directTouch.addEventListener("pointerdown", (event) => {
  if (!touchMouseController) return;
  event.preventDefault();
  directTouch.setPointerCapture(event.pointerId);
  touchMouseController.pointerDown(
    event.pointerId,
    event.clientX,
    event.clientY,
    event.pointerType,
    event.button
  );
});
directTouch.addEventListener("pointermove", (event) => {
  if (!touchMouseController) return;
  event.preventDefault();
  touchMouseController.pointerMove(event.pointerId, event.clientX, event.clientY);
});
directTouch.addEventListener("pointerup", (event) => {
  touchMouseController?.pointerUp(event.pointerId, event.clientX, event.clientY);
});
directTouch.addEventListener("pointercancel", (event) => {
  touchMouseController?.pointerUp(event.pointerId, event.clientX, event.clientY);
});
window.addEventListener("blur", () => {
  releaseAllKeys();
  touchMouseController?.releaseAll();
  overlayVisibility.clearTouches();
});

function openSaveDatabase() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(database, 1);
    request.onupgradeneeded = () => {
      request.result.createObjectStore(storeName);
    };
    request.onerror = () => reject(request.error);
    request.onsuccess = () => resolve(request.result);
  });
}

async function saveOperation(mode, key, value) {
  const db = await openSaveDatabase();
  return new Promise((resolve, reject) => {
    const transaction = db.transaction(storeName, mode);
    const store = transaction.objectStore(storeName);
    let request;
    if (mode === "readonly") {
      request = store.get(key);
      request.onsuccess = () => {
        const saved = request.result;
        resolve(saved == null ? null : new Uint8Array(saved));
      };
    } else if (value === null) {
      request = store.delete(key);
    } else {
      request = store.put(value.slice().buffer, key);
    }
    transaction.oncomplete = () => {
      db.close();
      if (mode !== "readonly") resolve(true);
    };
    transaction.onerror = () => {
      db.close();
      reject(transaction.error);
    };
  });
}

async function flushSaves() {
  if (!dosPlayer || hostedSession) return { ok: true, skipped: true };
  const status = document.getElementById("save-status");
  try {
    const saved = await saveCoordinator.save(dosPlayer);
    if (status) {
      status.textContent = saved
        ? "Game files saved. This is not an emulator save state."
        : "No pending game-file changes.";
    }
    return { ok: true, saved: Boolean(saved) };
  } catch (error) {
    const message = error?.message || "Could not save game files.";
    if (status) status.textContent = message;
    window.Dos4All?.reportSaveFailure?.(message);
    console.error("Dos4All save failed", error);
    return { ok: false, message };
  }
}

async function stop(keepLoading = false) {
  const generation = ++launchGeneration;
  firstPictureVisible = false;
  updateOverlayVisibility();
  if (!keepLoading) hideLoading();
  releaseAllKeys();
  hideDirectTouch();
  const current = dosPlayer;
  const persistFiles = !hostedSession;
  dosPlayer = null;
  await saveCoordinator.stop(current, persistFiles);
  if (generation !== launchGeneration) return false;
  paused = false;
  commandInterface = null;
  activeGameId = null;
  originalCycles = null;
  speedStatus.textContent = "";
  speedNotice.hidden = true;
  hostedSession = false;
  document.getElementById("save-button").hidden = false;
  document.getElementById("save-explanation").textContent =
    "DOS game files are saved on this device, separately from the installed copy. Emulator save states are not provided.";
  gamepadMapping = null;
  gameControlProfile = null;
  gameControlError = "";
  document.getElementById("gamepad-button").textContent = "Gamepad";
  gamepadSettingsFromLibrary = false;
  document.body.classList.remove("settings-only");
  document.getElementById("gamepad-menu").hidden = true;
  touchFallback.hidden = true;
  controlsButton.textContent = "Controls";
  document.getElementById("pause-menu").hidden = true;
  document.getElementById("pause-button").textContent = "Pause";
  document.getElementById("player").replaceChildren();
  errorNode.hidden = true;
  return true;
}

function setPaused(value) {
  if (!dosPlayer) return;
  paused = Boolean(value);
  if (paused) {
    releaseAllKeys();
    hideDirectTouch();
    touchFallback.hidden = true;
    controlsButton.textContent = "Controls";
    document.getElementById("gamepad-menu").hidden = true;
  }
  dosPlayer.setPaused(paused);
  if (paused) void flushSaves();
  document.getElementById("pause-menu").hidden = !paused;
  if (paused) {
    document.getElementById("resume-button").focus();
    requestLibraryState();
  } else {
    document.getElementById("pause-button").focus();
  }
  document.getElementById("pause-button").textContent = paused ? "Resume" : "Pause";
  updateOverlayVisibility();
}

function requestLibraryState() {
  document.getElementById("favorite-button").disabled = true;
  document.getElementById("library-button").disabled = true;
  document.getElementById("library-status").textContent = "Reading library status…";
  window.Dos4All.requestLibraryState(activeGameId);
}

function setLibraryState(gameId, favorite, installed, saving) {
  if (gameId !== activeGameId) return;
  const favoriteButton = document.getElementById("favorite-button");
  favoriteButton.disabled = false;
  favoriteButton.textContent = favorite ? "Remove favorite" : "Add favorite";
  favoriteButton.setAttribute("aria-pressed", String(favorite));
  const libraryButton = document.getElementById("library-button");
  libraryButton.disabled = installed || saving;
  libraryButton.textContent = installed ? "In your library" : saving ? "Saving to library…" : "Save to library";
  document.getElementById("library-status").textContent = installed
    ? "Available offline. DOS saves are kept separately."
    : saving ? "Saving the loaded bundle; no new download."
    : "Save this game to play offline. Favorites do not download games.";
}

async function toggleControls() {
  try {
    if (!dosPlayer || paused) return;
    if (!touchFallback.hidden) {
      releaseAllKeys();
      touchFallback.hidden = true;
      controlsButton.textContent = "Controls";
      saveControlMode(null);
      return;
    }
    if (!commandInterface) {
      throw new Error("The game input interface is not ready yet.");
    }
    const profile = await loadTouchProfile();
    hideDirectTouch();
    renderTouchControls(profile);
    touchFallback.hidden = false;
    controlsButton.textContent = "Hide controls";
    saveControlMode("keyboard");
  } catch (error) {
    errorNode.textContent = error?.message || "Could not load touch controls.";
    errorNode.hidden = false;
    console.error("Dos4All touch controls failed", error);
  }
}

async function toggleDirectTouch() {
  try {
    if (!dosPlayer || paused) return;
    if (!directTouch.hidden) {
      hideDirectTouch();
      saveControlMode(null);
      return;
    }
    if (!commandInterface) {
      throw new Error("The game input interface is not ready yet.");
    }
    const profile = await loadTouchProfile();
    releaseAllKeys();
    touchFallback.hidden = true;
    controlsButton.textContent = "Controls";
    releaseGamepad();
    touchMouseController = createTouchMouseController(
      {
        sendMouseMotion: (x, y) => commandInterface?.sendMouseMotion(x, y),
        sendMouseButton: (button, down) => mouseButton("touch", button, down)
      },
      () => {
        const canvas = document.querySelector("#player canvas");
        return canvas?.getBoundingClientRect() ?? null;
      },
      profile.directTouch
    );
    directTouch.hidden = false;
    pointerButton.textContent = "Hide pointer";
    saveControlMode("pointer");
  } catch (error) {
    errorNode.textContent = error?.message || "Could not load direct-touch controls.";
    errorNode.hidden = false;
    console.error("Dos4All direct-touch controls failed", error);
  }
}

async function saveProgress() {
  const status = document.getElementById("save-status");
  if (!dosPlayer) {
    status.textContent = "No game is running.";
    return;
  }
  status.textContent = "Saving game files…";
  try {
    const saved = await dosPlayer.save();
    status.textContent = saved
      ? "Game files saved."
      : "There are no pending game-file changes to save.";
  } catch (error) {
    status.textContent = error?.message || "Could not save game files.";
    console.error("Dos4All save failed", error);
  }
}

async function launch(bundleUrl, gameId, title, dosboxConf = null) {
  timingOrigin = performance.now();
  showLoading(title || "DOS game", "Preparing game files…");
  if (!(await stop(true))) return;
  const generation = launchGeneration;
  if (typeof window.Dos !== "function") {
    throw new Error("The packaged js-dos runtime is unavailable.");
  }
  const parsed = new URL(bundleUrl, location.origin);
  const allowedPath = dosboxConf === null
    ? ["/bundles/", "/installed/", "/sessions/"]
    : ["/hosted/"];
  if (parsed.origin !== location.origin || !allowedPath.some((root) => parsed.pathname.startsWith(root))) {
    throw new Error("The selected bundle is outside the local library.");
  }

  let initFs;
  if (dosboxConf !== null) {
    if (typeof dosboxConf !== "string" || !dosboxConf.trim()) {
      throw new Error("The provider startup configuration is missing.");
    }
    try {
      const response = await fetch(parsed.href, { cache: "no-store" });
      if (!response.ok) throw new Error(`The online archive could not be loaded: HTTP ${response.status}`);
      initFs = new Uint8Array(await response.arrayBuffer());
    } catch (error) {
      if (generation !== launchGeneration) return;
      throw error;
    }
    if (generation !== launchGeneration) return;
    markTiming("archive-in-player");
  }
  activeGameId = gameId;
  hostedSession = dosboxConf !== null;
  document.getElementById("save-button").hidden = hostedSession;
  if (hostedSession) {
    document.getElementById("save-explanation").textContent =
      "Online test session: saving progress is not yet supported.";
  }
  titleNode.textContent = title || "DOS game";
  errorNode.hidden = true;
  try {
    try {
      const archive = gameId.startsWith("internet-archive:");
      if (archive) {
        archiveCataloguePromise ??= loadControlCatalogue(fetch, new URL("../archive-catalogue.json", location.href));
      } else {
        cataloguePromise ??= loadControlCatalogue(fetch, new URL("../catalogue.json", location.href));
      }
      const catalogue = await (archive ? archiveCataloguePromise : cataloguePromise);
      if (generation !== launchGeneration) return;
      gameControlProfile = catalogue.games[gameId] ?? null;
    } catch (error) {
      cataloguePromise = null;
      archiveCataloguePromise = null;
      if (generation !== launchGeneration) return;
      gameControlError = `Game control profiles unavailable; using a saved mapping or global default. ${error?.message || ""}`;
      console.error("Dos4All game control catalogue failed", error);
    }
    refreshGamepadMapping();
    showLoading(null, "Loading the emulator runtime…");
    dosPlayer = window.Dos(document.getElementById("player"), {
      ...(hostedSession ? { dosboxConf, initFs } : { url: parsed.href }),
      pathPrefix: new URL("../emulators/", location.href).href,
      opfsRoot: "dos4all-bundle-cache",
      fsChanges: {
        local: false,
        urlToKey: async () => `game:${gameId}`,
        pull: async (key) => saveOperation("readonly", key, null),
        push: async (key, bytes) => saveOperation("readwrite", key, bytes),
        delete: async (key) => saveOperation("readwrite", key, null)
      },
      autoStart: true,
      autoSave: !hostedSession,
      runInBackground: false,
      renderAspect: "AsIs",
      imageRendering: "pixelated",
      workerThread: true,
      offscreenCanvas: false,
      theme: "dark",
      onEvent: (event, arg) => {
        if (generation !== launchGeneration) return;
        markTiming(event);
        if (event === "emu-ready") {
          console.info("Dos4All: local js-dos runtime ready");
          showLoading(null, "Starting the DOS emulator…");
        }
        if (event === "ci-ready") {
          commandInterface = arg;
          showLoading(null, "DOS is running · waiting for the game's first picture…");
          monitorStartup(arg, generation);
          restoreControlMode();
          applySavedSpeed(arg, generation);
        }
        if (event === "emu-error" || event === "bnd-error") hideLoading();
      }
    });
    markTiming("player-created");
  } catch (error) {
    await stop();
    throw error;
  }
}

window.Dos4AllPlayer = {
  setLibraryState,
  libraryStateFailed(gameId) {
    if (gameId !== activeGameId) return;
    document.getElementById("library-status").textContent = "Library status unavailable. Reopen this menu to retry.";
  },
  toggleFavorite() {
    document.getElementById("favorite-button").disabled = true;
    window.Dos4All.toggleFavorite(activeGameId);
  },
  saveToLibrary() {
    document.getElementById("library-button").disabled = true;
    window.Dos4All.saveToLibrary(activeGameId);
  },
  handleBack,
  emulationStats: () => emulationStats(),
  setSpeed: (mode) => setSpeed(mode),
  backendEvent: (event) => sendBackendEvents([event]),
  async launch(bundleUrl, gameId, title) {
    try {
      await launch(bundleUrl, gameId, title);
    } catch (error) {
      hideLoading();
      errorNode.textContent = error?.message || "The bundle could not be started.";
      errorNode.hidden = false;
      console.error("Dos4All player launch failed", error);
    }
  },
  async launchHosted(bundleUrl, gameId, title, dosboxConf) {
    try {
      await launch(bundleUrl, gameId, title, dosboxConf);
    } catch (error) {
      hideLoading();
      errorNode.textContent = error?.message || "The online game could not be started.";
      errorNode.hidden = false;
      console.error("Dos4All online player launch failed", error);
    }
  },
  async stop() {
    await stop();
  },
  showLoading(title, phase, loaded = null, total = null) {
    showLoading(title, phase, loaded, total);
  },
  hideLoading() {
    hideLoading();
  },
  setPaused(paused) {
    setPaused(paused);
  },
  togglePause() {
    setPaused(!paused);
  },
  toggleControls() {
    return toggleControls();
  },
  toggleDirectTouch() {
    return toggleDirectTouch();
  },
  toggleGamepadSettings() {
    toggleGamepadSettings();
  },
  openDefaultGamepadSettings() {
    if (!activeGameId) openGamepadSettings("default", true);
  },
  gamepadButton(deviceId, keyCode, down) {
    if (menuNavigation.button(deviceId, keyCode, down)) return;
    physicalInput(deviceId, `key:${keyCode}`, down);
  },
  gamepadAxes(deviceId, lx, ly, hx, hy, rx, ry, lt, rt) {
    if (menuNavigation.axes(deviceId, lx, ly, hx, hy)) return;
    if (!directTouch.hidden) gamepadMouse.axes(deviceId, lx, ly, rx, ry);
    for (const [axis, value] of Object.entries({ lx, ly, hx, hy, rx, ry, lt, rt })) {
      if (!directTouch.hidden && ["lx", "ly", "rx", "ry"].includes(axis)) continue;
      for (const [id, down] of axisDirections(axis, value)) physicalInput(deviceId, id, down);
    }
  },
  releaseGamepad(deviceId = null) {
    releaseGamepad(deviceId);
  },
  saveProgress() {
    return saveProgress();
  },
  flushSaves() {
    return flushSaves();
  }
};

document.addEventListener("visibilitychange", () => {
  if (document.hidden) void flushSaves();
});
