import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/gamepad.js", import.meta.url),
  "utf8"
);
const {
  axisDirections, gamepadInputs, hasGamepadMapping, isGameProfileEnabled,
  loadControlCatalogue, readDefaultGamepadMapping, setGameProfileEnabled,
  readGamepadMapping, resetDefaultGamepadMapping, resetGamepadMapping,
  readJoystickEnabled, resetJoystickEnabled, writeJoystickEnabled,
  validateControlCatalogue, writeDefaultGamepadMapping, writeGamepadMapping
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

test("DOS joystick mode is saved per game and defaults off", () => {
  const storage = createStorage();
  assert.equal(readJoystickEnabled(storage, "one"), false);
  assert.equal(readJoystickEnabled(storage, "two"), false);
  writeJoystickEnabled(storage, "one", true);
  assert.equal(readJoystickEnabled(storage, "one"), true);
  assert.equal(readJoystickEnabled(storage, "two"), false);
  writeJoystickEnabled(storage, "one", false);
  assert.equal(readJoystickEnabled(storage, "one"), false);
  writeJoystickEnabled(storage, "two", true);
  assert.equal(readJoystickEnabled(storage, "two"), true);
  resetJoystickEnabled(storage, "two");
  assert.equal(readJoystickEnabled(storage, "two"), false);
  assert.throws(() => writeJoystickEnabled(storage, "one", 1), /boolean/);
  storage.setItem("dos4all-gamepad-joystick:bad", "yes");
  assert.throws(() => readJoystickEnabled(storage, "bad"), /invalid/);
  assert.throws(() => readJoystickEnabled(storage, ""), /identifier/);
});

test("stick and trigger deadzones release both directions at rest", () => {
  assert.deepEqual(axisDirections("lx", -0.8), [["axis:lx-", true], ["axis:lx+", false]]);
  assert.deepEqual(axisDirections("lx", 0.1), [["axis:lx-", false], ["axis:lx+", false]]);
  assert.deepEqual(axisDirections("lx", 0.8), [["axis:lx-", false], ["axis:lx+", true]]);
  assert.deepEqual(axisDirections("lt", 0.9), [["axis:lt-", false], ["axis:lt+", true]]);
  assert.throws(() => axisDirections("invalid", 0), /Invalid/);
});

test("packaged catalogue uses explicit provider identities and source-backed recommendations", async () => {
  const catalogue = JSON.parse(await readFile(new URL("../control-profiles/catalogue.json", import.meta.url), "utf8"));
  const loaded = await loadControlCatalogue(async (url) => {
    assert.equal(url, "bundled");
    return {ok: true, json: async () => catalogue};
  }, "bundled");
  assert.equal(loaded, catalogue);
  assert.equal(Object.keys(catalogue.games).length, 376);
  assert.equal(catalogue.games["classicdosgames:skyroads"].status, "unknown");
  assert.equal(catalogue.games["classicdosgames:doom19s"].status, "documented");
  assert.equal(catalogue.games["classicdosgames:missing"], undefined);
  assert.equal(catalogue.games["local:skyroads"], undefined);
  const doom = catalogue.games["classicdosgames:doom19s"];
  assert.equal(doom.recommendation["key:96"], 341);
  assert.match(doom.evidence, /not been independently verified/);
});

test("profiles respect global defaults, saved overrides, legacy partial maps, and opt-out", async () => {
  const catalogue = JSON.parse(await readFile(new URL("../control-profiles/catalogue.json", import.meta.url), "utf8"));
  const profile = validateControlCatalogue(catalogue).games["classicdosgames:doom19s"];
  const storage = createStorage();
  const game = "classicdosgames:doom19s";
  const defaults = readDefaultGamepadMapping(storage);
  defaults["key:97"] = 65;
  defaults["key:98"] = 66;
  writeDefaultGamepadMapping(storage, defaults);
  assert.equal(readGamepadMapping(storage, game, profile)["key:97"], 32);
  assert.equal(readGamepadMapping(storage, "classicdosgames:skyroads", catalogue.games["classicdosgames:skyroads"])["key:97"], 65);
  assert.equal(readGamepadMapping(storage, game, profile)["key:98"], 66);
  storage.setItem("dos4all-gamepad-map:" + encodeURIComponent(game), '{"key:23":257,"key:96":67}');
  assert.equal(readGamepadMapping(storage, game, profile)["key:96"], 67);
  assert.equal(readGamepadMapping(storage, game, profile)["key:97"], 65);
  resetGamepadMapping(storage, game);
  setGameProfileEnabled(storage, game, false);
  assert.equal(isGameProfileEnabled(storage, game), false);
  assert.equal(readGamepadMapping(storage, game, profile)["key:97"], 65);
  setGameProfileEnabled(storage, game, true);
  assert.equal(readGamepadMapping(storage, game, profile)["key:97"], 32);
});

test("researched release profiles preserve documented control distinctions", async () => {
  const catalogue = validateControlCatalogue(JSON.parse(await readFile(
    new URL("../control-profiles/catalogue.json", import.meta.url), "utf8"
  )));
  const games = catalogue.games;
  assert.equal(Object.values(games).filter((game) => game.status === "documented").length, 32);
  assert.equal(games["classicdosgames:xmaslm93"].recommendation["axis:ly-"], 81);
  assert.equal(games["classicdosgames:xmaslm93"].recommendation["key:19"], 265);
  assert.equal(games["classicdosgames:ccomic5"].recommendation["key:97"], 342);
  assert.match(games["classicdosgames:ccomic5"].evidence, /cannot bind fire \(Insert\)/);
  assert.equal(games["classicdosgames:mdwfull"].recommendation["key:96"], 340);
  assert.match(games["classicdosgames:mdwfull"].evidence, /tap, not held/);
  assert.equal(games["classicdosgames:abuse200"].recommendation["axis:lx-"], 263);
  assert.match(games["classicdosgames:abuse200"].evidence, /not mouse aiming or firing/);
  assert.equal(games["classicdosgames:k6_demo"].recommendation["key:96"], 341);
  assert.equal(games["classicdosgames:k6_demo"].recommendation["key:99"], 32);
  assert.equal(games["classicdosgames:catacomb"].recommendation["key:100"], 66);
  assert.match(games["classicdosgames:castle"].evidence, /Text commands still require a keyboard/);
  assert.equal(games["classicdosgames:hexx14"].recommendation["key:102"], 85);
  assert.equal(games["classicdosgames:hexx14"].recommendation["key:103"], 82);
  assert.match(games["classicdosgames:hexx14"].evidence, /still requires pointer/);
  assert.match(games["classicdosgames:hugo1"].evidence, /same direction again to stop/);
  assert.equal(games["classicdosgames:jetpak15"].recommendation["key:96"], 342);
  assert.equal(games["classicdosgames:jetpak15"].recommendation["key:97"], 341);
  assert.equal(games["classicdosgames:jumpbump"].recommendation["key:96"], 265);
  assert.match(games["classicdosgames:jumpbump"].evidence, /another rabbit/);
  assert.equal(games["classicdosgames:micro"].recommendation["axis:ly-"], 81);
  assert.equal(games["classicdosgames:micro"].recommendation["axis:lx-"], 83);
  assert.match(games["classicdosgames:micro"].evidence, /not been independently confirmed/);
  assert.equal(games["classicdosgames:robbo"].recommendation["key:96"], 32);
  assert.match(games["classicdosgames:robbo"].evidence, /costs a life/);
  assert.equal(games["classicdosgames:alpman11"].recommendation["key:97"], 84);
  assert.equal(games["classicdosgames:aspetra"].recommendation["key:97"], 256);
  assert.equal(games["classicdosgames:ballon20"].recommendation["key:96"], 32);
  assert.equal(games["classicdosgames:bodyblow"].recommendation["axis:ly-"], 69);
  assert.match(games["classicdosgames:bodyblow"].evidence, /diagonal moves/i);
  assert.equal(games["classicdosgames:brix1"].recommendation["key:96"], 32);
  assert.equal(games["classicdosgames:bm2demo"].recommendation["key:108"], 80);
  assert.equal(games["classicdosgames:capflag5"].recommendation["key:97"], 78);
  assert.equal(games["classicdosgames:blnwar11"].status, "unknown");
  assert.match(games["classicdosgames:blnwar11"].evidence, /mouse-only/);
  assert.equal(games["classicdosgames:charlie"].recommendation["key:96"], 342);
  assert.equal(games["classicdosgames:crushr32"].recommendation["key:96"], 77);
  assert.equal(games["classicdosgames:crushc22"].recommendation["key:96"], 32);
  assert.equal(games["classicdosgames:cshuf15"].recommendation["key:97"], 256);
  assert.match(games["classicdosgames:cyclones"].evidence, /does not cover movement/);
  assert.match(games["classicdosgames:CybFull"].evidence, /touch pointer/);
  assert.equal(games["classicdosgames:PlusFull"].recommendation["key:108"], 80);
  assert.match(games["classicdosgames:dgendemo"].evidence, /numeric keypad/);
  assert.equal(games["classicdosgames:dotso11"].recommendation["key:97"], 32);
  assert.equal(games["classicdosgames:em"].recommendation["key:96"], 265);
  assert.equal(games["classicdosgames:evasiv12"].recommendation["key:97"], 342);
  assert.equal(games["classicdosgames:acfreew"].status, "unknown");
  assert.equal(games["classicdosgames:acfreew"].research[1].document, "readme.txt");
  assert.equal(games["classicdosgames:bman210"].status, "unknown");
  assert.equal(games["classicdosgames:bman210"].recommendation, undefined);
  assert.match(games["classicdosgames:bman210"].evidence, /mouse-based play/);
  assert.equal(games["classicdosgames:bman210"].research[1].document, "BMAN2.DOC");
  for (const [id, game] of Object.entries(games)) {
    for (const entry of game.research ?? []) {
      assert.match(entry.date, /^\d{4}-\d{2}-\d{2}$/, id);
      assert.equal(new URL(entry.source).protocol, "https:", id);
      assert.ok(entry.method && entry.result, id);
    }
  }
});

test("invalid catalogue, HTTP errors and offline fetches are reported", async () => {
  const bad = {version: 1, games: {"classicdosgames:one": {
    title: "One", status: "documented", evidence: "Source", sources: ["https://example.com"],
    controls: [{key: 32, action: "Jump"}], recommendation: {"key:96": 65}
  }}};
  assert.throws(() => validateControlCatalogue(bad), /Invalid documented/);
  assert.throws(() => validateControlCatalogue({version: 2, games: {}}), /invalid/);
  assert.throws(() => validateControlCatalogue({version: 1, games: {"classicdosgames:one": {
    title: "One", status: "unknown", recommendation: {"key:96": 32}
  }}}), /Unknown profile/);
  await assert.rejects(loadControlCatalogue(async () => ({ok: false, status: 404}), "local"), /404/);
  await assert.rejects(loadControlCatalogue(async () => { throw new Error("offline"); }, "local"), /offline/);
  assert.equal(readGamepadMapping(createStorage(), "local:one")["key:97"], 341);
});
