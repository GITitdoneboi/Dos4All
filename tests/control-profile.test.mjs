import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const profilePath = new URL("../control-profiles/default.json", import.meta.url);
const profile = JSON.parse(await readFile(profilePath, "utf8"));

test("default fallback profile has valid unique keyboard controls", () => {
  assert.equal(profile.schemaVersion, 1);
  assert.equal(profile.id, "default");
  assert.ok(Array.isArray(profile.fallbackControls));
  assert.equal(profile.logicalDisplay.aspectRatio, "4:3");
  assert.equal(
    profile.logicalDisplay.width / profile.logicalDisplay.height,
    4 / 3
  );

  const ids = new Set();
  for (const control of profile.fallbackControls) {
    assert.ok(control.id);
    assert.ok(!ids.has(control.id), `duplicate control ${control.id}`);
    ids.add(control.id);
    assert.ok(Number.isInteger(control.keyCode));
    assert.ok(control.keyCode >= 0 && control.keyCode <= 511);
    assert.ok(["dpad", "actions"].includes(control.group));
    assert.ok(control.row >= 1 && control.row <= 3);
    assert.ok(control.column >= 1 && control.column <= 3);
  }
  for (const direction of ["up", "down", "left", "right"]) {
    assert.ok(ids.has(direction));
  }
});

test("fallback mode is opt-in and does not replace bundle control layers", () => {
  assert.equal(profile.mapping["virtual-keyboard"].fallbackOnly, true);
  assert.equal(
    profile.mapping["bundle-defined-touch"].target,
    "jsdos-control-layers"
  );
  assert.ok(profile.inputModes.includes("direct-touch"));
  assert.equal(profile.directTouch.mouseButton, 0);
  assert.equal(profile.directTouch.rightClickButton, 1);
  assert.ok(!profile.inputModes.includes("paddle"));
  assert.ok(!profile.inputModes.includes("external-gamepad"));
});

test("touch overlay includes 0-9, F1-F12 and a full keyboard without numpad", async () => {
  const source = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url),
    "utf8"
  );
  assert.match(source, /id = "touch-shortcuts"/);
  assert.match(source, /id = "touch-keyboard"/);
  assert.match(source, /for \(let digit = 0; digit <= 9; digit\+\+\)/);
  assert.match(source, /for \(let functionKey = 1; functionKey <= 12; functionKey\+\+\)/);
  assert.doesNotMatch(source, /numpad|Numpad|NUMPAD/i);
  for (const label of ["Esc", "Tab", "Caps", "Shift", "Enter", "Bksp", "Ctrl", "Alt", "Space"]) {
    assert.match(source, new RegExp(`\\["${label}"`));
  }
});

test("built-in soft keyboard receives a compact visible shortcut strip", async () => {
  const source = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url),
    "utf8"
  );
  assert.match(source, /renderBuiltInSoftKeyboard/);
  assert.match(source, /dos4all-soft-shortcuts/);
  assert.match(source, /softKeyboard\.replaceChildren\(overlay\)/);
  assert.match(source, /for \(let functionKey = 1; functionKey <= 12; functionKey\+\+\)/);
});

test("tap-reveal controls contain their own single-row shortcut bar", async () => {
  const html = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.html", import.meta.url),
    "utf8"
  );
  const css = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.css", import.meta.url),
    "utf8"
  );
  const source = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url),
    "utf8"
  );
  assert.match(html, /id="dos4all-tap-shortcuts"/);
  assert.match(css, /grid-template-columns: repeat\(22,/);
  assert.match(css, /repeat\(22, minmax\(0, 1fr\)\)/);
  assert.match(css, /body\.overlay-idle #dos4all-tap-shortcuts/);
  assert.match(source, /function renderTapShortcuts/);
  assert.match(source, /for \(let digit = 0; digit <= 9; digit\+\+\)/);
  assert.match(source, /for \(let functionKey = 1; functionKey <= 12; functionKey\+\+\)/);
});

test("tap reveal shrinks game and adds right-hand YNABCDEFG keys", async () => {
  const html = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.html", import.meta.url),
    "utf8"
  );
  const css = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.css", import.meta.url),
    "utf8"
  );
  const source = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url),
    "utf8"
  );
  assert.match(html, /id="dos4all-tap-right"/);
  assert.match(css, /body\.touch-controls-visible #player/);
  assert.match(css, /#dos4all-tap-right/);
  assert.match(css, /top:\s*64px/);
  assert.match(source, /function renderTapRight/);
  assert.match(source, /\["Y", "N", "A", "B", "C", "D", "E", "F", "G"\]/);
  assert.match(source, /touch-controls-visible/);
});
