const errorNode = document.getElementById("player-error");
const titleNode = document.getElementById("game-title");
const database = "dos4all-player";
const storeName = "game-saves";
let dosPlayer = null;
let commandInterface = null;
let paused = false;
let touchProfile = null;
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

document.addEventListener("pointerdown", (event) => {
  const button = event.target.closest("[data-key-code]");
  if (!button) return;
  event.preventDefault();
  button.setPointerCapture(event.pointerId);
  pressKey(event.pointerId, Number(button.dataset.keyCode));
});
document.addEventListener("pointerup", (event) => releasePointer(event.pointerId));
document.addEventListener("pointercancel", (event) => releasePointer(event.pointerId));
window.addEventListener("blur", releaseAllKeys);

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
  releaseAllKeys();
  if (dosPlayer) {
    const current = dosPlayer;
    dosPlayer = null;
    await current.stop();
  }
  paused = false;
  commandInterface = null;
  document.getElementById("touch-fallback").hidden = true;
  document.getElementById("controls-button").textContent = "Controls";
  document.getElementById("pause-menu").hidden = true;
  document.getElementById("pause-button").textContent = "Pause";
  document.getElementById("player").replaceChildren();
  errorNode.hidden = true;
}

function setPaused(value) {
  if (!dosPlayer) return;
  paused = Boolean(value);
  if (paused) {
    releaseAllKeys();
    document.getElementById("touch-fallback").hidden = true;
    document.getElementById("controls-button").textContent = "Controls";
  }
  dosPlayer.setPaused(paused);
  document.getElementById("pause-menu").hidden = !paused;
  document.getElementById("pause-button").textContent = paused ? "Resume" : "Pause";
}

async function toggleControls() {
  try {
    if (!dosPlayer || paused) return;
    const container = document.getElementById("touch-fallback");
    if (!container.hidden) {
      releaseAllKeys();
      container.hidden = true;
      document.getElementById("controls-button").textContent = "Controls";
      return;
    }
    if (!commandInterface) {
      throw new Error("The game input interface is not ready yet.");
    }
    const profile = await loadTouchProfile();
    renderTouchControls(profile);
    container.hidden = false;
    document.getElementById("controls-button").textContent = "Hide controls";
  } catch (error) {
    errorNode.textContent = error?.message || "Could not load touch controls.";
    errorNode.hidden = false;
    console.error("Dos4All touch controls failed", error);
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

async function launch(bundleUrl, gameId, title) {
  await stop();
  if (typeof window.Dos !== "function") {
    throw new Error("The packaged js-dos runtime is unavailable.");
  }
  const parsed = new URL(bundleUrl, location.origin);
  if (parsed.origin !== location.origin || !parsed.pathname.startsWith("/bundles/")) {
    throw new Error("The selected bundle is outside the local library.");
  }

  titleNode.textContent = title || "DOS game";
  errorNode.hidden = true;
  try {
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
      renderAspect: "Fit",
      imageRendering: "pixelated",
      workerThread: true,
      offscreenCanvas: false,
      theme: "dark",
      onEvent: (event, arg) => {
        if (event === "emu-ready") console.info("Dos4All: local js-dos runtime ready");
        if (event === "ci-ready") commandInterface = arg;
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
  saveProgress() {
    return saveProgress();
  }
};
