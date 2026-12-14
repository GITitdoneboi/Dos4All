const errorNode = document.getElementById("player-error");
const titleNode = document.getElementById("game-title");
const database = "dos4all-player";
const storeName = "game-saves";
let dosPlayer = null;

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
  if (dosPlayer) {
    const current = dosPlayer;
    dosPlayer = null;
    await current.stop();
  }
  document.getElementById("player").replaceChildren();
  errorNode.hidden = true;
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
      onEvent: (event) => {
        if (event === "emu-ready") console.info("Dos4All: local js-dos runtime ready");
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
    dosPlayer?.setPaused(Boolean(paused));
  }
};
