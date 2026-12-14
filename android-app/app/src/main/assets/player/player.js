import { createTouchMouseController, fitLetterboxedRect } from "./touch-mouse.js";
import { readControlMode, writeControlMode } from "./control-preferences.js";
import { axisDirections, gamepadInputs, keyChoices, readGamepadMapping, writeGamepadMapping } from "./gamepad.js";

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
let launchGeneration = 0;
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

function renderTouchControls(profile) {
  const container = document.getElementById("touch-fallback");
  if (container.childElementCount > 0) return;
  for (const group of ["dpad", "actions"]) {
    const cluster = document.createElement("div");
    cluster.id = group === "dpad" ? "touch-dpad" : "touch-actions";
    cluster.className = "touch-cluster";
    for (const control of profile.fallbackControls.filter((item) => item.group === group)) {
      const button = document.createElement("button");
      button.type = "button";
      button.className = "touch-key";
      button.textContent = control.label;
      button.setAttribute("aria-label", control.id);
      button.style.gridColumn = String(control.column);
      button.style.gridRow = String(control.row);
      button.dataset.keyCode = String(control.keyCode);
      cluster.appendChild(button);
    }
    container.appendChild(cluster);
  }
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
  for (const keyCode of pressedKeyCounts.keys()) {
    commandInterface?.sendKeyEvent(keyCode, false);
  }
  pressedPointers.clear();
  pressedKeyCounts.clear();
}

function physicalInput(deviceId, id, down) {
  const pointer = `gamepad:${deviceId}:${id}`;
  if (!down) {
    releasePointer(pointer);
  } else if (commandInterface && !paused && document.getElementById("gamepad-menu").hidden) {
    const key = gamepadMapping?.[id];
    if (key !== undefined && key !== null) pressKey(pointer, key);
  }
}

function releaseGamepad(deviceId = null) {
  const prefix = deviceId === null ? "gamepad:" : `gamepad:${deviceId}:`;
  for (const pointer of pressedPointers.keys()) {
    if (typeof pointer === "string" && pointer.startsWith(prefix)) releasePointer(pointer);
  }
}

function toggleGamepadSettings() {
  const menu = document.getElementById("gamepad-menu");
  if (!menu.hidden) {
    menu.hidden = true;
    return;
  }
  if (!activeGameId || !gamepadMapping) return;
  releaseGamepad();
  const mappings = document.getElementById("gamepad-mappings");
  const status = document.getElementById("gamepad-status");
  status.textContent = "";
  mappings.replaceChildren();
  for (const [id, label] of gamepadInputs) {
    const row = document.createElement("label");
    const title = document.createElement("span");
    title.textContent = label;
    const select = document.createElement("select");
    for (const [key, name] of keyChoices) {
      const option = document.createElement("option");
      option.value = key === null ? "" : String(key);
      option.textContent = name;
      option.selected = gamepadMapping[id] === key;
      select.appendChild(option);
    }
    select.addEventListener("change", () => {
      const previous = gamepadMapping[id];
      gamepadMapping[id] = select.value === "" ? null : Number(select.value);
      try {
        writeGamepadMapping(localStorage, activeGameId, gamepadMapping);
        status.textContent = "";
      } catch (error) {
        gamepadMapping[id] = previous;
        select.value = previous === null ? "" : String(previous);
        status.textContent = error?.message || "Could not save gamepad mapping.";
        console.error("Dos4All gamepad mapping save failed", error);
      }
    });
    row.append(title, select);
    mappings.appendChild(row);
  }
  menu.hidden = false;
}

function hideDirectTouch() {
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

async function stop() {
  const generation = ++launchGeneration;
  releaseAllKeys();
  hideDirectTouch();
  if (dosPlayer) {
    const current = dosPlayer;
    dosPlayer = null;
    await current.stop();
  }
  if (generation !== launchGeneration) return false;
  paused = false;
  commandInterface = null;
  activeGameId = null;
  hostedSession = false;
  document.getElementById("save-button").hidden = false;
  document.getElementById("save-explanation").textContent =
    "Game files are saved separately from the imported bundle.";
  gamepadMapping = null;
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
  document.getElementById("pause-menu").hidden = !paused;
  document.getElementById("pause-button").textContent = paused ? "Resume" : "Pause";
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
    touchMouseController = createTouchMouseController(
      commandInterface,
      () => {
        const bounds = document.getElementById("player").getBoundingClientRect();
        return fitLetterboxedRect(bounds, commandInterface.width(), commandInterface.height());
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
  if (!(await stop())) return;
  const generation = launchGeneration;
  if (typeof window.Dos !== "function") {
    throw new Error("The packaged js-dos runtime is unavailable.");
  }
  const parsed = new URL(bundleUrl, location.origin);
  const allowedPath = dosboxConf === null ? "/bundles/" : "/hosted/";
  if (parsed.origin !== location.origin || !parsed.pathname.startsWith(allowedPath)) {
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
    gamepadMapping = readGamepadMapping(localStorage, gameId);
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
      renderAspect: "Fit",
      imageRendering: "pixelated",
      workerThread: true,
      offscreenCanvas: false,
      theme: "dark",
      onEvent: (event, arg) => {
        if (generation !== launchGeneration) return;
        if (event === "emu-ready") console.info("Dos4All: local js-dos runtime ready");
        if (event === "ci-ready") {
          commandInterface = arg;
          restoreControlMode();
        }
      }
    });
  } catch (error) {
    await stop();
    throw error;
  }
}

window.Dos4AllPlayer = {
  async launch(bundleUrl, gameId, title) {
    try {
      await launch(bundleUrl, gameId, title);
    } catch (error) {
      errorNode.textContent = error?.message || "The bundle could not be started.";
      errorNode.hidden = false;
      console.error("Dos4All player launch failed", error);
    }
  },
  async launchHosted(bundleUrl, gameId, title, dosboxConf) {
    try {
      await launch(bundleUrl, gameId, title, dosboxConf);
    } catch (error) {
      errorNode.textContent = error?.message || "The online game could not be started.";
      errorNode.hidden = false;
      console.error("Dos4All online player launch failed", error);
    }
  },
  async stop() {
    await stop();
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
  gamepadButton(deviceId, keyCode, down) {
    physicalInput(deviceId, `key:${keyCode}`, down);
  },
  gamepadAxes(deviceId, lx, ly, hx, hy, rx, ry, lt, rt) {
    for (const [axis, value] of Object.entries({ lx, ly, hx, hy, rx, ry, lt, rt })) {
      for (const [id, down] of axisDirections(axis, value)) physicalInput(deviceId, id, down);
    }
  },
  releaseGamepad(deviceId = null) {
    releaseGamepad(deviceId);
  },
  saveProgress() {
    return saveProgress();
  }
};
