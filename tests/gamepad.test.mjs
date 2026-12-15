import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/gamepad.js", import.meta.url),
  "utf8"
);
const {
  axisDirections, gamepadInputs, hasGamepadMapping, readDefaultGamepadMapping,
  readGamepadMapping, resetDefaultGamepadMapping, resetGamepadMapping,
  writeDefaultGamepadMapping, writeGamepadMapping
} =
  await import(`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`);

function createStorage() {
  const entries = new Map();
  return {
    getItem: (key) => entries.get(key) ?? null,
    setItem: (key, value) => entries.set(key, value),
    removeItem: (key) => entries.delete(key)
  };
}

test("controller mappings persist per game, including unmapped controls", () => {
  const storage = createStorage();
  const one = readGamepadMapping(storage, "one");
  one["key:96"] = 65;
  one["axis:lx-"] = null;
  writeGamepadMapping(storage, "one", one);

  assert.equal(readGamepadMapping(storage, "one")["key:96"], 65);
  assert.equal(readGamepadMapping(storage, "one")["axis:lx-"], null);
  assert.equal(readGamepadMapping(storage, "two")["key:96"], 32);
  assert.equal(new Set(gamepadInputs.map(([id]) => id)).size, gamepadInputs.length);
});

test("global defaults apply to new games and reset restores inheritance", () => {
  const storage = createStorage();
  const defaults = readDefaultGamepadMapping(storage);
  defaults["key:96"] = 65;
  writeDefaultGamepadMapping(storage, defaults);
  assert.equal(readGamepadMapping(storage, "one")["key:96"], 65);
  assert.equal(hasGamepadMapping(storage, "one"), false);

  const custom = readGamepadMapping(storage, "one");
  custom["key:96"] = 66;
  writeGamepadMapping(storage, "one", custom);
  defaults["key:96"] = 67;
  writeDefaultGamepadMapping(storage, defaults);
  assert.equal(readGamepadMapping(storage, "one")["key:96"], 66);
  assert.equal(readGamepadMapping(storage, "two")["key:96"], 67);
  assert.equal(hasGamepadMapping(storage, "one"), true);
  resetGamepadMapping(storage, "one");
  assert.equal(hasGamepadMapping(storage, "one"), false);
  assert.equal(readGamepadMapping(storage, "one")["key:96"], 67);
  resetDefaultGamepadMapping(storage);
  assert.equal(readGamepadMapping(storage, "one")["key:96"], 32);
});

test("legacy center mappings load without exposing or breaking other bindings", () => {
  const storage = createStorage();
  storage.setItem("dos4all-gamepad-map:old", '{"key:23":257,"key:96":65}');
  const mapping = readGamepadMapping(storage, "old");
  assert.equal(mapping["key:96"], 65);
  assert.equal(mapping["key:23"], undefined);
  assert.ok(gamepadInputs.every(([id]) => id !== "key:23"));
  writeGamepadMapping(storage, "old", mapping);
  assert.equal(readGamepadMapping(storage, "old")["key:96"], 65);
});

test("invalid saved or new mappings are rejected", () => {
  const storage = createStorage();
  storage.setItem("dos4all-gamepad-map:bad", '{"key:96":9999}');
  assert.throws(() => readGamepadMapping(storage, "bad"), /invalid/);
  const mapping = readGamepadMapping(storage, "one");
  mapping["key:96"] = 9999;
  assert.throws(() => writeGamepadMapping(storage, "one", mapping), /invalid/);
  assert.throws(() => readGamepadMapping(storage, ""), /identifier/);
});

test("stick and trigger deadzones release both directions at rest", () => {
  assert.deepEqual(axisDirections("lx", -0.8), [["axis:lx-", true], ["axis:lx+", false]]);
  assert.deepEqual(axisDirections("lx", 0.1), [["axis:lx-", false], ["axis:lx+", false]]);
  assert.deepEqual(axisDirections("lx", 0.8), [["axis:lx-", false], ["axis:lx+", true]]);
  assert.deepEqual(axisDirections("lt", 0.9), [["axis:lt-", false], ["axis:lt+", true]]);
  assert.throws(() => axisDirections("invalid", 0), /Invalid/);
});
