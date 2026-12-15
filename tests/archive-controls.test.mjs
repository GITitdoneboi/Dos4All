import assert from "node:assert/strict";
import {readFile} from "node:fs/promises";
import test from "node:test";
import {
  readGamepadMapping, setGameProfileEnabled, validateControlCatalogue, writeGamepadMapping
} from "../android-app/app/src/main/assets/player/gamepad.js";

test("Archive recommendations preserve saved override and global fallback precedence", async () => {
  const catalogue = validateControlCatalogue(JSON.parse(await readFile(
    new URL("../control-profiles/archive-catalogue.json", import.meta.url), "utf8")));
  const id = "internet-archive:textinv";
  const profile = catalogue.games[id];
  const data = new Map();
  const storage = {
    getItem: key => data.has(key) ? data.get(key) : null,
    setItem: (key, value) => data.set(key, value),
    removeItem: key => data.delete(key)
  };
  const mapped = readGamepadMapping(storage, id, profile);
  assert.equal(mapped["key:108"], 32);
  mapped["key:108"] = 257;
  writeGamepadMapping(storage, id, mapped);
  assert.equal(readGamepadMapping(storage, id, profile)["key:108"], 257);
  data.delete("dos4all-gamepad-map:" + encodeURIComponent(id));
  setGameProfileEnabled(storage, id, false);
  assert.equal(readGamepadMapping(storage, id, profile)["key:108"], 257);
});
