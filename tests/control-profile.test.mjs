import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import { functionKeys, keyboardRows } from "../android-app/app/src/main/assets/player/touch-keyboard.js";
import { keyChoices } from "../android-app/app/src/main/assets/player/gamepad.js";

const profile = JSON.parse(await readFile(new URL("../control-profiles/default.json", import.meta.url), "utf8"));

test("default fallback profile has valid unique keyboard controls", () => {
  assert.equal(profile.schemaVersion, 1);
  assert.equal(profile.id, "default");
  assert.equal(profile.logicalDisplay.aspectRatio, "4:3");
  assert.equal(profile.logicalDisplay.width / profile.logicalDisplay.height, 4 / 3);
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
  for (const direction of ["up", "down", "left", "right"]) assert.ok(ids.has(direction));
});

test("fallback mode is opt-in and does not replace bundle control layers", () => {
  assert.equal(profile.mapping["virtual-keyboard"].fallbackOnly, true);
  assert.equal(profile.mapping["bundle-defined-touch"].target, "jsdos-control-layers");
  assert.ok(profile.inputModes.includes("direct-touch"));
  assert.equal(profile.directTouch.mouseButton, 0);
  assert.equal(profile.directTouch.rightClickButton, 1);
  assert.ok(!profile.inputModes.includes("paddle"));
  assert.ok(!profile.inputModes.includes("external-gamepad"));
});

test("touch keys use the same backend codes as physical controller mappings", () => {
  const keys = new Map(keyboardRows.flat().map(([label, code]) => [label, code]));
  const labels = new Map([["Escape", "Esc"], ["Backspace", "Bksp"]]);
  // Compare left modifiers separately because the keyboard also has right modifiers.
  for (const [code, label] of keyChoices) {
    if (code === null || ["Up", "Down", "Left", "Right", "Shift", "Ctrl", "Alt"].includes(label)) continue;
    assert.equal(keys.get(labels.get(label) ?? label), code, label);
  }
  assert.deepEqual(keyboardRows[4][0].slice(0, 2), ["Shift", 340]);
  assert.deepEqual(keyboardRows[5][0].slice(0, 2), ["Ctrl", 341]);
  assert.deepEqual(keyboardRows[5][1].slice(0, 2), ["Alt", 342]);
  assert.equal(functionKeys.length, 12);
});

test("full keyboard has one number row, navigation and no duplicate shortcut strip", () => {
  const keys = keyboardRows.flat();
  for (const label of ["0", "9", "F1", "F12", "Esc", "Bksp", "Enter", "Space",
    "Home", "End", "PgUp", "PgDn", "Ins", "Del"]) {
    assert.equal(keys.filter(([key]) => key === label).length, 1, label);
  }
  assert.equal(keyboardRows.length, 6);
  assert.ok(keys.every(([, code]) => code >= 32 && code <= 346));
  assert.ok(!keys.some(([label]) => /numpad/i.test(label)));
});
