import { createTouchMouseController } from "./touch-mouse.js";
import { readControlMode, writeControlMode } from "./control-preferences.js";
import {
  axisDirections, gamepadInputs, hasGamepadMapping, isGameProfileEnabled, keyChoices,
  loadControlCatalogue, readDefaultGamepadMapping, setGameProfileEnabled,
  readGamepadMapping, resetDefaultGamepadMapping, resetGamepadMapping,
  readJoystickEnabled, resetJoystickEnabled, writeJoystickEnabled,
  writeDefaultGamepadMapping, writeGamepadMapping
} from "./gamepad.js";
import { byteProgress, frameHasContent } from "./loading-progress.js";
import { readSpeedPreference, speedEvents, speedModes, writeSpeedMode } from "./speed-preferences.js";
import { createOverlayVisibility } from "./overlay-visibility.js";
import { createGamepadMouse, createMouseButtons } from "./gamepad-mouse.js";
import { createDosJoystick } from "./gamepad-joystick.js";
import { createMenuNavigation } from "./menu-navigation.js";
import { createSaveCoordinator } from "./save-coordinator.js";
import { appendKey, functionKeys, renderKeyboard } from "./touch-keyboard.js";

const loadingNode = document.getElementById("loading");
const loadingTitle = document.getElementById("loading-title");
const loadingPhase = document.getElementById("loading-phase");
const loadingBar = document.getElementById("loading-bar");
const loadingDetail = document.getElementById("loading-detail");
let loadingStartedAt = 0;
let loadingBytes = "";
let loadingTimer = null;
let initializationTimer = null;
let startupFallbackTimer = null;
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

function stopStartupFallback() {
  if (startupFallbackTimer !== null) clearTimeout(startupFallbackTimer);
  startupFallbackTimer = null;
}

function stopInitializationMonitor() {
  if (initializationTimer !== null) clearInterval(initializationTimer);
  initializationTimer = null;
}

function reportExoDosLaunchFailure(stage, message) {
  if (!activeGameId?.startsWith("exodos:") || failureReportedGeneration === launchGeneration) return;
  failureReportedGeneration = launchGeneration;
  try {
    window.Dos4All?.reportExoDosFailure?.(
      activeGameId, titleNode.textContent, stage, String(message || "The emulator could not start this game.")
    );
  } catch (error) {
    console.error("Dos4All could not report the eXoDOS launch failure", error);
  }
}

function monitorInitialization(player, generation) {
  stopInitializationMonitor();
  initializationTimer = setInterval(() => {
    if (generation !== launchGeneration || player !== dosPlayer) return;
    const state = player.editor.state();
    if (state.step !== "emu-error" && state.step !== "bnd-error") return;
    stopInitializationMonitor();
    stopStartupFallback();
    hideLoading();
    const message = state.error || "The DOS emulator could not be started.";
    reportExoDosLaunchFailure("emulator-init", message);
    errorNode.textContent = `${message} Use Menu > Settings to check audio options, or Close game to return to the library.`;
    errorNode.hidden = false;
    console.error("Dos4All emulator initialization failed", message);
  }, 100);
}

function monitorStartup(ci, generation) {
  let firstPicture = false;
  stopStartupFallback();
  startupFallbackTimer = setTimeout(() => {
    startupFallbackTimer = null;
    if (generation !== launchGeneration || firstPicture) return;
    markTiming("first-picture-fallback");
    // The emulator is already running. Never leave a blocking loading panel
    // over gameplay just because the renderer's first-frame callback was missed.
    hideLoading();
  }, 12000);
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
      stopStartupFallback();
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
const pointerButton = document.getElementById("pointer-button");
const mouseClickButton = document.getElementById("mouse-click-button");
const joystickButton = document.getElementById("joystick-button");
let touchMouseButton = 0;
let mouseMode = "off";
const database = "dos4all-player";
const storeName = "game-saves";
let dosPlayer = null;
let commandInterface = null;
let paused = false;
let touchProfile = null;
let touchMouseController = null;
let activeGameId = null;
let gamepadMapping = null;
let gamepadJoystickEnabled = false;
let gameControlProfile = null;
let gameControlError = "";
let cataloguePromise = null;
let archiveCataloguePromise = null;
let gamepadSettingsMode = "game";
let gamepadSettingsFromLibrary = false;
let launchGeneration = 0;
let failureReportedGeneration = -1;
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
  document.body.classList.toggle("touch-controls-visible", visible && firstPictureVisible && !paused &&
    document.getElementById("gamepad-menu").hidden);
});

function updateOverlayVisibility() {
  const gamepadMenu = document.getElementById("gamepad-menu");
  const keyboardOpen = !touchFallback.hidden || Boolean(document.querySelector("#player .soft-keyboard"));
  document.body.classList.toggle("keyboard-open", keyboardOpen);
  document.body.classList.toggle("keyboard-fallback", !touchFallback.hidden);
  overlayVisibility.setEnabled(firstPictureVisible && !paused && gamepadMenu.hidden && !keyboardOpen);
  const tapShortcuts = document.getElementById("dos4all-tap-shortcuts");
  const tapRight = document.getElementById("dos4all-tap-right");
  if (tapShortcuts) tapShortcuts.hidden = !firstPictureVisible || paused || !gamepadMenu.hidden;
  if (tapRight) tapRight.hidden = !firstPictureVisible || paused || !gamepadMenu.hidden;
}

const speedSelect = document.getElementById("speed-select");
const speedStatus = document.getElementById("speed-status");
const speedNotice = document.getElementById("speed-notice");
const gameCompatibilityPanel = document.getElementById("game-compatibility");
const gameCompatibilityStatus = document.getElementById("game-compatibility-status");
const gameCompatibilitySelect = document.getElementById("game-compatibility-select");
for (const [mode, { label }] of Object.entries(speedModes)) {
  speedSelect.append(new Option(label, mode));
}

const CYCLE_STEP = 1000;
const MIN_CYCLES = 1000;
const MAX_CYCLES = 100000;
let selectedCycles = null;

// Install only after js-dos is ready. Do not observe or rewrite its live DOM.
function installCycleControls() {
  const sidebar = document.querySelector("#player .sidebar");
  if (!sidebar || sidebar.querySelector("#dos4all-cycle-control")) return;
  const controls = document.createElement("div");
  controls.id = "dos4all-cycle-control";
  controls.innerHTML = '<button type="button" data-cycle="-1" aria-label="Decrease CPU cycles">−</button><output aria-live="polite">CPU</output><button type="button" data-cycle="1" aria-label="Increase CPU cycles">+</button>';
  controls.addEventListener("click", (event) => {
    const button = event.target.closest("button[data-cycle]");
    if (!button || !commandInterface) return;
    const baseline = Number.isFinite(selectedCycles) ? selectedCycles : (originalCycles || 8000);
    selectedCycles = Math.max(MIN_CYCLES, Math.min(MAX_CYCLES, baseline + Number(button.dataset.cycle) * CYCLE_STEP));
    sendBackendEvents(["auto_adjust:0", `cycles:${selectedCycles}`]);
    controls.querySelector("output").textContent = selectedCycles.toLocaleString();
    if (activeGameId) localStorage.setItem(`dos4all-cpu-cycles:${encodeURIComponent(activeGameId)}`, String(selectedCycles));
  });
  const insertionPoint = sidebar.querySelector(".cycles, .settings-button");
  sidebar.insertBefore(controls, insertionPoint || null);
  controls.querySelector("output").textContent = Number.isFinite(selectedCycles) ? selectedCycles.toLocaleString() : "CPU";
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
  const savedCycles = Number(localStorage.getItem(`dos4all-cpu-cycles:${encodeURIComponent(activeGameId)}`));
  selectedCycles = Number.isFinite(savedCycles) && savedCycles >= MIN_CYCLES
    ? Math.min(MAX_CYCLES, savedCycles)
    : originalCycles;
  installCycleControls();
  if (Number.isFinite(savedCycles) && savedCycles >= MIN_CYCLES) {
    sendBackendEvents(["auto_adjust:0", `cycles:${selectedCycles}`]);
  }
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

const compatibilityLabels = Object.freeze({
  unknown: "Unknown",
  working: "Working",
  "not-working": "Not working"
});

function refreshGameCompatibility() {
  const hasActiveGame = typeof activeGameId === "string" && activeGameId.length > 0;
  gameCompatibilityPanel.hidden = !hasActiveGame;
  if (!hasActiveGame) return;
  try {
    const storedValue = window.Dos4All?.getGameCompatibility?.(activeGameId) || "unknown";
    const value = Object.prototype.hasOwnProperty.call(compatibilityLabels, storedValue) ? storedValue : "unknown";
    gameCompatibilityStatus.textContent = compatibilityLabels[value];
    gameCompatibilitySelect.value = value;
    gameCompatibilitySelect.disabled = false;
  } catch (error) {
    gameCompatibilityStatus.textContent = "Could not read status";
    gameCompatibilitySelect.value = "unknown";
    gameCompatibilitySelect.disabled = true;
    console.error("Dos4All compatibility status read failed", error);
  }
}

function setGameCompatibility(value) {
  if (!paused || typeof activeGameId !== "string" || activeGameId.length === 0) {
    refreshGameCompatibility();
    return;
  }
  if (!Object.prototype.hasOwnProperty.call(compatibilityLabels, value)) {
    refreshGameCompatibility();
    return;
  }
  gameCompatibilitySelect.disabled = true;
  try {
    if (typeof window.Dos4All?.setGameCompatibility !== "function") {
      throw new Error("The native compatibility saver is unavailable.");
    }
    window.Dos4All.setGameCompatibility(activeGameId, value);
  } catch (error) {
    gameCompatibilitySelect.disabled = false;
    refreshGameCompatibility();
    console.error("Dos4All compatibility status save failed", error);
  }
}

function updateGameCompatibility(value) {
  if (typeof activeGameId !== "string" || activeGameId.length === 0) return;
  const normalized = Object.prototype.hasOwnProperty.call(compatibilityLabels, value) ? value : "unknown";
  gameCompatibilityStatus.textContent = compatibilityLabels[normalized];
  gameCompatibilitySelect.value = normalized;
  gameCompatibilitySelect.disabled = false;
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

let builtInKeyboard = null;
function renderBuiltInSoftKeyboard() {
  const softKeyboard = document.querySelector("#player .soft-keyboard");
  if (softKeyboard && softKeyboard.dataset.dos4allCompact !== "true") {
    softKeyboard.dataset.dos4allCompact = "true";
    renderKeyboard(softKeyboard);
  }
  if (builtInKeyboard !== softKeyboard) {
    builtInKeyboard = softKeyboard;
    releaseAllKeys();
    updateOverlayVisibility();
  }
}

const softKeyboardObserver = new MutationObserver(renderBuiltInSoftKeyboard);
softKeyboardObserver.observe(document.getElementById("player") ?? document.body, {
  childList: true,
  subtree: true
});
renderBuiltInSoftKeyboard();
new ResizeObserver(([entry]) => {
  document.getElementById("player-container").style.setProperty(
    "--keyboard-panel-height", `${Math.min(entry.contentRect.height * 0.65, 300)}px`
  );
}).observe(document.getElementById("player-container"));

function renderTapShortcuts() {
  const container = document.getElementById("dos4all-tap-shortcuts");
  if (!container || container.childElementCount > 0) return;
  for (let digit = 0; digit <= 9; digit++) {
    appendKey(container, [String(digit), 48 + digit]);
  }
  for (const key of functionKeys) appendKey(container, key);
}

renderTapShortcuts();

function renderTapRight() {
  const container = document.getElementById("dos4all-tap-right");
  if (!container || container.childElementCount > 0) return;
  for (const label of ["Y", "N", "A", "B", "C", "D", "E", "F", "G"]) {
    appendKey(container, [label, label.charCodeAt(0)]);
  }
}

renderTapRight();

function renderTouchControls() {
  const container = document.getElementById("touch-fallback");
  if (container.childElementCount > 0) return;
  renderKeyboard(container);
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
  dosJoystick.reset();
}

const mouseButton = createMouseButtons(() => commandInterface);
const dosJoystick = createDosJoystick((event) => commandInterface?.sendBackendEvent(event));
const gamepadMouse = createGamepadMouse(
  () => commandInterface,
  () => Boolean(commandInterface) && !directTouch.hidden && !paused &&
    document.getElementById("gamepad-menu").hidden,
  mouseButton,
  { getLeftClickKey: () => mouseMode === "lb" ? 102 : mouseMode === "rb" ? 103 : null }
);

function physicalInput(deviceId, id, down) {
  const pointer = `gamepad:${deviceId}:${id}`;
  if (!directTouch.hidden && (id === "key:102" || id === "key:103") &&
      gamepadMouse.button(deviceId, Number(id.slice(4)), down)) {
    releasePointer(pointer);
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
  dosJoystick.reset();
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
      document.getElementById(paused ? "pause-settings-button" : "pause-button").focus();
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
      resetJoystickEnabled(localStorage, activeGameId);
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

function syncDosJoystickMode() {
  const active = Boolean(commandInterface) && gamepadJoystickEnabled && !paused && directTouch.hidden;
  dosJoystick.setEnabled(active);
  joystickButton.setAttribute("aria-pressed", String(gamepadJoystickEnabled));
  joystickButton.classList.toggle("active", gamepadJoystickEnabled);
  joystickButton.title = gamepadJoystickEnabled
    ? "DOS joystick enabled: left stick moves; A/B are joystick buttons 1/2"
    : "Enable DOS joystick input for this game";
}

function setDosJoystickEnabled(enabled) {
  if (paused) return;
  try {
    // Save the preference immediately; syncDosJoystickMode activates it once ci-ready arrives.
    errorNode.hidden = true;
    errorNode.textContent = "";
    if (enabled && !directTouch.hidden) {
      hideDirectTouch();
      saveControlMode(null);
    }
    if (enabled) {
      const joystickInputs = [":axis:lx-", ":axis:lx+", ":axis:ly-", ":axis:ly+",
        ":key:96", ":key:97"];
      for (const pointer of [...pressedPointers.keys()]) {
        if (typeof pointer === "string" && joystickInputs.some((input) => pointer.endsWith(input))) {
          releasePointer(pointer);
        }
      }
    }
    if (activeGameId) {
      writeJoystickEnabled(localStorage, activeGameId, enabled);
    } else {
      errorNode.textContent = "Joystick mode applies to this session only because the game ID is unavailable.";
      errorNode.hidden = false;
    }
    gamepadJoystickEnabled = enabled;
    syncDosJoystickMode();
  } catch (error) {
    errorNode.textContent = error?.message || "Could not change DOS joystick mode.";
    errorNode.hidden = false;
    console.error("Dos4All DOS joystick mode failed", error);
  }
}

function toggleDosJoystick() {
  setDosJoystickEnabled(!gamepadJoystickEnabled);
}

function refreshGamepadMapping() {
  gamepadMapping = readGamepadMapping(localStorage, activeGameId, gameControlProfile);
  gamepadJoystickEnabled = activeGameId ? readJoystickEnabled(localStorage, activeGameId) : false;
  syncDosJoystickMode();
  const recommended = gameControlProfile?.status === "documented" &&
    !hasGamepadMapping(localStorage, activeGameId) && isGameProfileEnabled(localStorage, activeGameId);
  document.getElementById("pause-settings-button").title = recommended
    ? "Settings: suggested gamepad profile active" : "Game settings";
}
function renderMouseMode() {
  const labels = { off: "Mouse OFF", on: "Mouse ON", lb: "Mouse LB", rb: "Mouse RB" };
  pointerButton.textContent = labels[mouseMode];
  pointerButton.setAttribute("aria-pressed", String(mouseMode !== "off"));
  pointerButton.title = mouseMode === "lb"
    ? "Controller LB is assigned to left click. Tap to switch the left-click assignment to RB."
    : mouseMode === "rb"
      ? "Controller RB is assigned to left click. Tap to turn mouse off."
      : mouseMode === "on"
        ? "Mouse is on. Tap to assign left click to controller LB."
        : "Mouse is off. Tap to enable mouse mode.";
}

function hideDirectTouch() {
  gamepadMouse.release();
  gamepadMouse.release();
  touchMouseController?.releaseAll();
  touchMouseController = null;
  directTouch.hidden = true;
  mouseClickButton.hidden = true;
  mouseMode = "off";
  renderMouseMode();
  syncDosJoystickMode();
}

function setTouchMouseButton(button) {
  touchMouseController?.setTouchButton(button);
  touchMouseButton = button;
  const right = button === 1;
  mouseClickButton.textContent = "Click: " + (right ? "Right" : "Left");
  mouseClickButton.setAttribute("aria-pressed", String(right));
  mouseClickButton.setAttribute("aria-label", "Touch mouse button: " +
    (right ? "Right. Switch to left button" : "Left. Switch to right button"));
}

function toggleMouseClick() {
  if (touchMouseController && !paused) setTouchMouseButton(touchMouseButton === 0 ? 1 : 0);
}

async function cycleMouseMode() {
  if (!dosPlayer || paused) return;
  if (mouseMode === "off") {
    await toggleDirectTouch();
    return;
  }
  if (mouseMode === "on") {
    releaseGamepad();
    mouseMode = "lb";
  } else if (mouseMode === "lb") {
    releaseGamepad();
    mouseMode = "rb";
  } else {
    hideDirectTouch();
    saveControlMode(null);
    return;
  }
  renderMouseMode();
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
  if (!dosPlayer) return { ok: true, skipped: true };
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
  stopInitializationMonitor();
  stopStartupFallback();
  firstPictureVisible = false;
  updateOverlayVisibility();
  if (!keepLoading) hideLoading();
  releaseAllKeys();
  hideDirectTouch();
  setTouchMouseButton(0);
  const current = dosPlayer;
  dosJoystick.setEnabled(false);
  gamepadJoystickEnabled = false;
  joystickButton.setAttribute("aria-pressed", "false");
  joystickButton.classList.remove("active");
  const persistFiles = true;
  dosPlayer = null;
  await saveCoordinator.stop(current, persistFiles);
  if (generation !== launchGeneration) return false;
  paused = false;
  commandInterface = null;
  activeGameId = null;
  originalCycles = null;
  speedStatus.textContent = "";
  speedNotice.hidden = true;
  document.getElementById("save-button").hidden = false;
  document.getElementById("save-explanation").textContent =
    "Saves DOS files, not emulator save states.";
  gamepadMapping = null;
  gameControlProfile = null;
  gameControlError = "";
  document.getElementById("pause-settings-button").title = "Game settings";
  gamepadSettingsFromLibrary = false;
  document.body.classList.remove("settings-only");
  document.getElementById("gamepad-menu").hidden = true;
  touchFallback.hidden = true;
  document.getElementById("pause-menu").hidden = true;
  gameCompatibilityPanel.hidden = true;
  document.getElementById("pause-button").textContent = "Menu";
  document.getElementById("player").replaceChildren();
  errorNode.hidden = true;
  return true;
}

function setPaused(value) {
  if (!dosPlayer) return;
  paused = Boolean(value);
  document.body.classList.toggle("game-paused", paused);
  if (paused) {
    releaseAllKeys();
    hideDirectTouch();
    touchFallback.hidden = true;
    document.getElementById("gamepad-menu").hidden = true;
  }
  dosPlayer.setPaused(paused);
  syncDosJoystickMode();
  if (paused) void flushSaves();
  document.getElementById("pause-menu").hidden = !paused;
  if (paused) {
    refreshGameCompatibility();
    document.getElementById("resume-button").focus();
    requestLibraryState();
  } else {
    document.getElementById("pause-button").focus();
  }
  document.getElementById("pause-button").textContent = paused ? "Resume" : "Menu";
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
  document.getElementById("library-status").textContent =
    saving ? "Saving the loaded bundle; no new download." : "";
}

async function toggleControls() {
  try {
    if (!dosPlayer || paused) return;
    if (!touchFallback.hidden) {
      releaseAllKeys();
      touchFallback.hidden = true;
      saveControlMode(null);
      updateOverlayVisibility();
      return;
    }
    if (!commandInterface) {
      throw new Error("The game input interface is not ready yet.");
    }
    hideDirectTouch();
    renderTouchControls();
    touchFallback.hidden = false;
    saveControlMode("keyboard");
    updateOverlayVisibility();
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
    if (gamepadJoystickEnabled) {
      writeJoystickEnabled(localStorage, activeGameId, false);
      gamepadJoystickEnabled = false;
      syncDosJoystickMode();
    }
    releaseAllKeys();
    touchFallback.hidden = true;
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
    setTouchMouseButton(touchMouseButton);
    directTouch.hidden = false;
    mouseClickButton.hidden = false;
    mouseMode = "on";
    renderMouseMode();
    saveControlMode("pointer");
    updateOverlayVisibility();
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

let closingGame = false;
async function closeGame() {
  if (!dosPlayer || closingGame) return;
  closingGame = true;
  const button = document.getElementById("close-game-button");
  button.disabled = true;
  button.textContent = "Closing\u2026";
  try {
    // Return immediately. Native returnToLibrary hides the player and invokes
    // stop(), which persists pending DOS-file changes asynchronously.
    window.Dos4All.returnToLibrary();
  } catch (error) {
    document.getElementById("save-status").textContent =
      `Could not close the game: ${error?.message || error}`;
    console.error("Dos4All close game failed", error);
    closingGame = false;
    button.disabled = false;
    button.textContent = "Close game";
  }
}

async function launch(bundleUrl, gameId, title) {
  timingOrigin = performance.now();
  showLoading(title || "DOS game", "Preparing game files…");
  if (!(await stop(true))) return;
  // The player WebView is reused between games, so clear the previous
  // game's in-progress close state before exposing the next game.
  closingGame = false;
  const closeButton = document.getElementById("close-game-button");
  closeButton.disabled = false;
  closeButton.textContent = "Close game";
  const generation = launchGeneration;
  if (typeof window.Dos !== "function") {
    throw new Error("The packaged js-dos runtime is unavailable.");
  }
  const parsed = new URL(bundleUrl, location.origin);
  const allowedPath = ["/bundles/", "/installed/", "/sessions/"];
  if (parsed.origin !== location.origin || !allowedPath.some((root) => parsed.pathname.startsWith(root))) {
    throw new Error("The selected bundle is outside the local library.");
  }

  activeGameId = gameId;
  failureReportedGeneration = -1;
  document.getElementById("save-button").hidden = false;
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
      url: parsed.href,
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
      autoSave: true,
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
          stopInitializationMonitor();
          commandInterface = arg;
          syncDosJoystickMode();
          showLoading(null, "DOS is running · waiting for the game's first picture…");
          monitorStartup(arg, generation);
          restoreControlMode();
          applySavedSpeed(arg, generation);
        }
      }
    });
    monitorInitialization(dosPlayer, generation);
    markTiming("player-created");
  } catch (error) {
    await stop();
    throw error;
  }
}

window.Dos4AllPlayer = {
  openSettings() {
    if (dosPlayer && paused) window.Dos4All.openSettings();
  },
  setGameCompatibility,
  updateGameCompatibility,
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
      reportExoDosLaunchFailure("bundle-init", error?.stack || error?.message || "The bundle could not be started.");
      errorNode.textContent = error?.message || "The bundle could not be started.";
      errorNode.hidden = false;
      console.error("Dos4All player launch failed", error);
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
  cycleMouseMode() {
    return cycleMouseMode();
  },
  toggleMouseClick() {
    toggleMouseClick();
  },
  toggleDosJoystick() {
    toggleDosJoystick();
  },
  toggleGamepadSettings() {
    toggleGamepadSettings();
  },
  openDefaultGamepadSettings() {
    if (!activeGameId) openGamepadSettings("default", true);
  },
  gamepadButton(deviceId, keyCode, down) {
    if (menuNavigation.button(deviceId, keyCode, down)) return;
    const joystickButton = keyCode === 96 ? 0 : keyCode === 97 ? 1 : null;
    if (joystickButton !== null) dosJoystick.setButton(joystickButton, down);
    if (gamepadJoystickEnabled && !paused && directTouch.hidden && joystickButton !== null) return;
    physicalInput(deviceId, `key:${keyCode}`, down);
  },
  gamepadAxes(deviceId, lx, ly, hx, hy, rx, ry, lt, rt) {
    if (menuNavigation.axes(deviceId, lx, ly, hx, hy)) return;
    const joystickActive = gamepadJoystickEnabled && !paused && directTouch.hidden;
    dosJoystick.setAxes(lx, ly);
    if (!directTouch.hidden) gamepadMouse.axes(deviceId, lx, ly, rx, ry);
    for (const [axis, value] of Object.entries({ lx, ly, hx, hy, rx, ry, lt, rt })) {
      if (joystickActive && ["lx", "ly"].includes(axis)) continue;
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
  closeGame() {
    return closeGame();
  },
  flushSaves() {
    return flushSaves();
  }
};

document.addEventListener("visibilitychange", () => {
  if (document.hidden) void flushSaves();
});
