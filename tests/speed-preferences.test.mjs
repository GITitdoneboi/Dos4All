import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/speed-preferences.js", import.meta.url),
  "utf8"
);
const helperUrl = `data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const { readSpeedPreference, writeSpeedMode, speedEvents } = await import(helperUrl);

function createStorage() {
  const values = new Map();
  return {
    getItem: (key) => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: (key) => values.delete(key),
    size: () => values.size
  };
}

test("speed overrides are per game and default to the original config", () => {
  const storage = createStorage();
  assert.deepEqual(readSpeedPreference(storage, "classic:skyroads"), { mode: "original", disabledMax: false });
  writeSpeedMode(storage, "classic:skyroads", "486");
  assert.equal(readSpeedPreference(storage, "classic:skyroads").mode, "486");
  assert.equal(readSpeedPreference(storage, "classic:other").mode, "original");
  writeSpeedMode(storage, "classic:skyroads", "original");
  assert.equal(storage.size(), 0);
  assert.throws(() => writeSpeedMode(storage, "classic:skyroads", "warp"));
  storage.setItem("dos4all-cpu-speed:classic%3Abad", "warp");
  assert.equal(readSpeedPreference(storage, "classic:bad").mode, "original");
});

test("a previously saved Max mode is disabled and can be replaced explicitly", () => {
  const storage = createStorage();
  storage.setItem("dos4all-cpu-speed:classic%3Askyroads", "max");
  assert.deepEqual(readSpeedPreference(storage, "classic:skyroads"), { mode: "original", disabledMax: true });
  assert.throws(() => speedEvents("max", 3000));
  writeSpeedMode(storage, "classic:skyroads", "486");
  assert.deepEqual(readSpeedPreference(storage, "classic:skyroads"), { mode: "486", disabledMax: false });
});

test("speed events disable auto-adjust for fixed speeds and restore original cycles", () => {
  assert.deepEqual(speedEvents("486", 3000), ["auto_adjust:0", "cycles:20000"]);
  assert.deepEqual(speedEvents("original", 3000), ["auto_adjust:0", "cycles:3000"]);
  assert.deepEqual(speedEvents("original", null), []);
});
