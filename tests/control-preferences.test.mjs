import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/control-preferences.js", import.meta.url),
  "utf8"
);
const helperUrl = `data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const { readControlMode, writeControlMode } = await import(helperUrl);

function createStorage() {
  const values = new Map();
  return {
    getItem: (key) => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: (key) => values.delete(key)
  };
}

test("control overrides persist independently for each game", () => {
  const storage = createStorage();
  writeControlMode(storage, "game/one", "pointer");
  writeControlMode(storage, "game two", "keyboard");

  assert.equal(readControlMode(storage, "game/one"), "pointer");
  assert.equal(readControlMode(storage, "game two"), "keyboard");
  assert.equal(readControlMode(storage, "game three"), null);

  writeControlMode(storage, "game/one", null);
  assert.equal(readControlMode(storage, "game/one"), null);
});

test("invalid saved modes and empty game identifiers are rejected", () => {
  const storage = createStorage();
  storage.setItem("dos4all-control-mode:broken", "paddle");

  assert.throws(() => readControlMode(storage, "broken"), /saved control override is invalid/);
  assert.throws(() => writeControlMode(storage, "broken", "paddle"), /control override is invalid/);
  assert.throws(() => readControlMode(storage, ""), /game identifier is required/);
});
