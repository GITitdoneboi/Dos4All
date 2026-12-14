import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/speed-preferences.js", import.meta.url),
  "utf8"
);
const helperUrl = `data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const { readSpeedMode, writeSpeedMode, speedEvents } = await import(helperUrl);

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
  assert.equal(readSpeedMode(storage, "classic:skyroads"), "original");
  writeSpeedMode(storage, "classic:skyroads", "max");
  assert.equal(readSpeedMode(storage, "classic:skyroads"), "max");
  assert.equal(readSpeedMode(storage, "classic:other"), "original");
  writeSpeedMode(storage, "classic:skyroads", "original");
  assert.equal(storage.size(), 0);
  assert.throws(() => writeSpeedMode(storage, "classic:skyroads", "warp"));
  storage.setItem("dos4all-cpu-speed:classic%3Abad", "warp");
  assert.equal(readSpeedMode(storage, "classic:bad"), "original");
});

test("speed events disable auto-adjust for fixed speeds and restore original cycles", () => {
  assert.deepEqual(speedEvents("486", 3000), ["auto_adjust:0", "cycles:20000"]);
  assert.deepEqual(speedEvents("max", 3000), ["auto_adjust:1"]);
  assert.deepEqual(speedEvents("original", 3000), ["auto_adjust:0", "cycles:3000"]);
  assert.deepEqual(speedEvents("original", null), []);
});
